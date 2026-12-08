use launcher_core::{launcher_update, service_flow, tasks, Launcher};
use serde_json::{json, Value};
use std::{
    sync::{
        atomic::{AtomicU64, Ordering},
        Arc, Mutex,
    },
    time::{Duration, Instant},
};
use tauri::Emitter;
use tauri_plugin_updater::UpdaterExt;

struct Prepared {
    update: Option<tauri_plugin_updater::Update>,
    version: String,
    bytes: Vec<u8>,
    created: Instant,
    channel: String,
}
#[derive(Default)]
pub struct Updates {
    cached: Mutex<Option<Value>>,
    gate: tokio::sync::Mutex<()>,
    downloads: service_flow::Flow<()>,
    prepared: Mutex<Option<Prepared>>,
}
fn public_key(app: &tauri::AppHandle) -> Option<String> {
    let value = app.config().plugins.0.get("updater")?["pubkey"]
        .as_str()?
        .trim();
    launcher_update::public_key(value).ok()?;
    Some(value.to_owned())
}
impl Updates {
    pub async fn require_current(&self, app: &tauri::AppHandle, core: &Arc<Launcher>) -> Result<(), String> {
        if self.cached.lock().unwrap_or_else(|p|p.into_inner()).is_none() {
            self.check(app, core).await?;
        }
        let started=Instant::now();
        loop {
            let value=self.status(app);
            if value["available"] == true && value["required"] == true {
                return Err(format!("SPUDZWARE {} is required before starting Minecraft. Open Settings → About to install the signed update.", value["version"].as_str().unwrap_or("update")));
            }
            if value["status"] != "checking" { return Ok(()); }
            if started.elapsed()>Duration::from_secs(65) { return Err("The startup update check is still running. Try Play again after it finishes.".into()); }
            tokio::time::sleep(Duration::from_millis(100)).await;
        }
    }
    pub fn required(&self, app: &tauri::AppHandle) -> bool {
        let value=self.status(app);value["available"] == true && value["required"] == true
    }
    pub fn status(&self, app: &tauri::AppHandle) -> Value {
        let mut prepared = self.prepared.lock().unwrap_or_else(|p| p.into_inner());
        if prepared
            .as_ref()
            .is_some_and(|p| p.created.elapsed() > Duration::from_secs(3600))
        {
            *prepared = None;
        }
        let ready = prepared.is_some();
        drop(prepared);
        let mut value=self.cached.lock().unwrap_or_else(|p|p.into_inner()).clone().unwrap_or_else(||json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":"stable","available":false,"checked":false,"status":"idle"}));
        value["keyConfigured"] = json!(public_key(app).is_some());
        value["installSupported"] = json!(cfg!(all(windows, target_arch = "x86_64")));
        value["downloadReady"] = json!(ready);
        value
    }
    fn set(&self, app: &tauri::AppHandle, value: Value) {
        *self.cached.lock().unwrap_or_else(|p| p.into_inner()) = Some(value);
        let _ = app.emit("launcher-update-status", self.status(app));
    }
    fn progress(
        app: &tauri::AppHandle,
        step: &str,
        received: u64,
        total: Option<u64>,
        cancellable: bool,
    ) {
        let _ = app.emit(
            "launcher-update-progress",
            json!({"received":received,"total":total,"step":step,"cancellable":cancellable}),
        );
    }
    pub async fn check(
        &self,
        app: &tauri::AppHandle,
        core: &Arc<Launcher>,
    ) -> Result<Value, String> {
        let _gate = self
            .gate
            .try_lock()
            .map_err(|_| "A launcher update operation is already active".to_string())?;
        let channel=core.store.settings().map_err(|e| e.to_string())?.update_channel;
        let previous=self.status(app);
        let mut checking=previous.clone();checking["status"]=json!("checking");checking["error"]=Value::Null;
        self.set(app,checking);
        let value = match launcher_update::check_selected_release(&core.local_host.api, &channel).await {
            Ok(launcher_update::ReleaseStatus::Available(manifest)) => {
                let mut prepared = self.prepared.lock().unwrap_or_else(|p| p.into_inner());
                if prepared
                    .as_ref()
                    .is_some_and(|p| p.version != manifest.version || p.channel != manifest.channel)
                {
                    *prepared = None;
                }
                json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":manifest.channel,"available":true,"checked":true,"status":"available","version":manifest.version,"notes":manifest.notes,"required":manifest.required_for(env!("CARGO_PKG_VERSION")),"minimumVersion":manifest.minimum_version})
            }
            Ok(launcher_update::ReleaseStatus::UpToDate) => {
                *self.prepared.lock().unwrap_or_else(|p| p.into_inner()) = None;
                json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":channel,"available":false,"checked":true,"status":"up_to_date"})
            }
            Ok(launcher_update::ReleaseStatus::NoRelease) => {
                *self.prepared.lock().unwrap_or_else(|p| p.into_inner()) = None;
                json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":channel,"available":false,"checked":true,"status":"no_release"})
            }
            Err(e) => {
                let error = launcher_core::security::redact(&format!("{e:#}"), &[]);
                core.diagnostics.error("launcher-update-check", &error);
                let mut failed=previous;failed["status"]=json!("failed");failed["checked"]=json!(true);
                failed["error"]=json!(format!("Could not check for updates. Check your connection and retry. {error}"));failed
            }
        };
        self.set(app, value);
        Ok(self.status(app))
    }
    pub fn cancel(&self, attempt: &str) -> Result<Value, String> {
        self.downloads
            .cancel(attempt)
            .map_err(|_| "Invalid update-download attempt".to_string())?;
        Ok(Value::Null)
    }
    pub async fn download(
        &self,
        app: &tauri::AppHandle,
        core: &Arc<Launcher>,
        attempt: &str,
    ) -> Result<Value, String> {
        let _gate = self
            .gate
            .try_lock()
            .map_err(|_| "A launcher update operation is already active".to_string())?;
        let result=async {
            let channel=core.store.settings()?.update_channel;
            let key=public_key(app).ok_or_else(||anyhow_error("Update installation is disabled until a valid publisher signing key is configured"))?;
            if !cfg!(all(windows,target_arch="x86_64")) { return Err(anyhow_error("The Stable update package targets Windows x64")); }
            let flow=self.downloads.begin(attempt).map_err(|_|anyhow_error("This update download was cancelled or already used. Wait a few seconds and try again."))?;
            flow.set(())?;
            *self.prepared.lock().unwrap_or_else(|p|p.into_inner())=None;
            let task=core.tasks.begin("launcher_update_install",&json!({}))?;
            let completion=tasks::CompletionGuard::new(task.clone());
            let result=tasks::scope(task,flow.run(async {
                tasks::stage("Checking the publisher's signed Stable release")?;
                Self::progress(app,"Checking for updates…",0,None,true);
                let release = match launcher_update::check_selected_release(&core.local_host.api, &channel).await? {
                    launcher_update::ReleaseStatus::Available(release)=>release,
                    launcher_update::ReleaseStatus::NoRelease=>return Err(anyhow_error("No SPUDZWARE Launcher update has been published on the Stable channel yet.")),
                    launcher_update::ReleaseStatus::UpToDate=>return Err(anyhow_error("SPUDZWARE Launcher is up to date.")),
                };
                let channel=release.channel.clone();
                if let Some(artifact)=release.platforms.get("windows-x86_64").filter(|artifact|artifact.url.contains("/api/launcher/releases/windows/")) {
                    let required=release.required_for(env!("CARGO_PKG_VERSION"));
                    let version=release.version.clone();
                    let notes=release.notes.clone();
                    self.set(app,json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":channel,"available":true,"checked":true,"status":"downloading","version":version,"notes":notes,"required":required}));
                    tasks::stage("Downloading the approved Windows installer")?;
                    Self::progress(app,"Downloading update…",0,Some(artifact.size),true);
                    let path=core.downloads.fetch_limited(&artifact.url,&std::collections::BTreeMap::from([("sha256".into(),artifact.sha256.clone())]),"SPUDZWARE Launcher update",artifact.size).await?;
                    Self::progress(app,"Verifying signature…",0,None,false);
                    let size=artifact.size;
                    let bytes=tasks::blocking(move||->anyhow::Result<Vec<u8>>{
                        use std::io::Read;
                        let mut bytes=Vec::new();
                        std::fs::File::open(path)?.take(size+1).read_to_end(&mut bytes)?;
                        Ok(bytes)
                    }).await??;
                    flow.check()?;tasks::check()?;
                    launcher_update::verify_download(&bytes,&release,&key)?;
                    let total=bytes.len() as u64;
                    *self.prepared.lock().unwrap_or_else(|p|p.into_inner())=Some(Prepared {update:None,version:version.clone(),bytes,created:Instant::now(),channel:channel.clone()});
                    Self::progress(app,"Signature verified. Ready to install when you choose.",total,Some(total),false);
                    self.set(app,json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":channel,"available":true,"checked":true,"status":"downloaded","version":version,"notes":notes,"required":required}));
                    return Ok(self.status(app));
                }
                let endpoint=launcher_core::spudzware_account::api_url(&launcher_update::update_path_for(&channel)?)?;
                let updater=app.updater_builder().target("windows-x86_64").pubkey(key.clone()).endpoints(vec![endpoint])?.timeout(Duration::from_secs(600))
                    .configure_client(|client|client.https_only(true).redirect(reqwest::redirect::Policy::none()).connect_timeout(Duration::from_secs(10)).read_timeout(Duration::from_secs(30))).build()?;
                let update=tokio::time::timeout(Duration::from_secs(30),updater.check()).await.map_err(|_|anyhow_error("Update metadata did not respond in time"))??.ok_or_else(||anyhow_error("No newer Stable launcher release is available"))?;
                launcher_update::validate_artifact_url(update.download_url.as_str())?;
                let manifest:launcher_update::UpdateManifest=serde_json::from_value(update.raw_json.clone())?;
                manifest.validate_for(&channel)?;
                let required=manifest.required_for(env!("CARGO_PKG_VERSION"));
                let version=manifest.version.clone();let notes=manifest.notes.clone();
                self.set(app,json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":channel,"available":true,"checked":true,"status":"downloading","version":version,"notes":notes,"required":required,"minimumVersion":manifest.minimum_version}));
                tasks::stage("Downloading the signed launcher update")?;
                let received=Arc::new(AtomicU64::new(0));let size=received.clone();let overflow=Arc::new(tokio::sync::Notify::new());let limit=overflow.clone();let handle=app.clone();let verify_handle=app.clone();
                let download=update.download(move|chunk,total| {
                    let count=size.fetch_add(chunk as u64,Ordering::SeqCst)+chunk as u64;
                    if count>256*1024*1024 || total.is_some_and(|v|v>256*1024*1024) { limit.notify_one(); }
                    Self::progress(&handle,"Downloading update…",count,total,true);
                },move||Self::progress(&verify_handle,"Verifying signature…",0,None,false));
                let bytes=tokio::select! { r=download=>r.map_err(update_error)?, _=overflow.notified()=>return Err(anyhow_error("The update package exceeds the 256 MB safety limit")) };
                // Tauri download() must verify the artifact and its signed version before returning.
                flow.check()?;tasks::check()?;
                launcher_update::verify_download(&bytes,&manifest,&key)?;
                let total=bytes.len() as u64;
                *self.prepared.lock().unwrap_or_else(|p|p.into_inner())=Some(Prepared {update:Some(update),version:version.clone(),bytes,created:Instant::now(),channel:channel.clone()});
                Self::progress(app,"Signature verified. Ready to install when you choose.",total,Some(total),false);
                self.set(app,json!({"currentVersion":env!("CARGO_PKG_VERSION"),"channel":channel,"available":true,"checked":true,"status":"downloaded","version":version,"notes":notes,"required":required,"minimumVersion":manifest.minimum_version}));
                Ok(self.status(app))
            })).await;
            completion.finish(&result);self.downloads.finish(attempt);result
        }.await;
        if let Err(error) = &result {
            *self.prepared.lock().unwrap_or_else(|p| p.into_inner()) = None;
            let mut value = self.status(app);
            let message = launcher_core::security::redact(&format!("{error:#}"), &[]);
            let cancelled = message.to_ascii_lowercase().contains("cancel");
            value["status"] = json!(if cancelled { "cancelled" } else { "failed" });
            value["error"] = json!(if cancelled {
                "Update download cancelled.".to_owned()
            } else {
                message.clone()
            });
            self.set(app, value);
            Self::progress(app, "Update download stopped", 0, None, false);
            core.diagnostics.error("launcher-update-download", &message);
        }
        result.map_err(|e| {
            let message = launcher_core::security::redact(&format!("{e:#}"), &[]);
            if message.to_ascii_lowercase().contains("cancel") {
                "Update download cancelled.".to_owned()
            } else {
                message
            }
        })
    }
    pub async fn install(
        &self,
        app: &tauri::AppHandle,
        core: &Arc<Launcher>,
        stop_hosting: bool,
        before_install: impl FnOnce(),
    ) -> Result<Value, String> {
        let result=async {
            let _gate=self.gate.try_lock().map_err(|_|anyhow_error("A launcher update operation is already active"))?;
            public_key(app).ok_or_else(||anyhow_error("A valid publisher public signing key is required"))?;
            if !cfg!(all(windows,target_arch="x86_64")) {return Err(anyhow_error("The Stable update package targets Windows x64"));}
            if !core.running_ids().is_empty() {return Err(anyhow_error("Close Minecraft before installing the downloaded update"));}
            if core.pending.load(Ordering::SeqCst)!=0 || core.tasks.busy() {return Err(anyhow_error("Wait for active launcher operations before installing an update"));}
            if core.local_host.active()>0 && !stop_hosting {return Err(anyhow_error("A Local Hosted server is currently running. Choose Stop Hosting & Install or Install Later."));}
            let _maintenance=tokio::time::timeout(Duration::from_secs(10),core.maintenance_guard()).await.map_err(|_|anyhow_error("The launcher is busy. Install the update later."))?;
            if !core.running_ids().is_empty() || core.pending.load(Ordering::SeqCst)!=0 || core.tasks.busy() {return Err(anyhow_error("Wait for Minecraft and active launcher operations before installing an update"));}
            {let prepared=self.prepared.lock().unwrap_or_else(|p|p.into_inner());if !prepared.as_ref().is_some_and(|p|p.created.elapsed()<=Duration::from_secs(3600)) {return Err(anyhow_error("Download and verify the update before installing it"));}}
            let task=core.tasks.begin("launcher_update_install",&json!({}))?;
            let completion=tasks::CompletionGuard::new(task.clone());
            let result=tasks::scope(task,async {
                tasks::commit("Saving hosting and installing the verified launcher update")?;
                if core.local_host.active()>0 {
                    if !stop_hosting {return Err(anyhow_error("Stop Hosting & Install needs your explicit confirmation"));}
                    Self::progress(app,"Saving and stopping Local Hosting…",0,None,false);
                    tokio::time::timeout(Duration::from_secs(180),core.local_host_dispatch("local_host_stop_all",&json!({}))).await.map_err(|_|anyhow_error("Hosting did not stop in time. The update was not installed; review Local Hosting."))??;
                }
                if core.local_host.active()>0 || !core.running_ids().is_empty() {return Err(anyhow_error("Minecraft or Local Hosting is still active. The update was not installed."));}
                let prepared=self.prepared.lock().unwrap_or_else(|p|p.into_inner()).take().ok_or_else(||anyhow_error("The verified update is no longer available. Download it again."))?;
                if prepared.channel!="stable" && prepared.channel!=core.store.settings()?.update_channel {return Err(anyhow_error("Update channel changed. Check and download again."));}
                Self::progress(app,"Installing update…",prepared.bytes.len() as u64,Some(prepared.bytes.len() as u64),false);
                before_install();
                if let Some(update)=prepared.update {
                    update.install(prepared.bytes).map_err(update_error)?;
                } else {
                    start_approved_installer(&core.store.root,&prepared.version,&prepared.bytes)?;
                }
                Self::progress(app,"Restart required",0,None,false);
                Ok(json!({"installed":true,"restartRequired":true}))
            }).await;
            completion.finish(&result);result
        }.await;
        result.map_err(|e| launcher_core::security::redact(&format!("{e:#}"), &[]))
    }
}

#[cfg(windows)]
fn start_approved_installer(root: &std::path::Path, version: &str, bytes: &[u8]) -> anyhow::Result<()> {
    use std::{ffi::OsStr, os::windows::ffi::OsStrExt, path::PathBuf};
    #[link(name="shell32")]
    unsafe extern "system" {
        fn ShellExecuteW(window: isize, operation: *const u16, file: *const u16,
            parameters: *const u16, directory: *const u16, show: i32) -> isize;
    }
    fn wide(value: &OsStr) -> Vec<u16> { value.encode_wide().chain(Some(0)).collect() }
    let nsis = b"\xef\xbe\xad\xdeNullsoftInst";
    let extension=if bytes.starts_with(b"MZ") && bytes.windows(nsis.len()).any(|window|window==nsis) { "exe" }
        else if bytes.starts_with(b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1") { "msi" }
        else { return Err(anyhow_error("Unrecognized Windows installer")); };
    let installer=root.join("launcher-updates").join(format!("SPUDZWARE-{version}.{extension}"));
    launcher_core::security::atomic_write(&installer,bytes)?;
    let (file, arguments) = if extension == "exe" {
        (installer, "/P /UPDATE /R".to_owned())
    } else {
        let system=PathBuf::from(std::env::var_os("SystemRoot").ok_or_else(||anyhow_error("Windows system directory is unavailable"))?);
        (system.join("System32/msiexec.exe"),format!("/i \"{}\" /passive /norestart AUTOLAUNCHAPP=True",installer.display()))
    };
    let file=wide(file.as_os_str());
    let args=wide(OsStr::new(&arguments));
    let result=unsafe { ShellExecuteW(0,wide(OsStr::new("open")).as_ptr(),file.as_ptr(),args.as_ptr(),std::ptr::null(),5) };
    anyhow::ensure!(result>32,"Windows could not start the verified installer (code {result}).");
    std::process::exit(0);
}

#[cfg(not(windows))]
fn start_approved_installer(_: &std::path::Path, _: &str, _: &[u8]) -> anyhow::Result<()> {
    Err(anyhow_error("Windows installer is unavailable on this platform"))
}
fn update_error(error: tauri_plugin_updater::Error) -> anyhow::Error {
    use tauri_plugin_updater::Error;
    match error {
        Error::Minisign(_)
        | Error::Base64(_)
        | Error::SignatureUtf8(_)
        | Error::SignedVersionMismatch { .. }
        | Error::MissingSignedVersion => {
            anyhow_error("Update verification failed. The update was not installed.")
        }
        other => anyhow_error(&launcher_core::security::redact(&other.to_string(), &[])),
    }
}
fn anyhow_error(message: &str) -> anyhow::Error {
    anyhow::Error::msg(message.to_owned())
}
