#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]
use launcher_core::{
    diagnostics::{Diagnostics, Lifecycle, MutexExt},
    security::redact,
    Launcher, Request,
};
use serde_json::{json, Value};
use std::{
    path::PathBuf,
    sync::{Arc, Mutex, RwLock},
};
use tauri::{Emitter, Manager};
mod updater;
mod pack_open;
mod discord_presence;
mod startup_profile;
mod window_geometry;
#[cfg(windows)]
mod interface_shutdown;

// Opt-in, payload-free tracing also works before the application logger exists.
fn startup_trace(stage: &str) {
    if std::env::var_os("SPUDZWARE_STARTUP_TRACE").is_some() {
        eprintln!("SPUDZWARE startup: {stage}");
        Diagnostics::new(std::env::temp_dir().join("spudzware-startup-diagnostics"))
            .log("startup-trace.log", "INFO", "startup-stage", stage);
    }
}

const STAGES: [(&str, &str, bool); 10] = [
    ("session", "Checking the previous session", true),
    ("folders", "Preparing local folders", true),
    ("database", "Opening local database", true),
    ("settings", "Reading preferences", true),
    ("collection", "Loading your local collection", true),
    ("tasks", "Checking interrupted work", true),
    ("hardware", "Reading system information", false),
    ("java", "Detecting Java runtimes", false),
    ("vr", "Checking VR runtime processes", false),
    ("interface", "Preparing the interface", true),
];
struct Startup {
    root: PathBuf,
    path_error: Option<String>,
    core: RwLock<Option<Arc<Launcher>>>,
    gate: tokio::sync::Mutex<()>,
    info: Mutex<Value>,
    diagnostics: Arc<Diagnostics>,
    lifecycle: Mutex<Option<Lifecycle>>,
    normal_window: Mutex<Option<Value>>,
}
impl Startup {
    fn new(root: PathBuf, path_error: Option<String>) -> Self {
        let diagnostics = Diagnostics::new(root.clone());
        launcher_core::diagnostics::install_panic_hook(root.clone());
        let life = Lifecycle::begin(diagnostics.clone());
        let recovery = life.as_ref().map(|s| s.recovery).unwrap_or(true);
        let session_error = life.as_ref().err().map(|e| redact(&format!("{e:#}"), &[]));
        if let Some(error) = &session_error {
            diagnostics.error("session", error);
        }
        let stages:Vec<_>=STAGES.iter().map(|(id,label,required)|json!({"id":id,"label":label,"detail":"","state":if *id=="session"{if session_error.is_some(){"warning"}else{"complete"}}else{"waiting"},"required":required})).collect();
        Self {
            root: root.clone(),
            path_error,
            core: RwLock::new(None),
            gate: tokio::sync::Mutex::new(()),
            info: Mutex::new(
                json!({"status":"waiting","stages":stages,"recovery":recovery,"safe_mode":false,"error":session_error,"version":env!("CARGO_PKG_VERSION"),"data_dir":root,"development":cfg!(debug_assertions)}),
            ),
            diagnostics,
            normal_window: Mutex::new(None),
            lifecycle: Mutex::new(life.ok()),
        }
    }
    fn core(&self) -> Option<Arc<Launcher>> {
        self.core.read().unwrap_or_else(|p| p.into_inner()).clone()
    }
    fn snapshot(&self) -> Value {
        self.info.recover().clone()
    }
    fn emit(&self, app: &tauri::AppHandle) {
        let _ = app.emit("startup-progress", self.snapshot());
    }
    fn stage(&self, app: &tauri::AppHandle, id: &str, detail: &str) {
        let mut info = self.info.recover();
        let safe = info["safe_mode"] == true;
        if let Some(stages) = info["stages"].as_array_mut() {
            for stage in stages {
                if stage["state"] == "running" {
                    stage["state"] = json!("complete");
                }
                if stage["id"] == id {
                    stage["state"] = json!(if safe && matches!(id, "java" | "vr") {
                        "skipped"
                    } else if detail.starts_with("Warning:") {
                        "warning"
                    } else {
                        "running"
                    });
                    stage["detail"] = json!(detail);
                }
            }
        }
        drop(info);
        self.emit(app);
    }
    async fn start(self: &Arc<Self>, app: tauri::AppHandle, safe: bool) -> Result<Value, String> {
        startup_trace("startup-command-entered");
        let _gate = self.gate.lock().await;
        if let Some(core) = self.core() {
            return core.bootstrap().await.map_err(|e| format!("{e:#}"));
        }
        {
            let mut info = self.info.recover();
            info["status"] = json!("running");
            info["error"] = Value::Null;
            info["safe_mode"] = json!(safe);
            if let Some(stages) = info["stages"].as_array_mut() {
                for s in stages {
                    if s["id"] != "session" {
                        s["state"] = json!("waiting");
                    }
                }
            }
        }
        self.emit(&app);
        let result = async {
            if let Some(error) = &self.path_error {
                anyhow_error(error)?;
            }
            let copy = self.clone();
            let handle = app.clone();
            let root = self.root.clone();
            let core = tokio::task::spawn_blocking(move || {
                startup_trace("core-initialization-entered");
                Launcher::new_with_stage(root, safe, &|id, detail| copy.stage(&handle, id, detail))
            })
            .await
            .map_err(|e| format!("Startup worker stopped: {e}"))?
            .map_err(|e| format!("{e:#}"))?;
            startup_trace("core-initialization-complete");
            let mut events = core.events.subscribe();
            let handle = app.clone();
            tauri::async_runtime::spawn(async move {
                loop {
                    match events.recv().await {
                        Ok(event) => {
                            let _ = handle.emit("launcher-event", event);
                        }
                        Err(tokio::sync::broadcast::error::RecvError::Lagged(_)) => continue,
                        Err(_) => break,
                    }
                }
            });
            let copy = self.clone();
            let handle = app.clone();
            core.warm_runtime(Arc::new(move |id, detail| copy.stage(&handle, id, detail)))
                .await
                .map_err(|e| format!("Local runtime checks failed: {e:#}"))?;
            self.stage(&app, "interface", "Opening your library");
            let data = core.bootstrap().await.map_err(|e| format!("{e:#}"))?;
            startup_trace("bootstrap-complete");
            if !safe && !core.store.settings_damaged() {
                restore_geometry(&app, &core);
            }
            if let Some(life) = self.lifecycle.recover().as_ref() {
                if let Err(e) = life.ready(safe) {
                    self.diagnostics.error("session-ready", &e.to_string());
                }
            }
            *self.core.write().unwrap_or_else(|p| p.into_inner()) = Some(core.clone());
            let update_app=app.clone();
            tauri::async_runtime::spawn(async move {let _=update_app.state::<updater::Updates>().check(&update_app,&core).await;});
            Ok::<_, String>(data)
        }
        .await;
        {
            let mut info = self.info.recover();
            match &result {
                Ok(data) => {
                    info["status"] = json!("complete");
                    if let Some(stages) = info["stages"].as_array_mut() {
                        for s in stages {
                            if s["state"] == "running" {
                                s["state"] = json!("complete");
                            }
                            if s["id"] == "settings" && data["settings_damaged"] == true {
                                s["state"] = json!("warning");
                                s["detail"]=json!("Session defaults loaded. Original damaged settings were preserved.");
                            }
                            if s["id"] == "collection"
                                && data["issues"]
                                    .as_array()
                                    .map(|v| !v.is_empty())
                                    .unwrap_or(false)
                            {
                                s["state"] = json!("warning");
                                s["detail"]=json!("Readable records loaded; damaged records are listed for recovery.");
                            }
                        }
                    }
                }
                Err(error) => {
                    let error = redact(error, &[]);
                    info["status"] = json!("failed");
                    info["error"] = json!(error);
                    if let Some(stages) = info["stages"].as_array_mut() {
                        for s in stages {
                            if s["state"] == "running" {
                                s["state"] = json!("failed");
                            }
                        }
                    }
                    self.diagnostics.error("startup", &error);
                }
            }
        }
        self.emit(&app);
        result
    }
}
fn anyhow_error(error: &str) -> Result<(), String> {
    Err(error.into())
}
fn normal_geometry(window:&tauri::Window)->Option<Value> {
    if window.is_maximized().ok()? || window.is_minimized().ok()? {return None;}
    let size=window.inner_size().ok()?;let pos=window.outer_position().ok()?;
    if size.width==0||size.height==0{return None;}
    Some(json!({"width":size.width,"height":size.height,"x":pos.x,"y":pos.y,"sizeKind":"inner"}))
}
fn restore_geometry(app: &tauri::AppHandle, core: &Launcher) {
    use window_geometry::{Frame,Rect,Saved,Screen};
    let Some(window)=app.get_webview_window("main") else{return;};
    let Ok(settings)=core.store.settings() else{return;};
    let Some(saved)=settings.window else{return;};
    let (Some(width),Some(height))=(saved["width"].as_u64(),saved["height"].as_u64()) else{return;};
    if width==0||height==0||width>8192||height>8192{return;}
    let Ok(monitors)=window.available_monitors() else{return;};
    let screens:Vec<_>=monitors.iter().map(|m|{let area=m.work_area();Screen{work:Rect{x:area.position.x,y:area.position.y,width:area.size.width,height:area.size.height},scale:m.scale_factor()}}).collect();
    let (Ok(inner),Ok(outer))=(window.inner_size(),window.outer_size()) else{return;};
    let frame=Frame{width:outer.width.saturating_sub(inner.width),height:outer.height.saturating_sub(inner.height)};
    let saved=Saved{rect:Rect{x:saved["x"].as_i64().and_then(|x|i32::try_from(x).ok()).unwrap_or(0),y:saved["y"].as_i64().and_then(|y|i32::try_from(y).ok()).unwrap_or(0),width:width as u32,height:height as u32},inner:saved["sizeKind"]=="inner",maximized:saved["maximized"].as_bool().unwrap_or(false)};
    let Some(plan)=window_geometry::fit(saved,&screens,frame) else{return;};
    let _=window.set_min_size(Some(tauri::PhysicalSize::new(plan.minimum.0,plan.minimum.1)));
    let _=window.set_size(tauri::PhysicalSize::new(plan.inner.width,plan.inner.height));
    let _=window.set_position(tauri::PhysicalPosition::new(plan.inner.x,plan.inner.y));
    *app.state::<Arc<Startup>>().normal_window.recover()=Some(json!({"width":plan.inner.width,"height":plan.inner.height,"x":plan.inner.x,"y":plan.inner.y,"sizeKind":"inner"}));
    if plan.maximized {let _=window.maximize();}
}
#[tauri::command]
async fn dispatch(
    app: tauri::AppHandle,
    state: tauri::State<'_, Arc<Startup>>,
    request: Request,
) -> Result<Value, String> {
    let startup = state.inner().clone();
    let p = &request.payload;
    match request.action.as_str() {
        "minimize_to_tray" => {
            if app.tray_by_id("main-tray").is_none() {
                return Err("The system tray is unavailable. Use the window's Minimize button; hosting will continue.".into());
            }
            app.get_webview_window("main")
                .ok_or("Launcher window is unavailable")?
                .hide()
                .map_err(|e| e.to_string())?;
            Ok(Value::Null)
        }
        "launcher_update_status" => Ok(app.state::<updater::Updates>().status(&app)),
        "launcher_update_check" => {
            let core = startup.core().ok_or("The launcher is still starting")?;
            app.state::<updater::Updates>().check(&app, &core).await
        }
        "launcher_update_download" => {
            let core = startup.core().ok_or("The launcher is still starting")?;
            let attempt = p["attemptId"]
                .as_str()
                .ok_or("An update-download attempt is required")?;
            app.state::<updater::Updates>()
                .download(&app, &core, attempt)
                .await
        }
        "launcher_update_cancel" => app.state::<updater::Updates>().cancel(
            p["attemptId"]
                .as_str()
                .ok_or("An update-download attempt is required")?,
        ),
        "launcher_update_install" => {
            let core = startup.core().ok_or("The launcher is still starting")?;
            let result = app
                .state::<updater::Updates>()
                .install(
                    &app,
                    &core,
                    p["stopHosting"].as_bool().unwrap_or(false),
                    || {
                        if let Some(life) = startup.lifecycle.recover().as_ref() {
                            let _ = life.clean();
                        }
                    },
                )
                .await;
            if result.is_err() {
                if let Some(life) = startup.lifecycle.recover().as_ref() {
                    let safe = startup.snapshot()["safe_mode"] == true;
                    if let Err(error) = life.ready(safe) {
                        startup
                            .diagnostics
                            .error("update-session", &error.to_string());
                    }
                }
            }
            result
        }
        "stop_hosting_and_close" => {
            let core = startup.core().ok_or("The launcher is still starting")?;
            if !core.running_ids().is_empty() {
                return Err("Close Minecraft before exiting the launcher".into());
            }
            core.tasks.cancel_all();
            core.downloads.cancel_all();
            core.local_host.disconnect_agents();
            let _maintenance = core.maintenance_guard().await;
            let task = core
                .tasks
                .begin("local_host_stop_all", &json!({}))
                .map_err(|e| e.to_string())?;
            let completion = launcher_core::tasks::CompletionGuard::new(task.clone());
            let payload = json!({});
            let result = launcher_core::tasks::scope(
                task,
                core.local_host_dispatch("local_host_stop_all", &payload),
            )
            .await;
            completion.finish(&result);
            result.map_err(|e| redact(&format!("{e:#}"), &[]))?;
            Ok(json!({"waiting":!core.can_close()}))
        }
        "pending_pack_open" => Ok(json!(app.state::<pack_open::PendingPacks>().take())),
        "startup_status" => Ok(startup.snapshot()),
        "startup" => {
            startup
                .start(app, p["safe_mode"].as_bool().unwrap_or(false))
                .await
        }
        "frontend_error" => {
            let detail = p["message"].as_str().unwrap_or("Unknown frontend error");
            startup.diagnostics.error("frontend", detail);
            Ok(Value::Null)
        }
        "launcher_logs" => Ok(json!(startup
            .diagnostics
            .tail(p["file"].as_str().unwrap_or("errors.log"))
            .map_err(|e| e.to_string())?)),
        "recovery_open" => {
            let kind = p["kind"].as_str().unwrap_or("data");
            let path = match kind {
                "data" => startup.root.clone(),
                "logs" => startup.root.join("logs"),
                "crash" => {
                    let path = startup.root.join("logs/last-crash.json");
                    if path.is_file() {
                        path
                    } else {
                        startup.root.join("logs")
                    }
                }
                _ => return Err("Recovery location is not permitted".into()),
            };
            open_path(&path)?;
            Ok(Value::Null)
        }
        "backup_database" => {
            let _gate = startup.gate.lock().await;
            if startup.core().is_some() {
                return Err(
                    "Close and restart the launcher before backing up its raw database files"
                        .into(),
                );
            }
            let dir = startup.root.join("backups").join(format!(
                "database-{}-{}",
                launcher_core::model::now(),
                uuid_string()
            ));
            std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
            for name in [
                "launcher.sqlite",
                "launcher.sqlite-wal",
                "launcher.sqlite-shm",
            ] {
                let path = startup.root.join(name);
                if path.is_file() {
                    std::fs::copy(path, dir.join(name)).map_err(|e| e.to_string())?;
                }
            }
            startup.diagnostics.log(
                "launcher.log",
                "INFO",
                "database-backup",
                "Original database files copied; no automatic reset performed",
            );
            Ok(json!({"path":dir}))
        }
        "restart_launcher" => {
            if startup.core().is_none() && startup.snapshot()["status"]=="running" {
                return Err("Wait for startup to finish before restarting the launcher".into());
            }
            if let Some(core) = startup.core() {
                if !core.can_close() {
                    return Err(
                        "Wait for active work and close Minecraft before restarting the launcher"
                            .into(),
                    );
                }
            }
            if let Some(life) = startup.lifecycle.recover().as_ref() {
                let _ = life.clean();
            }
            #[cfg(windows)]
            {
                // Restart must pass through the same controller-close and
                // browser-release path as the title-bar/tray close actions.
                if let Some(window) = app.get_webview_window("main") {
                    app.state::<interface_shutdown::Shutdown>().reopen();
                    window.close().map_err(|e|e.to_string())?;
                    Ok(json!({"restarting":true}))
                } else { Err("The launcher window is not ready to restart".into()) }
            }
            #[cfg(not(windows))]
            app.restart()
        }
        "cancel_and_close" => {
            if let Some(core) = startup.core() {
                if core.local_host.active() > 0 {
                    return Err(
                        "Use Stop Hosting & Exit to save your hosted worlds before exiting".into(),
                    );
                }
                if !core.running_ids().is_empty() {
                    return Err(
                        "Close Minecraft first, or keep the launcher open and minimize it".into(),
                    );
                }
                core.tasks.cancel_all();
                core.downloads.cancel_all();
                return Ok(json!({"waiting":!core.can_close()}));
            }
            Ok(json!({"waiting":false}))
        }
        _ => {
            let core = startup.core().ok_or_else(|| {
                "The launcher has not finished startup. Use Retry on the recovery screen."
                    .to_string()
            })?;
            if request.action == "launch" {
                app.state::<updater::Updates>().require_current(&app, &core).await?;
            }
            if request.action == "save_settings" && app.state::<updater::Updates>().required(&app)
                && p["update_channel"].as_str().is_some_and(|channel| channel != core.store.settings().map(|s|s.update_channel).unwrap_or_default()) {
                return Err("Install the required launcher update before changing update channels.".into());
            }
            // Do not embed the backend operation tree in Tauri's IPC callback.
            // Its future is constructed on the Windows UI thread before spawn.
            Box::pin(core.dispatch(request))
                .await
                .map_err(|e| redact(&format!("{e:#}"), &[]))
        }
    }
}
fn uuid_string() -> String {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_nanos()
        .to_string()
}
fn open_path(path: &std::path::Path) -> Result<(), String> {
    launcher_core::open_recovery_path(path).map_err(|e| e.to_string())
}
fn show_main_window(app: &tauri::AppHandle) {
    if let Some(window) = app.get_webview_window("main") {
        let _ = window.show();
        let _ = window.unminimize();
        let _ = window.set_focus();
    }
}
fn install_tray(app: &mut tauri::App) -> tauri::Result<()> {
    use tauri::{
        menu::{Menu, MenuItem},
        tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent},
    };
    let show = MenuItem::with_id(app, "show-launcher", "Open SPUDZWARE", true, None::<&str>)?;
    let exit = MenuItem::with_id(app, "exit-launcher", "Exit…", true, None::<&str>)?;
    let menu = Menu::with_items(app, &[&show, &exit])?;
    let mut tray = TrayIconBuilder::with_id("main-tray")
        .tooltip("SPUDZWARE launcher")
        .menu(&menu)
        .show_menu_on_left_click(false)
        .on_menu_event(|app, event| match event.id.as_ref() {
            "show-launcher" => show_main_window(app),
            "exit-launcher" => {
                show_main_window(app);
                // Reuse the save/stop close guard instead of terminating hosting.
                if let Some(window) = app.get_webview_window("main") {
                    let _ = window.close();
                }
            }
            _ => {}
        })
        .on_tray_icon_event(|tray, event| {
            if matches!(
                event,
                TrayIconEvent::Click {
                    button: MouseButton::Left,
                    button_state: MouseButtonState::Up,
                    ..
                }
            ) {
                show_main_window(tray.app_handle());
            }
        });
    if let Some(icon) = app.default_window_icon() {
        tray = tray.icon(icon.clone());
    }
    tray.build(app)?;
    Ok(())
}
fn main() {
    startup_trace("main-entered");
    launcher_core::diagnostics::install_panic_hook(
        std::env::temp_dir().join("spudzware-startup-diagnostics"),
    );
    let context = tauri::generate_context!();
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        tauri::Builder::default()
        .manage(updater::Updates::default())
        .manage(pack_open::PendingPacks::from_args(std::env::args_os()))
        .plugin(tauri_plugin_single_instance::init(|app,args,_|{
            app.state::<pack_open::PendingPacks>().enqueue(args.into_iter().map(std::ffi::OsString::from));
            let _=app.emit("spudzware-pack-open",());
            #[cfg(windows)]
            if let Some(state)=app.try_state::<interface_shutdown::Shutdown>() {
                if state.closing() {state.reopen();return;}
            }
            show_main_window(app)
        }))
        // Plugin setup runs before configured windows are created. Keep the
        // existing single-instance gate first, including for renamed launchers.
        .plugin(tauri::plugin::Builder::<tauri::Wry>::new("interface-recovery")
            .setup(|app,_| {
                #[cfg(windows)]
                if let Some(profile) = startup_profile::default_profile(&app.config().identifier) {
                    match startup_profile::recover(&profile) {
                        Ok(recovery) if !recovery.stopped.is_empty() => startup_trace(&format!("interface-profile-recovered:{}", recovery.stopped.len())),
                        Err(error) => Diagnostics::new(std::env::temp_dir().join("spudzware-startup-diagnostics"))
                            .error("interface-profile-recovery", &error.to_string()),
                        _ => {}
                    }
                }
                Ok(())
            }).build())
        .plugin(tauri_plugin_dialog::init()).plugin(tauri_plugin_updater::Builder::new().build())
        .setup(|app|{
            #[cfg(windows)]
            app.manage(interface_shutdown::Shutdown::default());
            startup_trace("tauri-setup-entered");let location=app.path().app_local_data_dir();let error=location.as_ref().err().map(|e|format!("The application data location could not be resolved: {e}"));let root=location.unwrap_or_else(|_|std::env::temp_dir().join("spudzware-startup-diagnostics"));let startup=Arc::new(Startup::new(root,error));startup_trace("session-state-initialized");if let Err(e)=install_tray(app){startup.diagnostics.error("system-tray",&e.to_string());}let presence=discord_presence::Presence::start(startup.clone());app.manage(presence);app.manage(startup);startup_trace("tauri-setup-complete");Ok(())})
        .on_window_event(|window,event|{
            if matches!(event,tauri::WindowEvent::Moved(_)|tauri::WindowEvent::Resized(_)|tauri::WindowEvent::ScaleFactorChanged{..}) {
                if let Some(state)=window.try_state::<Arc<Startup>>() {if let Some(value)=normal_geometry(window){*state.normal_window.recover()=Some(value);}}
            }
            if let tauri::WindowEvent::CloseRequested{api,..}=event{
            let state=window.state::<Arc<Startup>>();
            if let Some(core)=state.core(){if !core.can_close(){api.prevent_close();let _=window.emit("close-blocked",json!({"games":core.running_ids(),"tasks":core.tasks.list()}));return;}
                if !core.store.settings_damaged(){if let Ok(mut settings)=core.store.settings(){
                    let normal=normal_geometry(window).or_else(||state.normal_window.recover().clone());
                    if let Some(mut value)=normal {value["maximized"]=json!(window.is_maximized().unwrap_or(false));settings.window=Some(value);if let Err(e)=core.store.put_settings(&settings){state.diagnostics.error("window-settings",&e.to_string());}}
                }}
            }else if state.snapshot()["status"]=="running"{api.prevent_close();state.diagnostics.log("launcher.log","INFO","close","Startup is still writing local metadata; close again after it finishes");return;}
            if let Some(life)=state.lifecycle.recover().as_ref(){if let Err(e)=life.clean(){state.diagnostics.error("clean-shutdown",&e.to_string());}};
            #[cfg(windows)]
            if let Some(webview)=window.get_webview_window(window.label()) {
                window.state::<interface_shutdown::Shutdown>().capture(window.app_handle());
                // Close the controller while the UI loop is still alive. Relying
                // on destructors at process exit can leave WebView2 holding its
                // profile and delay the next launch before any HTML can render.
                let closing=webview.clone();
                let diagnostics=state.diagnostics.clone();
                if webview.with_webview(move |platform| {
                    if let Err(error)=unsafe {platform.controller().Close()} {
                        diagnostics.error("interface-close",&error.to_string());
                    }
                    if let Err(error)=closing.destroy() {
                        diagnostics.error("interface-window-close",&error.to_string());
                    }
                }).is_ok() {
                    api.prevent_close();
                }
            }
        }})
        .invoke_handler(tauri::generate_handler![dispatch]).build(context).map(|app| {
            #[cfg(windows)]
            {
                // Return from the Windows event loop so runtime/controller
                // references are dropped before the host process terminates.
                let code=app.run_return(|handle,event|{
                    match event {
                        tauri::RunEvent::ExitRequested{api,code,..} => handle.state::<interface_shutdown::Shutdown>().exit_requested(handle,&api,code),
                        tauri::RunEvent::Exit => handle.state::<discord_presence::Presence>().stop(),
                        _ => {}
                    }
                });
                if code!=0 {std::process::exit(code);}
            }
            #[cfg(not(windows))]
            app.run(|_,_|{});
        })
    }));
    match result {
        Ok(Ok(())) => {}
        Ok(Err(error)) => fatal_window_error(&error.to_string()),
        Err(panic) => {
            let detail = panic
                .downcast_ref::<String>()
                .map(String::as_str)
                .or_else(|| panic.downcast_ref::<&str>().copied())
                .unwrap_or("The desktop runtime stopped unexpectedly.");
            fatal_window_error(detail);
        }
    }
}
fn fatal_window_error(error: &str) {
    let detail = redact(error, &[]);
    let root = std::env::temp_dir().join("spudzware-startup-diagnostics");
    Diagnostics::new(root.clone()).error("desktop-window", &detail);
    let message = format!(
        "SPUDZWARE could not open its desktop window.\n\n{detail}\n\nDiagnostic files: {}",
        root.display()
    );
    eprintln!("{message}");
    #[cfg(windows)]
    {
        #[link(name = "user32")]
        extern "system" {
            fn MessageBoxW(
                window: *mut std::ffi::c_void,
                text: *const u16,
                caption: *const u16,
                kind: u32,
            ) -> i32;
        }
        let body: Vec<u16> = message
            .replace('\0', "")
            .encode_utf16()
            .chain(Some(0))
            .collect();
        let title: Vec<u16> = "SPUDZWARE launcher".encode_utf16().chain(Some(0)).collect();
        unsafe {
            MessageBoxW(std::ptr::null_mut(), body.as_ptr(), title.as_ptr(), 0x10);
        }
    }
}
