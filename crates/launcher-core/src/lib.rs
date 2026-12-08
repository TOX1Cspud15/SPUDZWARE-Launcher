pub mod fabric_json;
mod game_process;
pub mod game_performance;
mod mod_integrity;
mod readiness;
mod runtime_verify;
mod launch_assets;
pub mod install_state;
pub mod auth;
pub mod artwork;
mod skins;
mod auth_stages;
pub mod diagnostics;
pub mod desktop_library;
mod hosting_probe;
pub mod download;
pub mod java;
pub mod launcher_update;
pub mod loaders;
pub mod local_host;
pub mod local_host_agent;
pub mod local_server;
pub mod microsoft_config;
mod microsoft_credentials;
pub mod microsoft_pkce;
mod microsoft_setup;
pub mod minecraft;
pub mod instance_flow;
pub mod minecraft_token_pipe;
pub mod model;
pub mod mods;
pub mod pack_workflow;
pub mod pack_jobs;
pub mod packs;
pub mod password_recovery;
pub mod provider;
pub mod safe_archive;
pub mod security;
pub mod server_loaders;
pub mod service_flow;
pub mod spudzware_account;
pub mod spudzware_link;
pub mod storage;
pub mod tasks;
pub mod vr;
pub mod worlds;

use anyhow::{bail, ensure, Context, Result};
use diagnostics::{Diagnostics, MutexExt};
use futures_util::FutureExt;
use model::*;
use provider::{ModProvider, Modrinth};
use security::*;
use serde::Deserialize;
use serde_json::{json, Value};
use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::{
        atomic::{AtomicUsize, Ordering},
        Arc, Mutex,
    },
};
use tokio::{
    io::{AsyncBufReadExt, BufReader},
    sync::{broadcast, OwnedMutexGuard},
};

#[derive(Clone, Deserialize)]
pub struct Request {
    pub action: String,
    #[serde(default)]
    pub payload: Value,
}
pub struct Launcher {
    pub store: Arc<storage::Store>,
    pub downloads: Arc<download::Downloads>,
    pub provider: Arc<dyn ModProvider>,
    pub events: broadcast::Sender<Event>,
    pub auth: tokio::sync::Mutex<Option<auth::DeviceFlow>>,
    pub(crate) auth_control: Mutex<auth::AuthControl>,
    pub(crate) microsoft_credentials: microsoft_credentials::Credentials,
    pub(crate) microsoft_sessions: Mutex<HashMap<String, auth::Tokens>>,
    pub(crate) auth_stages: Mutex<auth_stages::AuthStages>,
    pub(crate) auth_restore_stages: Mutex<auth_stages::AuthStages>,
    session_restore_started: std::sync::atomic::AtomicBool,
    locks: Mutex<HashMap<String, Arc<tokio::sync::Mutex<()>>>>,
    running: Mutex<HashMap<String, u32>>,
    pub pending: AtomicUsize,
    pub diagnostics: Arc<Diagnostics>,
    pub tasks: Arc<tasks::Tasks>,
    pub local_host: Arc<local_host::LocalHost>,
    runtime_cache: Mutex<Option<Value>>,
    pub safe_start: bool,
    maintenance: Arc<tokio::sync::RwLock<()>>,
}
impl Launcher {
    pub fn diagnostic_report(&self, id: Option<&str>, path: &Path) -> Result<Value> {
        ensure!(!path.exists(), "Choose a new diagnostic report filename");
        let instance = id.map(|id| self.store.instance(id)).transpose()?;
        let minecraft_log = id.map(|id| self.read_log(id)).transpose()?;
        let findings = id.map(|id| self.diagnose(id)).transpose()?;
        let runtime = self.runtime_cache.recover().clone().unwrap_or(Value::Null);
        let report = json!({"version":env!("CARGO_PKG_VERSION"),"created_at":now(),"safe_start":self.safe_start,"system":runtime["system"],"java":runtime["java"],"vr":runtime["vr"],"instance":instance,"findings":findings,"tasks":self.tasks.list(),"issues":self.store.issues(),"recent_errors":self.diagnostics.tail("errors.log")?,"last_crash":self.diagnostics.tail("last-crash.json")?,"minecraft_log":minecraft_log});
        let text = redact(&serde_json::to_string_pretty(&report)?, &[]);
        atomic_write(path, text.as_bytes())?;
        Ok(json!({"path":path}))
    }
    pub fn new(root: PathBuf) -> Result<Arc<Self>> {
        Self::new_with_stage(root, false, &|_, _| {})
    }
    pub fn new_with_stage(
        root: PathBuf,
        safe_start: bool,
        stage: &dyn Fn(&str, &str),
    ) -> Result<Arc<Self>> {
        let diagnostics = Diagnostics::new(root.clone());
        let store = Arc::new(storage::Store::new_with_stage(root, stage)?);
        let (events, _) = broadcast::channel(512);
        stage("settings", "Reading saved preferences");
        let downloads = Arc::new(download::Downloads::new(
            store.root.join("cache"),
            store.settings()?.concurrent_downloads,
            events.clone(),
        )?);
        let provider = Arc::new(Modrinth {
            downloads: downloads.clone(),
        });
        stage(
            "collection",
            "Reading local instances, accounts, and servers",
        );
        let _ = store.instances()?;
        let _ = store.accounts()?;
        let _ = store.servers()?;
        stage("tasks", "Recovering interrupted task records");
        let tasks = tasks::Tasks::new(diagnostics.clone(), events.clone());
        let local_host =
            local_host::LocalHost::new(store.root.clone(), diagnostics.clone(), events.clone())?;
        let app = Arc::new(Self {
            store,
            downloads,
            provider,
            events,
            auth: tokio::sync::Mutex::new(None),
            auth_control: Mutex::new(auth::AuthControl::default()),
            microsoft_credentials: microsoft_credentials::Credentials::default(),
            microsoft_sessions: Mutex::new(HashMap::new()),
            auth_stages: Mutex::new(auth_stages::AuthStages::default()),
            auth_restore_stages: Mutex::new(auth_stages::AuthStages::default()),
            session_restore_started: std::sync::atomic::AtomicBool::new(false),
            locks: Mutex::new(HashMap::new()),
            running: Mutex::new(HashMap::new()),
            pending: AtomicUsize::new(0),
            diagnostics,
            tasks,
            local_host,
            runtime_cache: Mutex::new(None),
            safe_start,
            maintenance: Arc::new(tokio::sync::RwLock::new(())),
        });
        for mut i in app.store.instances()? {
            if app.pack_pending(&i.id).unwrap_or(false) && ["setting_up","downloading","installing","resolving","validating","pausing","cancelling"].contains(&i.status.as_str()) {
                i.status="interrupted".into();app.store.put_instance(&i)?;
            } else if i.status == "installing" {
                i.status = "failed".into();
                if let Err(e) = app.store.put_instance(&i) {
                    app.diagnostics
                        .error("instance-recovery", &format!("{e:#}"));
                }
            }
        }
        app.store.log("Launcher started; metadata schema 1");
        Ok(app)
    }
    pub fn changed(&self) {
        let _ = self.events.send(Event {
            topic: "changed".into(),
            data: Value::Null,
        });
    }
    pub fn notice(&self, message: &str) {
        let _ = self.events.send(Event {
            topic: "notice".into(),
            data: json!({"message":message}),
        });
    }
    pub async fn lock(&self, id: &str) -> OwnedMutexGuard<()> {
        let lock = {
            let mut locks = self.locks.recover();
            locks
                .entry(id.into())
                .or_insert_with(|| Arc::new(tokio::sync::Mutex::new(())))
                .clone()
        };
        lock.lock_owned().await
    }
    pub fn is_running(&self, id: &str) -> bool {
        if self.running.recover().contains_key(id) {
            return true;
        }
        let Ok(game) = self.store.game(id) else {
            return false;
        };
        let marker = game.join("running.json");
        let Ok(bytes) = fs::read(&marker) else {
            return false;
        };
        let Ok(v) = serde_json::from_slice::<Value>(&bytes) else {
            return true;
        };
        let Some(pid) = v["pid"].as_u64() else {
            return true;
        };
        let system = match std::panic::catch_unwind(||{let mut system=sysinfo::System::new();system.refresh_processes(sysinfo::ProcessesToUpdate::Some(&[sysinfo::Pid::from_u32(pid as u32)]),true);system}) {
            Ok(system) => system,
            Err(_) => {
                self.diagnostics.error(
                    "process-check",
                    "Process detection failed; keeping the instance locked conservatively",
                );
                return true;
            }
        };
        let alive = system
            .process(sysinfo::Pid::from_u32(pid as u32))
            .map(|p| p.start_time() == v["process_start"].as_u64().unwrap_or(0))
            .unwrap_or(false);
        if !alive {
            let _ = fs::remove_file(marker);
        }
        alive
    }
    pub fn running_ids(&self) -> Vec<String> {
        self.store
            .instances()
            .unwrap_or_default()
            .into_iter()
            .filter(|i| self.is_running(&i.id))
            .map(|i| i.id)
            .collect()
    }
    pub fn ensure_stopped(&self, id: &str) -> Result<()> {
        ensure!(
            !self.is_running(id),
            "Close Minecraft before modifying or backing up this instance"
        );
        Ok(())
    }
    pub fn can_close(&self) -> bool {
        self.pending.load(Ordering::SeqCst) == 0
            && !self.tasks.busy()
            && self.running_ids().is_empty()
            && self.local_host.active() == 0
    }
    pub async fn maintenance_guard(&self) -> tokio::sync::OwnedRwLockWriteGuard<()> {
        self.maintenance.clone().write_owned().await
    }
    pub(crate) async fn operation_guard(&self) -> tokio::sync::OwnedRwLockReadGuard<()> {
        self.maintenance.clone().read_owned().await
    }
    pub async fn bootstrap(self: &Arc<Self>) -> Result<Value> {
        if !self.session_restore_started.swap(true, Ordering::SeqCst) {
            if let Some(id) = self.store.settings()?.selected_account {
                let app = self.clone();
                tokio::spawn(async move {
                    if let Err(error) = app.account_session(&id).await.map(|(_,token)|drop(zeroize::Zeroizing::new(token))) {
                        app.auth_stage_fail();
                        app.diagnostics
                            .error("secure-session-restore", &error.to_string());
                    }
                });
            }
        }
        self.warm_runtime(Arc::new(|_, _| {})).await?;
        let runtime = self
            .runtime_cache
            .recover()
            .clone()
            .context("Local runtime details are unavailable")?;
        Ok(
            json!({"desktop":self.desktop_snapshot(),"instances":self.instances_with_artwork()?,"accounts":self.store.accounts()?,"settings":self.store.settings()?,"servers":self.store.servers()?,"java":runtime["java"],"system":runtime["system"],"downloads":self.downloads.tasks(),"running":self.running_ids(),"vr":runtime["vr"],"data_dir":self.store.root,"version":env!("CARGO_PKG_VERSION"),"tasks":self.tasks.list(),"issues":self.store.issues(),"safe_start":self.safe_start,"settings_damaged":self.store.settings_damaged(),"hosting_active":self.local_host.active(),"microsoft_publisher":microsoft_config::publisher_status(),"microsoft_auth":self.microsoft_diagnostics()?}),
        )
    }
    pub async fn warm_runtime(
        self: &Arc<Self>,
        stage: Arc<dyn Fn(&str, &str) + Send + Sync>,
    ) -> Result<()> {
        if self.runtime_cache.recover().is_some() {
            return Ok(());
        }
        let app = self.clone();
        let runtime=tasks::blocking(move || {
            stage("hardware","Reading local system information");
            let system=match std::panic::catch_unwind(||{let mut s=sysinfo::System::new();s.refresh_memory();s.refresh_cpu_all();json!({"os":sysinfo::System::name().unwrap_or_default(),"os_version":sysinfo::System::os_version().unwrap_or_default(),"arch":std::env::consts::ARCH,"ram_mb":s.total_memory()/1024/1024,"cpu":s.cpus().first().map(|p|p.brand()).unwrap_or("Unknown"),"gpu":"Not queried"})}){Ok(system)=>system,Err(_)=>{stage("hardware","Warning: System information could not be read. Your local collection is available.");app.diagnostics.error("hardware","Optional hardware scan failed and was contained");json!({"os":std::env::consts::OS,"os_version":"Unavailable","arch":std::env::consts::ARCH,"ram_mb":0,"cpu":"Unavailable","gpu":"Not queried"})}};
            stage("java",if app.safe_start {"Skipped optional Java scan in launcher safe mode"}else{"Detecting Java runtimes with bounded checks"});
            let java=if app.safe_start {Vec::new()}else{match std::panic::catch_unwind(std::panic::AssertUnwindSafe(||java::detect(&app.store.root))){Ok(java)=>java,Err(_)=>{stage("java","Warning: Java detection failed. Choose a runtime in Settings.");app.diagnostics.error("java-detection","Optional Java scan failed and was contained");Vec::new()}}};
            stage("vr",if app.safe_start {"Skipped optional VR process scan in launcher safe mode"}else{"Checking installed VR runtime processes"});
            let vr=if app.safe_start {json!({"steamvr_running":null,"meta_runtime_running":null,"headset":"Not queried","controllers":"Not queried","detail":"Runtime process scan skipped in launcher safe mode. Use the VR page to check explicitly."})} else {match std::panic::catch_unwind(std::panic::AssertUnwindSafe(||app.vr_runtime())){Ok(vr)=>vr,Err(_)=>{stage("vr","Warning: VR process detection failed. Check explicitly on the VR page.");app.diagnostics.error("vr-detection","Optional VR scan failed and was contained");json!({"steamvr_running":null,"meta_runtime_running":null,"headset":"Not queried","controllers":"Not queried","detail":"Optional runtime process detection is unavailable."})}}};
            json!({"java":java,"system":system,"vr":vr})
        }).await?;
        *self.runtime_cache.recover() = Some(runtime);
        Ok(())
    }
    pub fn cached_java(&self) -> Vec<java::JavaRuntime> {
        self.runtime_cache
            .recover()
            .as_ref()
            .and_then(|v| serde_json::from_value(v["java"].clone()).ok())
            .unwrap_or_default()
    }
    pub fn invalidate_runtime(&self) {
        *self.runtime_cache.recover() = None;
    }
    pub async fn launch(
        self: &Arc<Self>,
        id: &str,
        account_id: &str,
        vr: bool,
        server: Option<&str>,
    ) -> Result<Value> {
        self.launch_target(id, account_id, vr, server, None).await
    }
    async fn launch_target(
        self: &Arc<Self>, id: &str, account_id: &str, vr: bool,
        server: Option<&str>, world: Option<&str>,
    ) -> Result<Value> {
        let preparation_started=std::time::Instant::now();
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        tasks::stage("Checking instance readiness and memory allocation")?;
        let mut i = self.store.instance(id)?;
        ensure!(server.is_none() || world.is_none(), "Choose a world or server, not both");
        if let Some(world) = world { self.validate_world_target(&i, world)?; }
        ensure!(
            i.status == "ready" || (i.status == "repair_required" && self.installed_modpack(&i)?
                && self.store.instance_dir(id)?.join("runtime-integrity.json").is_file()),
            "This instance needs Repair before it can start"
        );
        self.validate_ram(i.ram_mb)?;
        let game = self.store.game(id)?;
        tasks::stage("Checking mod archives and required dependencies")?;
        let validation_app=self.clone();let validation_instance=i.clone();
        let runtime=tasks::blocking(move || validation_app.checked_runtime(&validation_instance,false)).await??;
        i.status = "ready".into();
        let local_checks_ms=preparation_started.elapsed().as_millis();
        if vr {
            tasks::stage("Checking Vivecraft compatibility and the SteamVR process")?;
            self.validate_vr(&i).await?;
        }
        if i.vr {
            self.configure_vr(&i, vr)?;
        }
        tasks::stage("Refreshing the selected Microsoft account")?;
        let (account, token) = self.account_token(account_id).await?;
        let settings = self.store.settings()?;
        if settings.backup_on_launch && storage::size(&game.join("saves")) > 0 {
            self.backup_inner(id, None)?;
        }
        tasks::stage("Building validated Minecraft launch arguments")?;
        let (jvm, args) =
            self.launch_arguments_target(&i, &account, minecraft_token_pipe::TOKEN_MARKER, server, world)?;
        let (jvm, args) = minecraft_token_pipe::wrap_launch(&self.store.root, jvm, args)?;
        let secrets = vec![token.clone()];
        let log = game.join("logs/spudzware-console.log");
        fs::create_dir_all(log.parent().unwrap())?;
        fs::write(
            &log,
            format!(
                "SPUDZWARE session started at {}\nMinecraft {} · {} · Java {}\n",
                now(),
                i.minecraft,
                i.loader.key(),
                runtime.major
            ),
        )?;
        if settings.developer_mode {
            self.store.log(&format!(
                "Launch arguments: {}",
                redact(&format!("{jvm:?} {args:?}"), &secrets)
            ));
        }
        if settings.experimental_game_optimization {
            let plan = self.launch_memory_plan(&i)?;
            self.store.log(&format!("Experimental game optimization: initialHeapMb={} maximumHeapMb={} automaticMemory={} graphicsPreserved=true", plan.initial_heap_mb, plan.maximum_heap_mb, plan.automatic_memory));
        }
        let mut command = game_process::command(&runtime.path, &game, &jvm, &args);
        self.store.log(&format!("Launch preparation: localChecksMs={} totalBeforeSpawnMs={}",local_checks_ms,preparation_started.elapsed().as_millis()));
        tasks::commit("Starting the Minecraft process")?;
        let mut child = command.spawn().context("Java could not start Minecraft")?;
        let mut input = child
            .stdin
            .take()
            .context("Minecraft credential input is unavailable")?;
        let handed_off = tokio::time::timeout(
            std::time::Duration::from_secs(5),
            minecraft_token_pipe::send_token(&mut input, &token),
        )
        .await;
        drop(input);
        if !matches!(handed_off, Ok(Ok(()))) {
            let _ = tokio::time::timeout(std::time::Duration::from_secs(5), child.kill()).await;
            bail!("Minecraft did not accept the private credential handoff. Check the Java runtime and try again.");
        }
        let pid = child.id().context("Game process ID unavailable")?;
        let started = now();
        let mut system = sysinfo::System::new();
        system.refresh_processes(sysinfo::ProcessesToUpdate::Some(&[sysinfo::Pid::from_u32(pid)]),true);
        let process_start = system
            .process(sysinfo::Pid::from_u32(pid))
            .map(|p| p.start_time())
            .unwrap_or(0);
        let marker = game.join("running.json");
        if let Err(error) = atomic_write(
            &marker,
            &serde_json::to_vec(
                &json!({"pid":pid,"process_start":process_start,"session_start":started}),
            )?,
        ) {
            let _ = child.kill().await;
            return Err(error.context("Game tracking could not be saved"));
        }
        i.last_played = Some(started);
        i.sessions = i.sessions.saturating_add(1);
        if let Err(e) = self.store.put_instance(&i) {
            let _ = child.kill().await;
            let _ = fs::remove_file(marker);
            return Err(e);
        }
        self.running.recover().insert(id.into(), pid);
        self.changed();
        let stdout = child.stdout.take();
        let stderr = child.stderr.take();
        let mut readers = Vec::new();
        if let Some(pipe) = stdout {
            readers.push(capture(
                pipe,
                log.clone(),
                secrets.clone(),
                self.events.clone(),
                id.to_string(),
                self.diagnostics.clone(),
                settings.experimental_game_optimization,
            ));
        }
        if let Some(pipe) = stderr {
            readers.push(capture(
                pipe,
                log.clone(),
                secrets.clone(),
                self.events.clone(),
                id.to_string(),
                self.diagnostics.clone(),
                settings.experimental_game_optimization,
            ));
        }
        let app = self.clone();
        let id = id.to_string();
        let session = uuid::Uuid::new_v4().to_string();
        tokio::spawn(async move {
            let outcome = child.wait().await;
            for mut reader in readers {
                if tokio::time::timeout(std::time::Duration::from_secs(2), &mut reader)
                    .await
                    .is_err()
                {
                    reader.abort();
                    app.diagnostics.error(
                        "minecraft-console",
                        "A console reader exceeded its drain deadline and was stopped",
                    );
                }
            }
            let ended = now();
            app.running.recover().remove(&id);
            let _ = fs::remove_file(marker);
            let code = outcome.ok().and_then(|s| s.code());
            if let Ok(mut i) = app.store.instance(&id) {
                i.playtime_seconds = i
                    .playtime_seconds
                    .saturating_add(ended.saturating_sub(started));
                let _ = app.store.put_instance(&i);
            }
            let _ = app.store.session(&session, &id, started, ended, code);
            if code != Some(0) {
                let copy = app.clone();
                let key = id.clone();
                let report = app
                    .store
                    .root
                    .join("logs/minecraft")
                    .join(format!("{id}-{ended}.json"));
                let diagnostic =
                    tasks::blocking(move || copy.diagnostic_report(Some(&key), &report)).await;
                if let Err(e) = diagnostic.and_then(|r| r) {
                    app.diagnostics
                        .error("minecraft-diagnostics", &format!("{e:#}"));
                }
                app.diagnostics.error("minecraft-exit",&format!("Instance {id} ended with exit code {code:?}. Local diagnostics collected where available."));
            }
            if app
                .store
                .settings()
                .map(|s| s.backup_on_shutdown)
                .unwrap_or(false)
                && storage::size(&game.join("saves")) > 0
            {
                if let Ok(task) = app.tasks.begin("backup", &json!({"id":id})) {
                    let copy = app.clone();
                    let key = id.clone();
                    let result = tasks::scope(
                        task.clone(),
                        tasks::blocking(move || copy.backup_inner(&key, None)),
                    )
                    .await
                    .and_then(|r| r)
                    .map(|name| json!(name));
                    if let Err(e) = &result {
                        app.diagnostics.error("shutdown-backup", &format!("{e:#}"));
                    }
                    task.finish(&result);
                }
            }
            let _ = app.events.send(Event {
                topic: "exit".into(),
                data: json!({"instance_id":id,"code":code}),
            });
            app.changed();
        });
        Ok(json!({"pid":pid,"instance_id":i.id,"minimize":settings.minimize_on_launch}))
    }
    pub async fn troubleshoot(&self, id: &str) -> Result<Value> {
        let i = self.store.instance(id)?;
        let mut checks = mods::scan(&self.store.game(id)?, &i)?;
        checks.push(match self.java_for(&i) {
            Ok(j) => Check::new("ok", format!("Java {}", j.major), j.path),
            Err(e) => Check::new("error", "Java runtime", e.to_string()),
        });
        checks.push(match self.validate_ram(i.ram_mb) {
            Ok(()) => Check::new("ok", "Memory allocation", format!("{} MB", i.ram_mb)),
            Err(e) => Check::new("error", "Memory allocation", e.to_string()),
        });
        checks.push(Check::new(
            if i.status == "ready" && self.store.game(id)?.join("launch.json").is_file() {
                "ok"
            } else {
                "error"
            },
            "Minecraft installation",
            if i.status == "ready" {
                "Installation metadata is present. Repair rechecks client, libraries, and assets."
            } else {
                "Repair this instance to complete installation."
            },
        ));
        checks.push(Check::new(if self.store.accounts()?.is_empty(){"warning"}else{"ok"},"Minecraft account",if self.store.accounts()?.is_empty(){"Sign in before launching."}else{"A saved account is present. Entitlement is checked at sign-in; tokens are refreshed before launch."}));
        if i.vr {
            checks.push(Check::new(
                if self.vr_runtime()["steamvr_running"] == true {
                    "ok"
                } else {
                    "warning"
                },
                "SteamVR",
                "Check headset and controllers inside SteamVR before Play VR.",
            ));
        }
        Ok(json!(checks))
    }
    pub async fn safe_mode(&self, id: &str, restore: bool) -> Result<Instance> {
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        let mut i = self.store.instance(id)?;
        let game = self.store.game(id)?;
        let record = game.join("safe-mode.json");
        if restore {
            let names: Vec<String> =
                serde_json::from_slice(&fs::read(&record).context("Safe mode is not active")?)?;
            for name in &names {
                safe_relative(name)?;
                ensure!(
                    !name.contains('/') && name.ends_with(".jar"),
                    "Invalid safe-mode filename"
                );
                ensure!(
                    safe_join(&game.join("mods"), &format!("{name}.disabled"))?.is_file(),
                    "Cannot restore {name}: its disabled file is missing"
                );
                ensure!(
                    !safe_join(&game.join("mods"), name)?.exists(),
                    "Cannot restore {name}: the enabled file already exists"
                );
            }
            for name in names {
                let from = safe_join(&game.join("mods"), &format!("{name}.disabled"))?;
                let to = safe_join(&game.join("mods"), &name)?;
                ensure!(
                    !to.exists(),
                    "Cannot restore {name}: the enabled file already exists"
                );
                if from.exists() {
                    fs::rename(from, to)?;
                }
                for m in &mut i.mods {
                    if m.filename == name {
                        m.enabled = true;
                    }
                }
            }
            fs::remove_file(record)?;
        } else {
            ensure!(!record.exists(), "Safe mode is already active");
            self.snapshot_inner(&i, "Before safe mode")?;
            let mut names = Vec::new();
            for e in fs::read_dir(game.join("mods"))? {
                let e = e?;
                let name = e.file_name().to_string_lossy().into_owned();
                if name.ends_with(".jar") {
                    let to = safe_join(&game.join("mods"), &format!("{name}.disabled"))?;
                    ensure!(!to.exists(), "A disabled copy already exists: {name}");
                    names.push(name);
                }
            }
            atomic_write(&record, &serde_json::to_vec(&names)?)?;
            for name in &names {
                fs::rename(
                    safe_join(&game.join("mods"), name)?,
                    safe_join(&game.join("mods"), &format!("{name}.disabled"))?,
                )?;
                for m in &mut i.mods {
                    if &m.filename == name {
                        m.enabled = false;
                    }
                }
            }
        }
        self.store.put_instance(&i)?;
        self.changed();
        Ok(i)
    }
    pub async fn dispatch(self: Arc<Self>, r: Request) -> Result<Value> {
        let action = r.action.clone();
        let exclusive = matches!(action.as_str(), "clear_cache" | "cleanup_interrupted");
        let bypass = matches!(
            action.as_str(),
            "cancel_task"
                | "pause_task"
                | "pack_job_control"
                | "cancel_download"
                | "operation_tasks"
                | "auth_cancel"
                | "spudzware_account_link_cancel"
                | "spudzware_account_reset_cancel"
        );
        let _write = if exclusive {
            Some(self.maintenance.clone().write_owned().await)
        } else {
            None
        };
        let _read = if !exclusive && !bypass {
            Some(self.maintenance.clone().read_owned().await)
        } else {
            None
        };
        let task = if tasks::tracked(&action) {
            Some(self.tasks.begin(&action, &r.payload)?)
        } else {
            None
        };
        self.pending.fetch_add(1, Ordering::SeqCst);
        struct Pending(Arc<Launcher>);
        impl Drop for Pending {
            fn drop(&mut self) {
                self.0.pending.fetch_sub(1, Ordering::SeqCst);
            }
        }
        let _pending = Pending(self.clone());
        // Keep the large operation state machine out of every caller's future.
        // Tauri constructs command futures on Windows' 1 MiB UI-thread stack
        // before Tokio gets a chance to schedule them.
        let future = std::panic::AssertUnwindSafe(Box::pin(self.clone().dispatch_inner(r)))
            .catch_unwind();
        let outcome = match &task {
            Some(t) => tasks::scope(t.clone(), future).await,
            None => future.await,
        };
        let result = match outcome {
            Ok(result) => result,
            Err(_) => {
                let _=self.diagnostics.crash(&action,"A backend operation panicked and was contained. The launcher remains available.");
                Err(anyhow::anyhow!("This operation stopped unexpectedly. Open launcher logs for details and retry from its page."))
            }
        };
        if let Err(e) = &result {
            self.diagnostics.error(&action, &format!("{e:#}"));
        }
        if let Some(task) = task {
            task.finish(&result);
        }
        result
    }
    async fn dispatch_inner(self: Arc<Self>, r: Request) -> Result<Value> {
        let p = &r.payload;
        if r.action.starts_with("desktop_") { return self.desktop_dispatch(&r.action, p).await; }
        if r.action.starts_with("local_host_") || r.action.starts_with("spudzware_account_") {
            return self.local_host_dispatch(&r.action, p).await;
        }
        let id = || text(p, "id");
        match r.action.as_str() {
            "bootstrap" => self.bootstrap().await,
            "game_performance_preview" => Ok(serde_json::to_value(self.performance_preview(p)?)?),
            "operation_tasks" => Ok(json!(self.tasks.list())),
            "cancel_task" => {
                self.tasks.cancel(id()?)?;
                Ok(Value::Null)
            }
            "pause_task" => {self.tasks.pause(id()?)?;Ok(Value::Null)}
            "clear_tasks" => {
                self.tasks.clear();
                self.changed();
                Ok(Value::Null)
            }
            "cleanup_interrupted" => {
                ensure!(
                    !self.tasks.busy()
                        && self
                            .downloads
                            .tasks()
                            .iter()
                            .all(|t| !download::Downloads::active(&t.status)),
                    "Wait for active operations before removing partial downloads"
                );
                let root = self.store.root.join("cache");
                ensure!(
                    !fs::symlink_metadata(&root)?.file_type().is_symlink(),
                    "Cleanup cannot follow a linked cache folder"
                );
                let count = tasks::blocking(move || -> Result<u64> {
                    let mut count = 0;
                    for entry in fs::read_dir(root)? {
                        let entry = entry?;
                        if !entry.file_type()?.is_file() {
                            continue;
                        }
                        let name = entry.file_name().to_string_lossy().into_owned();
                        let pieces: Vec<_> = name.split('.').collect();
                        if pieces.len() == 3
                            && pieces[0].len() == 64
                            && pieces[0].chars().all(|c| c.is_ascii_hexdigit())
                            && uuid::Uuid::parse_str(pieces[1]).is_ok()
                            && pieces[2] == "part"
                        {
                            fs::remove_file(entry.path())?;
                            count += 1;
                        }
                    }
                    Ok(count)
                })
                .await??;
                self.diagnostics.log(
                    "launcher.log",
                    "INFO",
                    "partial-cleanup",
                    &format!("Removed {count} owned partial downloads"),
                );
                Ok(json!({"removed":count}))
            }
            "launcher_logs" => Ok(json!(self
                .diagnostics
                .tail(p["file"].as_str().unwrap_or("launcher.log"))?)),
            "restore_settings" => {
                let backup = self.store.restore_settings()?;
                self.invalidate_runtime();
                self.changed();
                Ok(json!({"backup":backup}))
            }
            "recover_instance" => {
                self.ensure_stopped(id()?)?;
                let instance = self.store.recover_instance(id()?)?;
                self.changed();
                Ok(json!(instance))
            }
            "recovery_record" => {
                let path = self.store.instance_dir(id()?)?;
                open_recovery_path(&path)?;
                Ok(Value::Null)
            }
            "detect_java" => {
                let root = self.store.root.clone();
                let java = tasks::blocking(move || java::detect(&root)).await?;
                if let Some(v) = self.runtime_cache.recover().as_mut() {
                    v["java"] = json!(java);
                }
                self.changed();
                Ok(json!(java))
            }
            "diagnostic_report" => {
                self.diagnostic_report(p["id"].as_str(), Path::new(text(p, "path")?))
            }
            #[cfg(debug_assertions)]
            "dev_panic" => panic!("Development-only backend fault injection"),
            #[cfg(debug_assertions)]
            "dev_failed_task" => bail!("Development-only failed task injection"),
            "versions" => self.versions().await,
            "loaders" => self.loaders(text(p, "minecraft")?).await,
            "server_loaders" => crate::server_loaders::options(&self, text(p, "minecraft")?).await,
            "select_instance" => {let chosen=self.store.instance(id()?)?;let mut settings=self.store.settings()?;settings.selected_instance=Some(chosen.id);self.store.put_settings(&settings)?;self.changed();Ok(Value::Null)},
            "create_instance_draft" => Ok(json!(self.create_instance_draft(serde_json::from_value(p.clone())?).await?)),
            "instance_update_review" => self.instance_update_review(p).await,
            "instance_update_apply" => Ok(json!(self.instance_update_apply(p).await?)),
            "instance_runtime_state" => self.instance_runtime_status(id()?, !p["navigation_only"].as_bool().unwrap_or(false)).await,
            "instance_install" => Ok(json!(self.instance_install(id()?).await?)),
            "instance_retry_validation" => Ok(json!(self.instance_retry_validation(id()?).await?)),
            "instance_start_over" => Ok(json!(self.instance_start_over(id()?).await?)),
            "create_instance" => Ok(json!(
                self.create_instance(serde_json::from_value(p.clone())?)
                    .await?
            )),
            "repair_instance" => Ok(json!(self.repair_instance(id()?).await?)),
            "launch" => {
                self.launch_target(
                    id()?,
                    text(p, "account_id")?,
                    p["vr"].as_bool().unwrap_or(false),
                    p["server"].as_str(),
                    p["world"].as_str(),
                )
                .await
            }
            "save_instance" => {
                let _lock = self.lock(id()?).await;
                self.ensure_stopped(id()?)?;
                let mut i = self.store.instance(id()?)?;
                if let Some(v) = p["name"].as_str() {
                    ensure!(
                        !v.trim().is_empty()
                            && v.chars().count() <= 64
                            && !v.chars().any(char::is_control),
                        "Choose a valid instance name"
                    );
                    i.name = v.trim().into();
                }
                if let Some(v) = p["ram_mb"].as_u64() {
                    self.validate_ram(v)?;
                    i.ram_mb = v;
                }
                if let Some(v) = p["favorite"].as_bool() {
                    i.favorite = v;
                }
                if p.get("custom_java").is_some() {
                    i.custom_java = p["custom_java"]
                        .as_str()
                        .filter(|s| !s.is_empty())
                        .map(String::from);
                }
                if p.get("jvm_args").is_some() {
                    let args: Vec<String> = serde_json::from_value(p["jvm_args"].clone())?;
                    ensure!(
                        args.len() <= 64
                            && args.iter().all(|s| s.len() < 2048
                                && !s.contains('\0')
                                && !s.starts_with("-Xmx")
                                && !s.starts_with("-Xms")),
                        "Invalid JVM arguments"
                    );
                    i.jvm_args = args;
                }
                self.store.put_instance(&i)?;
                self.changed();
                Ok(json!(i))
            }
            "duplicate_instance" => {
                let key = id()?.to_string();
                let worlds = p["worlds"].as_bool().unwrap_or(false);
                let _lock = self.lock(&key).await;
                let app = self.clone();
                Ok(json!(
                    tasks::blocking(move || app.duplicate_inner(&key, worlds)).await??
                ))
            }
            "delete_instance" => {
                let key = id()?.to_string();
                let _lock = self.lock(&key).await;
                let app = self.clone();
                tasks::blocking(move || app.delete_instance_inner(&key)).await??;
                Ok(Value::Null)
            }
            "save_settings" => {
                let s: Settings = serde_json::from_value(p.clone())?;
                launcher_update::validate_channel(&s.update_channel)?;
                if s.microsoft_development_override_enabled {
                    ensure!(s.developer_mode,"Enable Developer Mode before using a Microsoft development override");
                    microsoft_config::MicrosoftConfig::resolve(&s)?;
                }
                self.validate_ram(s.default_ram_mb)?;
                self.store.put_settings(&s)?;
                self.changed();
                Ok(json!(s))
            }
            "install_java" => Ok(json!(
                self.install_java(
                    p["major"].as_u64().context("Java major version required")? as u32
                )
                .await?
            )),
            "microsoft_auth_diagnostics" => self.microsoft_diagnostics(),
            "microsoft_storage_probe" => self.microsoft_storage_probe().await,
            "microsoft_save_development_config" => self.save_microsoft_development_config(p),
            "microsoft_test_configuration" => self.test_microsoft_configuration(p).await,
            "default_skins" => Ok(json!(self.default_skins()?)),
            "apply_skin" => {
                self.apply_skin(id()?, text(p, "png")?, text(p, "model")?).await?;
                Ok(Value::Null)
            }
            "account_refresh" => Ok(json!(self.account_refresh(id()?).await?)),
            "auth_begin" => self.auth_begin_for(p["attemptId"].as_str()).await,
            "auth_browser_login" => self.auth_browser_login(p["attemptId"].as_str()).await,
            "auth_poll" => self.auth_poll_for(p["attemptId"].as_str()).await,
            "auth_cancel" => {
                self.auth_cancel(p["attemptId"].as_str()).await;
                Ok(Value::Null)
            }
            "logout" => {
                self.logout(id()?).await?;
                Ok(Value::Null)
            }
            "search" => {
                self.provider
                    .search(
                        p["query"].as_str().unwrap_or(""),
                        p["kind"].as_str().unwrap_or("mod"),
                        p["minecraft"].as_str(),
                        p["loader"].as_str(),
                        p["offset"].as_u64().unwrap_or(0),
                        p["sort"].as_str().unwrap_or("downloads"),
                    )
                    .await
            }
            "project" => self.provider.project(id()?).await,
            "project_versions" => Ok(json!(
                self.provider
                    .versions(id()?, p["minecraft"].as_str(), p["loader"].as_str())
                    .await?
            )),
            "mod_plan" => Ok(json!(
                self.mod_plan(id()?, text(p, "project_id")?, p["version_id"].as_str())
                    .await?
            )),
            "install_mod_plan" => Ok(json!(
                self.install_mod_plan(serde_json::from_value(p.clone())?)
                    .await?
            )),
            "mod_action" => Ok(json!(
                self.mod_action(id()?, text(p, "project_id")?, text(p, "action")?)
                    .await?
            )),
            "mod_updates" => self.mod_updates(id()?).await,
            "mod_check" => {
                let app = self.clone();
                let key = id()?.to_string();
                Ok(json!(
                    tasks::blocking(move || mods::scan(
                        &app.store.game(&key)?,
                        &app.store.instance(&key)?
                    ))
                    .await??
                ))
            }
            "mod_upload_preview" => {
                let app = self.clone();
                let key = id()?.to_string();
                let path = PathBuf::from(text(p, "path")?);
                tasks::blocking(move || app.mod_upload_preview(&key, &path)).await?
            }
            "mod_upload_dependency_plans" => Ok(json!(self.mod_upload_dependency_plans(
                id()?, Path::new(text(p,"path")?), text(p,"sha256")?
            ).await?)),
            "import_file" => Ok(json!(
                self.import_file_reviewed(
                    id()?,
                    Path::new(text(p, "path")?),
                    text(p, "kind")?,
                    p["confirmed"].as_bool().unwrap_or(false),
                    p["sha256"].as_str()
                )
                .await?
            )),
            "instance_image" => self.instance_image(id()?),
            "instance_image_set" => self.instance_image_set(id()?,text(p,"mode")?,p["path"].as_str()),
            "content_artwork_refresh" => self.content_artwork_refresh(id()?).await,
            "pack_begin" => Ok(json!(self.pack_begin(Path::new(text(p,"path")?),p["name"].as_str(),serde_json::from_value(p.clone())?)?)),
            "pack_job" => Ok(json!(self.pack_job_status(id()?)?)),
            "pack_resume" => Ok(json!(self.pack_resume(id()?).await?)),
            "pack_job_control" => self.pack_job_control(id()?,text(p,"control")?),
            "pack_resolve_preview" => self.pack_resolve_preview(id()?),
            "pack_resolve_apply" => self.pack_resolve_apply(id()?,text(p,"token")?),
            "pack_preview" => {
                let app = self.clone();
                let path = PathBuf::from(text(p, "path")?);
                tasks::blocking(move || app.pack_preview(&path)).await?
            }
            "pack_import" | "pack_import_options" => Ok(json!(
                self.pack_import_options(
                    Path::new(text(p, "path")?),
                    p["name"].as_str(),
                    serde_json::from_value(p.clone())?
                )
                .await?
            )),
            "pack_update_preview" => {
                let app = self.clone();
                let key = id()?.to_string();
                let path = PathBuf::from(text(p, "path")?);
                tasks::blocking(move || app.pack_update_preview(&key, &path)).await?
            }
            "pack_update" => Ok(json!(
                self.pack_update(
                    id()?,
                    Path::new(text(p, "path")?),
                    serde_json::from_value(p.clone())?
                )
                .await?
            )),
            "pack_export_options" => {
                let key = id()?.to_string();
                let path = PathBuf::from(text(p, "path")?);
                let include = p["include_files"].as_bool().unwrap_or(false);
                let app = self.clone();
                let _lock = self.lock(&key).await;
                tasks::blocking(move || app.pack_export_options(&key, &path, include)).await?
            }
            "pack_download" => {
                self.pack_download(text(p, "project_id")?, p["version_id"].as_str())
                    .await
            }
            "pack_export" => {
                let key = id()?.to_string();
                let path = PathBuf::from(text(p, "path")?);
                let _lock = self.lock(&key).await;
                let app = self.clone();
                tasks::blocking(move || app.pack_export(&key, &path)).await??;
                Ok(Value::Null)
            }
            "vr_options" => self.vr_options().await,
            "vr_runtime" => Ok(self.vr_runtime()),
            "start_steamvr" => {
                self.start_steamvr()?;
                Ok(Value::Null)
            }
            "vr_create" => Ok(json!(
                self.vr_create(
                    text(p, "name")?,
                    text(p, "minecraft")?,
                    text(p, "version_id")?,
                    p["ram_mb"].as_u64().unwrap_or(6144)
                )
                .await?
            )),
            "files" => {
                let key = id()?.to_string();
                let kind = text(p, "kind")?.to_string();
                let app = self.clone();
                tasks::blocking(move || app.files(&key, &kind)).await?
            }
            "backups" => self.backups(id()?),
            "backup" => {
                let key = id()?.to_string();
                let world = p["world"].as_str().map(String::from);
                let _lock = self.lock(&key).await;
                let app = self.clone();
                Ok(json!(
                    tasks::blocking(move || app.backup_inner(&key, world.as_deref())).await??
                ))
            }
            "snapshot" => {
                let key = id()?.to_string();
                let label = p["label"].as_str().unwrap_or("Manual snapshot").to_string();
                let _lock = self.lock(&key).await;
                let app = self.clone();
                Ok(json!(
                    tasks::blocking(move || app.snapshot_inner(&app.store.instance(&key)?, &label))
                        .await??
                ))
            }
            "restore" => {
                let key = id()?.to_string();
                let name = text(p, "name")?.to_string();
                let _lock = self.lock(&key).await;
                let app = self.clone();
                tasks::blocking(move || {
                    if name.starts_with("snapshot-") {
                        Ok(json!(app.restore_snapshot_inner(&key, &name)?))
                    } else {
                        app.restore_worlds_inner(&key, &name)?;
                        Ok(Value::Null)
                    }
                })
                .await?
            }
            "world_action" => {
                let key = id()?.to_string();
                let name = text(p, "name")?.to_string();
                let action = text(p, "action")?.to_string();
                let path = p["path"].as_str().map(PathBuf::from);
                let _lock = self.lock(&key).await;
                let app = self.clone();
                tasks::blocking(move || {
                    app.world_action_inner(&key, &name, &action, path.as_deref())
                })
                .await?
            }
            "screenshot_action" => {
                let _lock = self.lock(id()?).await;
                self.screenshot_action(
                    id()?,
                    text(p, "name")?,
                    text(p, "action")?,
                    p["path"].as_str().map(Path::new),
                )
            }
            "logs" => Ok(json!(self.read_log(id()?)?)),
            "launch_progress" => {
                let instance_id=id()?;
                self.store.instance(instance_id)?;
                let running=self.is_running(instance_id);
                let pid=self.running.recover().get(instance_id).copied().or_else(|| {
                    if !running{return None;}
                    let marker=self.store.game(instance_id).ok()?.join("running.json");
                    let value:Value=serde_json::from_slice(&fs::read(marker).ok()?).ok()?;
                    u32::try_from(value["pid"].as_u64()?).ok()
                });
                let window_visible=pid.filter(|_|running).and_then(game_process::visible_window);
                let log = if p["include_log"].as_bool().unwrap_or(true) {
                    let path=security::safe_join(&self.store.game(id()?)?,"logs/spudzware-console.log")?;
                    crate::diagnostics::tail(&path,32*1024)?
                } else { String::new() };
                Ok(json!({"running":running,"windowVisible":window_visible,"log":log}))
            }
            "export_logs" => {
                let path = PathBuf::from(text(p, "path")?);
                ensure!(!path.exists(), "Choose a new log filename");
                fs::write(path, self.read_log(id()?)?)?;
                Ok(Value::Null)
            }
            "doctor" => self.diagnose(id()?),
            "troubleshoot" => self.troubleshoot(id()?).await,
            "safe_mode" => Ok(json!(
                self.safe_mode(id()?, p["restore"].as_bool().unwrap_or(false))
                    .await?
            )),
            "downloads" => Ok(json!(self.downloads.tasks())),
            "cancel_download" => {
                self.downloads.cancel(id()?);
                Ok(Value::Null)
            }
            "clear_downloads" => {
                self.downloads.clear();
                self.changed();
                Ok(Value::Null)
            }
            "storage" => {
                let root = self.store.root.clone();
                Ok(tasks::blocking(move || {
                    json!(
                        ["instances", "downloads", "cache", "java", "backups", "logs"]
                            .into_iter()
                            .map(
                                |name| json!({"name":name,"bytes":storage::size(&root.join(name))})
                            )
                            .collect::<Vec<_>>()
                    )
                })
                .await?)
            }
            "clear_cache" => {
                ensure!(
                    self.running_ids().is_empty()
                        && !self
                            .store
                            .instances()?
                            .iter()
                            .any(|i| i.status == "installing")
                        && !self
                            .downloads
                            .tasks()
                            .iter()
                            .any(|t| download::Downloads::active(&t.status)),
                    "Wait for games and installations to finish before clearing cache"
                );
                let root = self.store.root.join("cache");
                ensure!(
                    !fs::symlink_metadata(&root)?.file_type().is_symlink(),
                    "Cleanup cannot follow a linked cache folder"
                );
                let app = self.clone();
                tasks::blocking(move || -> Result<()> {
                    tasks::stage("Removing confirmed cached download files")?;
                    for e in fs::read_dir(root)? {
                        let e = e?;
                        if e.file_type()?.is_file() {
                            fs::remove_file(e.path())?;
                        }
                    }
                    app.changed();
                    Ok(())
                })
                .await??;
                Ok(Value::Null)
            }
            "save_server" => {
                let s: Server = serde_json::from_value(p.clone())?;
                self.store.put_server(&s)?;
                self.changed();
                Ok(json!(s))
            }
            "delete_server" => {
                self.store.remove_server(id()?)?;
                self.changed();
                Ok(Value::Null)
            }
            "open_folder" => {
                let root = if let Some(key) = p["id"].as_str() {
                    self.store.instance(key)?;
                    let game = self.store.game(key)?;
                    let folder = p["folder"].as_str().unwrap_or("");
                    ensure!(
                        [
                            "",
                            "mods",
                            "config",
                            "saves",
                            "screenshots",
                            "resourcepacks",
                            "shaderpacks",
                            "logs"
                        ]
                        .contains(&folder),
                        "Folder is not permitted"
                    );
                    game.join(folder)
                } else {
                    let folder = p["folder"].as_str().unwrap_or("");
                    ensure!(
                        ["", "java", "backups", "logs", "downloads", "cache"].contains(&folder),
                        "Folder is not permitted"
                    );
                    self.store.root.join(folder)
                };
                fs::create_dir_all(&root)?;
                open::that(root)?;
                Ok(Value::Null)
            }
            "open_url" => {
                let url = reqwest::Url::parse(text(p, "url")?)?;
                ensure!(
                    url.scheme() == "https"
                        && url.username().is_empty()
                        && url.password().is_none(),
                    "Only HTTPS web links may be opened"
                );
                open::that(url.as_str())?;
                Ok(Value::Null)
            }
            _ => bail!("Unknown launcher action: {}", r.action),
        }
    }
}
pub fn open_recovery_path(path: &Path) -> Result<()> {
    ensure!(path.exists(), "This recovery location does not exist yet");
    open::that(path)?;
    Ok(())
}
fn text<'a>(value: &'a Value, key: &str) -> Result<&'a str> {
    value[key]
        .as_str()
        .with_context(|| format!("Missing {key}"))
}
fn capture<R: tokio::io::AsyncRead + Unpin + Send + 'static>(
    pipe: R,
    path: PathBuf,
    secrets: Vec<String>,
    events: broadcast::Sender<Event>,
    id: String,
    diagnostics: Arc<Diagnostics>,
    optimized: bool,
) -> tokio::task::JoinHandle<()> {
    tokio::spawn(async move {
        use tokio::io::AsyncWriteExt;
        let result = async {
            let mut reader = BufReader::new(pipe);
            let mut line = Vec::new();
            let file = tokio::fs::OpenOptions::new()
                .create(true)
                .append(true)
                .open(&path)
                .await?;
            let mut written = file.metadata().await?.len();
            let mut file = tokio::io::BufWriter::with_capacity(16*1024,file);
            let mut last = std::time::Instant::now();
            let flush_delay = std::time::Duration::from_millis(200);
            let mut flush = Box::pin(tokio::time::sleep(flush_delay));
            loop {
                let bytes = tokio::select! {
                    bytes = reader.fill_buf() => match bytes {
                        Ok(bytes)=>bytes,
                        Err(error)=>{file.flush().await?;return Err(error.into());}
                    },
                    _ = &mut flush, if !optimized || !file.buffer().is_empty() => {
                        file.flush().await?;
                        flush.as_mut().reset(tokio::time::Instant::now()+flush_delay);
                        continue;
                    }
                };
                if bytes.is_empty() {
                    if !line.is_empty() {
                        file.write_all(
                            redact(&String::from_utf8_lossy(&line), &secrets).as_bytes(),
                        )
                        .await?;
                    }
                    break;
                }
                let newline = bytes.iter().position(|b| *b == b'\n');
                let count = newline
                    .map(|p| p + 1)
                    .unwrap_or(bytes.len())
                    .min(65536usize.saturating_sub(line.len()));
                line.extend_from_slice(&bytes[..count]);
                reader.consume(count);
                if line.last() == Some(&b'\n') || line.len() >= 65536 {
                    let text = redact(&String::from_utf8_lossy(&line), &secrets);
                    line.clear();
                    if file.buffer().is_empty() { flush.as_mut().reset(tokio::time::Instant::now()+flush_delay); }
                    file.write_all(text.as_bytes()).await?;
                    written += text.len() as u64;
                    if written >= 2 * 1024 * 1024 {
                        file.flush().await?;
                        drop(file);
                        let old = path.with_extension("log.1");
                        let _ = tokio::fs::remove_file(&old).await;
                        tokio::fs::rename(&path, &old).await?;
                        file = tokio::io::BufWriter::with_capacity(16*1024,tokio::fs::OpenOptions::new()
                            .create(true)
                            .append(true)
                            .open(&path)
                            .await?);
                        written = 0;
                    }
                    // The desktop UI reads bounded logs only when its log panel is open.
                    // Experimental mode keeps disk capture, without unused UI log events.
                    if !optimized && last.elapsed() > std::time::Duration::from_millis(200) {
                        let _ = events.send(Event {
                            topic: "log".into(),
                            data: json!({"instance_id":id,"line":text}),
                        });
                        last = std::time::Instant::now();
                    }
                }
            }
            file.flush().await?;
            Ok::<_, anyhow::Error>(())
        }
        .await;
        if let Err(e) = result {
            diagnostics.error("minecraft-console", &format!("{e:#}"));
        }
    })
}

#[cfg(test)] mod console_capture_tests {
    use super::*;
    use tokio::io::AsyncWriteExt;
    fn setup()->(tempfile::TempDir,PathBuf,broadcast::Sender<Event>,Arc<Diagnostics>){
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join("console.log");let (events,_)=broadcast::channel(16);let diagnostics=Diagnostics::new(dir.path().into());(dir,path,events,diagnostics)
    }
    #[cfg(windows)] fn io_writes()->u64{
        use std::ffi::c_void;
        #[repr(C)]#[derive(Default)]struct Counts{read_ops:u64,write_ops:u64,other_ops:u64,read_bytes:u64,write_bytes:u64,other_bytes:u64}
        #[link(name="kernel32")]unsafe extern "system"{fn GetCurrentProcess()->*mut c_void;fn GetProcessIoCounters(process:*mut c_void,counts:*mut Counts)->i32;}
        let mut counts=Counts::default();assert_ne!(unsafe{GetProcessIoCounters(GetCurrentProcess(),&mut counts)},0);counts.write_ops
    }
    #[tokio::test] async fn quiet_output_flushes_while_pipe_stays_open_and_redacts_split_input(){
        let (_dir,path,events,diagnostics)=setup();let (mut writer,reader)=tokio::io::duplex(1024);
        let task=capture(reader,path.clone(),vec!["fixture-private-token".into()],events,"fixture".into(),diagnostics,true);
        writer.write_all(b"access_token=fixture-").await.unwrap();writer.write_all(b"private-token\nready\n").await.unwrap();
        tokio::time::timeout(std::time::Duration::from_secs(3),async{
            loop{if tokio::fs::read_to_string(&path).await.unwrap_or_default().contains("ready\n"){break;}tokio::time::sleep(std::time::Duration::from_millis(20)).await;}
        }).await.unwrap();
        let text=tokio::fs::read_to_string(&path).await.unwrap();assert!(!text.contains("fixture-private-token"));assert!(text.contains("[REDACTED]"));
        // This second burst arrives after the interval's immediate first tick.
        writer.write_all(b"later quiet output\n").await.unwrap();
        tokio::time::timeout(std::time::Duration::from_secs(3),async{
            loop{if tokio::fs::read_to_string(&path).await.unwrap().contains("later quiet output\n"){break;}tokio::time::sleep(std::time::Duration::from_millis(20)).await;}
        }).await.unwrap();
        writer.write_all(b"last fragment without newline").await.unwrap();drop(writer);task.await.unwrap();
        assert!(tokio::fs::read_to_string(path).await.unwrap().ends_with("last fragment without newline"));
    }
    #[tokio::test] async fn burst_output_drains_all_bytes_and_rotation_preserves_the_tail(){
        let (_dir,path,events,diagnostics)=setup();let (mut writer,reader)=tokio::io::duplex(32768);
        let task=capture(reader,path.clone(),vec![],events,"fixture".into(),diagnostics,true);
        let line=format!("{}\n","startup fixture ".repeat(60));let expected=line.repeat(2300)+"final startup marker\n";
        #[cfg(windows)]let before_writes=io_writes();
        let began=std::time::Instant::now();writer.write_all(expected.as_bytes()).await.unwrap();drop(writer);
        tokio::time::timeout(std::time::Duration::from_secs(10),task).await.unwrap().unwrap();
        let before=tokio::fs::read_to_string(path.with_extension("log.1")).await.unwrap();let tail=tokio::fs::read_to_string(path).await.unwrap();
        assert!(tail.ends_with("final startup marker\n"));assert_eq!(before+&tail,expected);
        println!("CONSOLE_BURST bytes={} ms={}",expected.len(),began.elapsed().as_millis());
        #[cfg(windows)]{let writes=io_writes().saturating_sub(before_writes);println!("CONSOLE_IO lines=2301 writeOperations={writes}");assert!(writes<575,"Startup logging should batch writes, not write every line");}
    }
    #[tokio::test] async fn optimized_capture_keeps_logs_without_unused_ui_events_and_normal_mode_keeps_events(){
        for optimized in [false,true] {
            let (_dir,path,events,diagnostics)=setup();let mut notifications=events.subscribe();let (mut writer,reader)=tokio::io::duplex(4096);
            let task=capture(reader,path.clone(),vec![],events,"fixture".into(),diagnostics,optimized);
            tokio::time::sleep(std::time::Duration::from_millis(220)).await;
            writer.write_all(b"game started\n").await.unwrap();drop(writer);task.await.unwrap();
            assert_eq!(tokio::fs::read_to_string(path).await.unwrap(),"game started\n");
            if optimized { assert!(notifications.try_recv().is_err()); } else {assert_eq!(notifications.try_recv().unwrap().topic,"log");}
        }
    }
    #[tokio::test] async fn a_pipe_read_failure_flushes_complete_lines_and_reports_the_error(){
        struct FailsAfterLine{sent:bool}
        impl tokio::io::AsyncRead for FailsAfterLine{
            fn poll_read(mut self:std::pin::Pin<&mut Self>,_:&mut std::task::Context<'_>,out:&mut tokio::io::ReadBuf<'_>)->std::task::Poll<std::io::Result<()>>{
                if self.sent{return std::task::Poll::Ready(Err(std::io::Error::other("fixture read failure")));}
                self.sent=true;out.put_slice(b"last complete error context\n");std::task::Poll::Ready(Ok(()))
            }
        }
        let (dir,path,events,diagnostics)=setup();capture(FailsAfterLine{sent:false},path.clone(),vec![],events,"fixture".into(),diagnostics,true).await.unwrap();
        assert_eq!(tokio::fs::read_to_string(path).await.unwrap(),"last complete error context\n");
        assert!(tokio::fs::read_to_string(dir.path().join("logs/errors.log")).await.unwrap().contains("fixture read failure"));
    }
}
