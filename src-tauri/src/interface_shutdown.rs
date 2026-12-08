//! Keep the event loop and the single-instance gate until our browser releases
//! its profile. Waiting on the UI thread would itself prevent graceful shutdown.
use std::sync::{atomic::{AtomicBool, AtomicU8, Ordering}, Mutex};
use tauri::Manager;
use crate::{startup_profile::{self, ClosingBrowsers}, startup_trace};
fn failure(stage: &str, error: &std::io::Error) {
    launcher_core::diagnostics::Diagnostics::new(std::env::temp_dir().join("spudzware-startup-diagnostics"))
        .error(stage,&error.to_string());
}

#[derive(Default)]
pub struct Shutdown {
    phase: AtomicU8,
    reopen: AtomicBool,
    captured: Mutex<Option<ClosingBrowsers>>,
}
impl Shutdown {
    pub fn closing(&self) -> bool {
        self.phase.load(Ordering::SeqCst) != 0
            || self.captured.lock().unwrap_or_else(|p|p.into_inner()).is_some()
    }
    pub fn reopen(&self) { self.reopen.store(true,Ordering::SeqCst); }
    pub fn capture(&self, app: &tauri::AppHandle) {
        let mut captured = self.captured.lock().unwrap_or_else(|p|p.into_inner());
        if captured.is_some() { return; }
        *captured = startup_profile::default_profile(&app.config().identifier)
            .and_then(|profile| match ClosingBrowsers::capture(&profile) {
                Ok(browsers) => Some(browsers),
                Err(error) => { failure("interface-close-capture",&error); None }
            });
    }
    pub fn exit_requested(&self, app: &tauri::AppHandle, api: &tauri::ExitRequestApi, code: Option<i32>) {
        if self.phase.load(Ordering::SeqCst) == 2 { return; }
        api.prevent_exit();
        if self.phase.compare_exchange(0,1,Ordering::SeqCst,Ordering::SeqCst).is_err() { return; }
        self.capture(app);
        let browsers = self.captured.lock().unwrap_or_else(|p|p.into_inner()).take().unwrap_or_default();
        let handle = app.clone();
        std::thread::spawn(move || {
            match browsers.finish() {
                Ok(result) => startup_trace(&format!("interface-close-complete:forced={}",result.stopped.len())),
                Err(error) => failure("interface-close",&error),
            }
            let state = handle.state::<Shutdown>();
            state.phase.store(2,Ordering::SeqCst);
            if state.reopen.load(Ordering::SeqCst) { handle.restart(); }
            else { handle.exit(code.unwrap_or(0)); }
        });
    }
}
