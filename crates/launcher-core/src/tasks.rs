//! Actual operation stages and conservative recovery of interrupted work.
use crate::{
    diagnostics::{Diagnostics, MutexExt},
    model::{now, Event},
    security::{atomic_write, redact},
};
use anyhow::{ensure, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    cell::RefCell,
    collections::HashMap,
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc, Mutex,
    },
};
use tokio::sync::{broadcast, Notify};

#[derive(Clone, Serialize, Deserialize)]
pub struct OperationTask {
    #[serde(default)] pub revision: u64,
    #[serde(default)] pub control_requested: Option<String>,
    #[serde(default)] pub installation: Option<crate::install_state::Installation>,
    #[serde(default)] pub download_summary: DownloadSummary,
    pub id: String,
    pub action: String,
    pub label: String,
    pub instance_id: Option<String>,
    pub status: String,
    pub step: String,
    pub completed: u64,
    pub total: Option<u64>,
    pub unit: String,
    pub started: u64,
    pub ended: Option<u64>,
    pub cancellable: bool,
    pub error: Option<String>,
    pub steps: Vec<String>,
}
#[derive(Clone, Default, Serialize, Deserialize)]
pub struct DownloadSummary {pub received:u64,pub known_total:u64,pub files_complete:u64,pub files_total:u64,pub reused_files:u64,pub reused_bytes:u64,pub speed:u64}
pub struct Tasks {
    entries: Mutex<Vec<OperationTask>>,
    active: Mutex<HashMap<String, Arc<TaskHandle>>>,
    journal: Mutex<()>,
    events: broadcast::Sender<Event>,
    diagnostics: Arc<Diagnostics>,
}
pub struct TaskHandle {
    pub id: String,
    transfers: Mutex<HashMap<String,crate::model::DownloadTask>>,
    key: String,
    registry: Arc<Tasks>,
    cancelled: AtomicBool,
    paused: AtomicBool,
    needs_attention: AtomicBool,
    pub notify: Notify,
}
tokio::task_local! { static CURRENT: Arc<TaskHandle>; }
thread_local! { static BLOCKING: RefCell<Option<Arc<TaskHandle>>> = const { RefCell::new(None) }; }
pub fn current() -> Option<Arc<TaskHandle>> {
    CURRENT
        .try_with(Arc::clone)
        .ok()
        .or_else(|| BLOCKING.with(|v| v.borrow().clone()))
}
pub fn stage(label: &str) -> Result<()> {
    if let Some(t) = current() {
        t.check()?;
        t.update(label, 0, None, "");
    }
    Ok(())
}
pub fn progress(label: &str, completed: u64, total: u64, unit: &str) -> Result<()> {
    if let Some(t) = current() {
        t.check()?;
        t.update(label, completed, Some(total), unit);
    }
    Ok(())
}
pub fn commit(label: &str) -> Result<()> {
    if let Some(t) = current() {
        t.check()?;
        t.commit(label);
    }
    Ok(())
}
pub fn check() -> Result<()> {
    crate::readiness::check()?;
    if let Some(t) = current() {
        t.check()?;
    }
    Ok(())
}
pub fn allow_cancel() -> Result<()> {
    if let Some(task) = current() {
        task.check()?;
        task.registry.edit(&task.id, |t| t.cancellable = true);
        task.emit();
    }
    Ok(())
}
pub async fn scope<T>(task: Arc<TaskHandle>, future: impl std::future::Future<Output = T>) -> T {
    CURRENT.scope(task, future).await
}
pub async fn blocking<T: Send + 'static>(work: impl FnOnce() -> T + Send + 'static) -> Result<T> {
    let context = current();
    Ok(tokio::task::spawn_blocking(move || on_blocking_thread(context, work)).await?)
}
/// Scoped file-check workers inherit cancellation/progress and restore prior context.
pub(crate) fn on_blocking_thread<T>(context: Option<Arc<TaskHandle>>, work: impl FnOnce() -> T) -> T {
    struct Reset(Option<Arc<TaskHandle>>);
    impl Drop for Reset {
        fn drop(&mut self) {
            BLOCKING.with(|v| *v.borrow_mut() = self.0.take());
        }
    }
    let previous = BLOCKING.with(|v| v.replace(context));
    let _reset = Reset(previous);
    work()
}
impl Tasks {
    pub fn new(diagnostics: Arc<Diagnostics>, events: broadcast::Sender<Event>) -> Arc<Self> {
        let path = diagnostics.root.join("settings/tasks.json");
        let entries = match std::fs::read(&path) {
            Ok(bytes) => match serde_json::from_slice::<Vec<OperationTask>>(&bytes) {
                Ok(mut tasks) => {
                    for t in &mut tasks {
                        if ["running", "queued", "cancelling"].contains(&t.status.as_str()) {
                            t.status = "interrupted".into();
                            t.revision+=1;t.control_requested=None;t.ended=Some(now());
                            if let Some(s)=t.installation.as_mut(){s.stopped("interrupted");}
                            t.cancellable = false;
                            t.error=Some("The previous session ended during this operation. Restart it from its original page; verified cached downloads are reused. No automatic resume was attempted.".into());
                        }
                    }
                    tasks
                }
                Err(e) => {
                    diagnostics.error("task-recovery", &format!("Task history is unreadable: {e}"));
                    let _ = atomic_write(
                        &diagnostics
                            .root
                            .join("backups")
                            .join(format!("damaged-task-history-{}.json", now())),
                        &bytes,
                    );
                    Vec::new()
                }
            },
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Vec::new(),
            Err(e) => {
                diagnostics.error("task-recovery", &e.to_string());
                Vec::new()
            }
        };
        Arc::new(Self {
            entries: Mutex::new(entries),
            active: Mutex::new(HashMap::new()),
            journal: Mutex::new(()),
            events,
            diagnostics,
        })
    }
    pub fn list(&self) -> Vec<OperationTask> {
        self.entries.recover().clone()
    }
    pub fn begin(self: &Arc<Self>, action: &str, payload: &Value) -> Result<Arc<TaskHandle>> {
        let instance = payload["id"]
            .as_str()
            .or(payload["instance_id"].as_str())
            .map(String::from);
        let key = format!(
            "{action}:{}:{}",
            instance.as_deref().unwrap_or(""),
            payload["project_id"].as_str().unwrap_or("")
        );
        let mut active = self.active.recover();
        if ["instance_install","repair_instance","create_instance","instance_retry_validation","pack_update"].contains(&action){ensure!(!self.entries.recover().iter().any(|t|t.instance_id==instance&&instance.is_some()&&["running","cancelling"].contains(&t.status.as_str())&&["instance_install","repair_instance","create_instance","instance_retry_validation","pack_update"].contains(&t.action.as_str())),"This instance already has active installation work");}
        ensure!(
            !active.contains_key(&key),
            "This operation is already running. Open Downloads to view its progress."
        );
        let id = uuid::Uuid::new_v4().to_string();
        let handle = Arc::new(TaskHandle {
            id: id.clone(),
            transfers: Mutex::new(HashMap::new()),
            key: key.clone(),
            registry: self.clone(),
            cancelled: AtomicBool::new(false),
            paused: AtomicBool::new(false),
            needs_attention: AtomicBool::new(false),
            notify: Notify::new(),
        });
        self.entries.recover().insert(
            0,
            OperationTask {
                revision:1,control_requested:None,
                installation:None,download_summary:DownloadSummary::default(),
                id,
                action: action.into(),
                label: label(action).into(),
                instance_id: instance,
                status: "running".into(),
                step: "Checking the request".into(),
                completed: 0,
                total: None,
                unit: String::new(),
                started: now(),
                ended: None,
                cancellable: can_cancel(action),
                error: None,
                steps: Vec::new(),
            },
        );
        active.insert(key, handle.clone());
        drop(active);
        self.persist(true);
        handle.emit();
        Ok(handle)
    }
    fn persist(&self, strict: bool) {
        let _journal = self.journal.recover();
        let mut entries = self.entries.recover();
        if entries.len() > 200 {
            let mut completed = 0;
            entries.retain(|t| {
                if ["running", "cancelling", "queued"].contains(&t.status.as_str()) {
                    true
                } else {
                    completed += 1;
                    completed <= 150
                }
            });
        }
        let bytes = serde_json::to_vec_pretty(&*entries);
        drop(entries);
        if let Ok(bytes) = bytes {
            if let Err(e) = atomic_write(&self.diagnostics.root.join("settings/tasks.json"), &bytes)
            {
                if strict {
                    self.diagnostics.error(
                        "task-journal",
                        &format!("Could not save task recovery information: {e:#}"),
                    );
                }
            }
        }
    }
    pub fn cancel(&self, id: &str) -> Result<()> {
        let handle = self
            .active
            .recover()
            .values()
            .find(|t| t.id == id)
            .cloned()
            .ok_or_else(|| anyhow::anyhow!("This task has already finished"))?;
        ensure!(
            self.entries
                .recover()
                .iter()
                .any(|t| t.id == id && t.cancellable),
            "This task is completing an atomic commit. Wait for it to finish."
        );
        handle.cancelled.store(true, Ordering::SeqCst);
        handle.notify.notify_waiters();
        self.edit(id, |t| {
            t.status = "cancelling".into();
            t.control_requested=Some(if handle.is_paused(){"pause"}else{"cancel"}.into());
            t.step = if handle.is_paused(){"Pausing at a safe stopping point"}else{"Cancelling at a safe stopping point"}.into();
        });
        handle.emit();
        Ok(())
    }
    pub fn pause(&self,id:&str)->Result<()>{
        let handle=self.active.recover().values().find(|t|t.id==id).cloned().ok_or_else(||anyhow::anyhow!("No active worker to pause"))?;
        handle.paused.store(true,Ordering::SeqCst);if let Err(error)=self.cancel(id){handle.paused.store(false,Ordering::SeqCst);return Err(error);}Ok(())
    }
    pub fn cancel_all(&self) {
        let ids: Vec<_> = self
            .list()
            .into_iter()
            .filter(|t| t.cancellable && t.status == "running")
            .map(|t| t.id)
            .collect();
        for id in ids {
            let _ = self.cancel(&id);
        }
    }
    pub fn busy(&self) -> bool {
        !self.active.recover().is_empty()
    }
    pub fn clear(&self) {
        self.entries.recover().retain(|t| {
            ["running", "cancelling", "queued", "interrupted"].contains(&t.status.as_str())
        });
        self.persist(true);
    }
    fn edit(&self, id: &str, edit: impl FnOnce(&mut OperationTask)) {
        if let Some(t) = self.entries.recover().iter_mut().find(|t| t.id == id) {
            // Late worker callbacks cannot resurrect a terminal operation.
            if t.ended.is_some(){return;}
            edit(t);
            t.revision=t.revision.saturating_add(1);
        }
    }
}
impl TaskHandle {
    pub fn bind(&self,instance:&str){self.registry.edit(&self.id,|t|t.instance_id=Some(instance.into()));self.registry.persist(true);self.emit();}
    pub fn waiting(&self,state:&str){self.needs_attention.store(state=="needs_attention",Ordering::SeqCst);}
    pub fn is_paused(&self)->bool{self.paused.load(Ordering::SeqCst)}

    pub fn installation(&self, state: crate::install_state::Installation, instance: &str) {
        self.registry.edit(&self.id, |t| {t.installation=Some(state);t.instance_id=Some(instance.into());}); self.registry.persist(false);self.emit();
    }
    pub fn component(&self, id:&str, complete:bool, reused:bool)->Result<()> {
        let mut result=Ok(()); self.registry.edit(&self.id,|t|{if let Some(s)=t.installation.as_mut(){result=if complete{s.complete(id,reused)}else{s.begin(id)};}});
        result?;self.registry.persist(false);self.emit();Ok(())
    }
    pub fn refingerprint(&self,fingerprint:String){self.registry.edit(&self.id,|t|{if let Some(s)=t.installation.as_mut(){s.fingerprint=fingerprint;}});self.registry.persist(false);self.emit();}
    pub fn transfer(&self, transfer:crate::model::DownloadTask){
        let mut rows=self.transfers.recover();rows.insert(transfer.id.clone(),transfer);
        self.registry.edit(&self.id,|t| {let d=&mut t.download_summary;d.received=rows.values().map(|v|v.received).sum();d.known_total=rows.values().filter_map(|v|v.total).sum();d.files_total=rows.len() as u64+d.reused_files;d.files_complete=rows.values().filter(|v|v.status=="complete").count() as u64+d.reused_files;d.speed=rows.values().filter(|v|["active","connecting","retrying"].contains(&v.status.as_str())).map(|v|v.speed).sum();if let Some(s)=t.installation.as_mut(){s.transferring(rows.values().any(|v|["active","connecting","retrying"].contains(&v.status.as_str())));}});
        drop(rows);self.emit();
    }
    pub fn reused(&self, bytes:u64){self.registry.edit(&self.id,|t|{t.download_summary.reused_files+=1;t.download_summary.reused_bytes+=bytes;t.download_summary.files_total+=1;t.download_summary.files_complete+=1;});self.emit();}
    pub fn check(&self) -> Result<()> {
        ensure!(
            !self.cancelled.load(Ordering::SeqCst),
            "Operation cancelled at a safe stopping point"
        );
        Ok(())
    }
    pub fn is_cancelled(&self) -> bool {
        self.cancelled.load(Ordering::SeqCst)
    }
    fn emit(&self) {
        let t = self
            .registry
            .entries
            .recover()
            .iter()
            .find(|t| t.id == self.id)
            .cloned();
        if let Some(t) = t {
            let _ = self.registry.events.send(Event {
                topic: "task".into(),
                data: json!(t),
            });
        }
    }
    pub fn update(&self, step: &str, completed: u64, total: Option<u64>, unit: &str) {
        let mut changed = false;
        self.registry.edit(&self.id, |t| {
            changed = t.step != step;
            if changed && !t.step.is_empty() && t.steps.len() < 60 {
                t.steps.push(t.step.clone());
            }
            t.step = step.into();
            t.completed = completed;
            t.total = total;
            t.unit = unit.into();
            if let Some(s)=t.installation.as_mut(){if s.current.as_deref()==Some("validate"){s.validation_done=completed;s.validation_total=total.unwrap_or(0);}}
        });
        if changed {
            self.registry.persist(false);
        }
        self.emit();
    }
    pub fn commit(&self, step: &str) {
        self.registry.edit(&self.id, |t| t.cancellable = false);
        self.update(step, 0, None, "");
    }
    pub fn finish(&self, result: &Result<Value>) {
        self.registry.edit(&self.id, |t| {
            t.status = if result.is_ok() {
                "complete"
            } else if self.is_paused() {
                "paused"
            } else if self.is_cancelled() {
                "cancelled"
            } else if self.needs_attention.load(Ordering::SeqCst) {
                "needs_attention"
            } else {
                "failed"
            }
            .into();
            if let Some(s)=t.installation.as_mut(){if result.is_err(){s.stopped(&t.status);}else if s.state!="READY"{s.stop(false);t.status="failed".into();}}
            t.control_requested=None;t.download_summary.speed=0;
            t.ended = Some(now());
            t.cancellable = false;
            t.error = result
                .as_ref()
                .err()
                .map(|e| redact(&format!("{e:#}"), &[]));
            if result.is_ok() {
                t.steps.push(t.step.clone());
                t.step = "Complete".into();
                if let Some(n) = t.total {
                    t.completed = n;
                }
            }
        });
        let mut active=self.registry.active.recover();if active.get(&self.key).is_some_and(|t|t.id==self.id){active.remove(&self.key);}drop(active);
        self.registry.persist(true);
        self.emit();
    }
}
pub fn tracked(action: &str) -> bool {
    if action == "desktop_world_sizes" { return true; }
    if action.starts_with("desktop_") || action == "local_host_connection_check" { return false; }
    if matches!(
        action,
        "local_host_list"
            | "local_host_status"
            | "local_host_capabilities"
            | "local_host_log_tail"
            | "spudzware_account_status"
            | "spudzware_account_link_poll"
            | "spudzware_account_link_cancel"
            | "spudzware_account_reset_cancel"
            | "spudzware_account_reset_capabilities"
            | "local_host_pack_info"
            | "local_host_files"
            | "local_host_logs"
            | "local_host_paper_versions"
    ) {
        return false;
    }
    !matches!(
        action,
        "bootstrap"
            | "downloads"
            | "operation_tasks"
            | "cancel_task"
            | "pause_task"
            | "pack_begin"
            | "pack_job"
            | "pack_job_control"
            | "clear_tasks"
            | "cleanup_interrupted"
            | "cancel_download"
            | "logs"
            | "launcher_logs"
            | "frontend_error"
            | "open_folder"
            | "open_url"
            | "files"
            | "backups"
            | "save_settings"
            | "save_instance"
            | "save_server"
            | "delete_server"
            | "auth_poll"
            | "auth_cancel"
            | "search"
            | "project"
            | "project_versions"
            | "instance_image"
            | "instance_image_set"
            | "instance_runtime_state"
            | "instance_update_review"
            | "versions"
            | "loaders"
            | "server_loaders"
            | "vr_runtime"
            | "vr_options"
            | "storage"
            | "clear_downloads"
    )
}
fn can_cancel(action: &str) -> bool {
    if action == "desktop_world_sizes" { return true; }
    matches!(
        action,
        "create_instance_draft"
            | "instance_install"
            | "instance_retry_validation"
            | "create_instance"
            | "repair_instance"
            | "install_java"
            | "mod_plan"
            | "mod_updates"
            | "install_mod_plan"
            | "pack_import"
            | "pack_import_options"
            | "pack_resume"
            | "pack_resolve_preview"
            | "pack_update_preview"
            | "pack_update"
            | "pack_export_options"
            | "pack_preview"
            | "mod_upload_preview"
            | "mod_upload_dependency_plans"
            | "import_file"
            | "local_host_pack_preview"
            | "local_host_pack_create"
            | "spudzware_account_link_start"
            | "spudzware_account_reset_start"
            | "spudzware_account_reset_verify"
            | "pack_download"
            | "backup"
            | "snapshot"
            | "pack_export"
            | "duplicate_instance"
            | "vr_create"
            | "launch"
            | "clear_cache"
            | "local_host_start"
            | "local_host_restart"
            | "remote-host-start"
            | "remote-host-restart"
            | "launcher_update_install"
            | "auth_browser_login"
    )
}
fn label(action: &str) -> &str {
    match action {
        "desktop_world_sizes" => "Measure world sizes",
        "create_instance_draft" => "Create instance configuration",
        "instance_install" => "Install Minecraft runtime",
        "instance_update_apply" => "Apply instance configuration",
        "instance_start_over" => "Clear staged installation",
        "create_instance" => "Create Minecraft instance",
        "repair_instance" => "Repair Minecraft installation",
        "launch" => "Prepare Minecraft launch",
        "install_java" => "Install Java runtime",
        "mod_plan" => "Resolve mod dependencies",
        "install_mod_plan" => "Install mods and dependencies",
        "mod_updates" => "Check mod updates",
        "mod_check" => "Check installed mods",
        "pack_import" | "pack_import_options" | "pack_resume" | "pack_download" => "Import modpack",
        "pack_export" | "pack_export_options" => "Export modpack",
        "pack_update_preview" => "Review modpack update",
        "pack_update" => "Update imported modpack",
        "mod_upload_preview" => "Inspect uploaded mod",
        "mod_upload_dependency_plans" => "Prepare uploaded mod dependencies",
        "import_file" => "Import reviewed local file",
        "local_host_pack_preview" => "Review server modpack",
        "local_host_pack_create" => "Prepare hosted modpack server",
        "spudzware_account_link_start" => "Request SPUDZWARE link code",
        "spudzware_account_reset_start" => "Request password recovery code",
        "spudzware_account_reset_verify" => "Verify password recovery code",
        "spudzware_account_reset_password" => "Change SPUDZWARE password",
        "backup" => "Back up worlds",
        "snapshot" => "Create instance snapshot",
        "duplicate_instance" => "Duplicate instance",
        "vr_create" => "Create Minecraft VR instance",
        "safe_mode" => "Prepare Minecraft safe mode",
        "restore" => "Restore backup",
        "doctor" => "Read crash evidence",
        "detect_java" => "Detect Java runtimes",
        "auth_browser_login" => "Sign in with Microsoft",
        "clear_cache" => "Clear verified download cache",
        "local_host_start" | "remote-host-start" => "Prepare local Minecraft server",
        "local_host_restart" | "remote-host-restart" => "Restart local Paper server",
        "local_host_stop" | "remote-host-stop" | "local_host_stop_all" => {
            "Save and stop local hosting"
        }
        "local_host_create" => "Register SPUDZWARE server",
        "local_host_update" => "Save authoritative server settings",
        "local_host_delete" => "Remove SPUDZWARE public route",
        "spudzware_account_login" => "Connect SPUDZWARE services account",
        "spudzware_account_disconnect" => "Disconnect SPUDZWARE services account",
        "launcher_update_install" => "Download and verify signed launcher update",
        _ => action,
    }
}

/// Completes task history even when a tunnel disconnect aborts its command future.
pub struct CompletionGuard(Option<Arc<TaskHandle>>);
impl CompletionGuard {
    pub fn new(task: Arc<TaskHandle>) -> Self {
        Self(Some(task))
    }
    pub fn finish(mut self, result: &Result<Value>) {
        if let Some(task) = self.0.take() {
            task.finish(result);
        }
    }
}
impl Drop for CompletionGuard {
    fn drop(&mut self) {
        if let Some(task) = self.0.take() {
            task.cancelled.store(true, Ordering::SeqCst);
            task.notify.notify_waiters();
            task.finish(&Err(anyhow::anyhow!(
                "Operation was interrupted. Verified files remain available for the next attempt."
            )));
        }
    }
}

pub fn component_begin(id:&str)->Result<()>{if let Some(t)=current(){t.check()?;t.component(id,false,false)?;}Ok(())}
pub fn component_complete(id:&str,reused:bool)->Result<()>{if let Some(t)=current(){t.check()?;t.component(id,true,reused)?;}Ok(())}
