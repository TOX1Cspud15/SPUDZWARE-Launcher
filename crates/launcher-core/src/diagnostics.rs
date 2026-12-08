//! Bounded, local diagnostics. Never record requests, credentials, or environment variables.
use crate::{
    model::now,
    security::{atomic_write, redact},
};
use anyhow::{Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    fs,
    io::{Read, Seek, SeekFrom, Write},
    path::{Path, PathBuf},
    sync::{Arc, Mutex, MutexGuard, OnceLock},
};

pub trait MutexExt<T> {
    fn recover(&self) -> MutexGuard<'_, T>;
}
impl<T> MutexExt<T> for Mutex<T> {
    fn recover(&self) -> MutexGuard<'_, T> {
        self.lock().unwrap_or_else(|poison| poison.into_inner())
    }
}
static LOG_LOCK: Mutex<()> = Mutex::new(());
static PANIC_ROOT: OnceLock<Mutex<PathBuf>> = OnceLock::new();
const LIMIT: u64 = 2 * 1024 * 1024;

#[derive(Clone)]
pub struct Diagnostics {
    pub root: PathBuf,
}
impl Diagnostics {
    pub fn new(root: PathBuf) -> Arc<Self> {
        Arc::new(Self { root })
    }
    pub fn log(&self, file: &str, level: &str, operation: &str, message: &str) {
        let _lock = LOG_LOCK.recover();
        let path = self.root.join("logs").join(file);
        if fs::create_dir_all(self.root.join("logs/crashes")).is_err() {
            return;
        }
        if fs::metadata(&path)
            .map(|m| m.len() >= LIMIT)
            .unwrap_or(false)
        {
            let _ = fs::remove_file(path.with_extension("log.3"));
            for n in (1..3).rev() {
                let _ = fs::rename(
                    path.with_extension(format!("log.{n}")),
                    path.with_extension(format!("log.{}", n + 1)),
                );
            }
            let _ = fs::rename(&path, path.with_extension("log.1"));
        }
        let safe = redact(message, &[]);
        let text: String = safe.chars().take(16_384).collect();
        if let Ok(mut f) = fs::OpenOptions::new().create(true).append(true).open(&path) {
            let _ = writeln!(
                f,
                "{}",
                json!({"time":now(),"level":level,"version":env!("CARGO_PKG_VERSION"),"operation":operation,"message":text})
            );
        }
    }
    pub fn error(&self, operation: &str, message: &str) {
        self.log("errors.log", "ERROR", operation, message);
        self.log("launcher.log", "ERROR", operation, message);
    }
    pub fn crash(&self, operation: &str, message: &str) -> Result<PathBuf> {
        self.error(operation, message);
        let path = self.root.join("logs/crashes").join(format!(
            "crash-{}-{}.json",
            now(),
            uuid::Uuid::new_v4()
        ));
        let report = json!({"time":now(),"version":env!("CARGO_PKG_VERSION"),"os":std::env::consts::OS,"arch":std::env::consts::ARCH,"operation":operation,"message":redact(message,&[]),"backtrace":std::backtrace::Backtrace::force_capture().to_string()});
        atomic_write(&path, &serde_json::to_vec_pretty(&report)?)?;
        atomic_write(
            &self.root.join("logs/last-crash.json"),
            &serde_json::to_vec_pretty(&report)?,
        )?;
        let mut files: Vec<_> = fs::read_dir(self.root.join("logs/crashes"))?
            .filter_map(|e| e.ok())
            .filter(|e| e.file_name().to_string_lossy().starts_with("crash-"))
            .collect();
        files.sort_by_key(|e| e.metadata().and_then(|m| m.modified()).ok());
        let old = files.len().saturating_sub(12);
        for entry in files.into_iter().take(old) {
            let _ = fs::remove_file(entry.path());
        }
        Ok(path)
    }
    pub fn tail(&self, file: &str) -> Result<String> {
        anyhow::ensure!(
            [
                "launcher.log",
                "errors.log",
                "downloads.log",
                "last-crash.json"
            ]
            .contains(&file),
            "Log file is not permitted"
        );
        tail(&self.root.join("logs").join(file), 256 * 1024)
    }
}
pub fn tail(path: &Path, limit: u64) -> Result<String> {
    let mut f = match fs::File::open(path) {
        Ok(f) => f,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(String::new()),
        Err(e) => return Err(e.into()),
    };
    let length = f.metadata()?.len();
    f.seek(SeekFrom::Start(length.saturating_sub(limit)))?;
    let mut bytes = Vec::new();
    f.take(limit).read_to_end(&mut bytes)?;
    Ok(redact(&String::from_utf8_lossy(&bytes), &[]))
}
pub fn install_panic_hook(root: PathBuf) {
    let first = PANIC_ROOT.get().is_none();
    let holder = PANIC_ROOT.get_or_init(|| Mutex::new(root.clone()));
    *holder.recover() = root;
    if first {
        std::panic::set_hook(Box::new(|info| {
            if let Some(holder) = PANIC_ROOT.get() {
                let root = holder.recover().clone();
                let operation = crate::tasks::current()
                    .map(|t| t.id.clone())
                    .unwrap_or_else(|| "background/startup".into());
                let _ = Diagnostics::new(root).crash(&operation, &info.to_string());
            }
        }));
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct Session {
    pub startup_in_progress: bool,
    pub clean_shutdown: bool,
    pub started_at: u64,
    pub version: String,
    pub safe_mode: bool,
}
pub struct Lifecycle {
    diagnostics: Arc<Diagnostics>,
    session: Mutex<Session>,
    pub recovery: bool,
}
impl Lifecycle {
    pub fn begin(diagnostics: Arc<Diagnostics>) -> Result<Self> {
        let path = diagnostics.root.join("settings/session.json");
        let recovery = match fs::read(&path) {
            Ok(bytes) => serde_json::from_slice::<Session>(&bytes)
                .map(|s| !s.clean_shutdown || s.startup_in_progress)
                .unwrap_or(true),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => false,
            Err(e) => return Err(e).context("The previous launcher session cannot be read"),
        };
        let session = Session {
            startup_in_progress: true,
            clean_shutdown: false,
            started_at: now(),
            version: env!("CARGO_PKG_VERSION").into(),
            safe_mode: false,
        };
        atomic_write(&path, &serde_json::to_vec_pretty(&session)?)?;
        diagnostics.log(
            "launcher.log",
            "INFO",
            "startup",
            if recovery {
                "Previous session did not finish cleanly; recovery choices are available"
            } else {
                "startup_in_progress"
            },
        );
        Ok(Self {
            diagnostics,
            session: Mutex::new(session),
            recovery,
        })
    }
    pub fn ready(&self, safe_mode: bool) -> Result<()> {
        let mut s = self.session.recover();
        s.startup_in_progress = false;
        s.clean_shutdown = false;
        s.safe_mode = safe_mode;
        self.write(&s)
    }
    pub fn clean(&self) -> Result<()> {
        let mut s = self.session.recover();
        s.clean_shutdown = true;
        s.startup_in_progress = false;
        self.write(&s)
    }
    fn write(&self, session: &Session) -> Result<()> {
        atomic_write(
            &self.diagnostics.root.join("settings/session.json"),
            &serde_json::to_vec_pretty(session)?,
        )
    }
    pub fn status(&self) -> Value {
        json!({"recovery":self.recovery,"session":self.session.recover().clone()})
    }
}
