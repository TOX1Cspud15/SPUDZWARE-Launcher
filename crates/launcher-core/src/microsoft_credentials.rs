//! Bounded caller waits for OS credentials; late cancelled writes restore prior credentials.
use anyhow::{ensure, Result};
use std::{sync::Arc, time::Duration};
use zeroize::Zeroizing;

#[cfg(any(windows, test))]
mod windows_store;

trait Store: Send + Sync {
    fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>>;
    fn set(&self, id: &str, value: &str) -> Result<()>;
    fn delete(&self, id: &str) -> Result<()>;
}
struct Keyring;
fn entry(id: &str) -> Result<keyring::Entry> {
    ensure!(!cfg!(target_os = "android"), "Android and Quest require the native Keystore credential adapter. Desktop credential storage cannot be used as a mobile fallback.");
    ensure!(
        id.len() <= 192
            && !id.is_empty()
            && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-'),
        "Invalid account ID"
    );
    keyring::Entry::new("net.spudzware.launcher", id).map_err(|e| storage_error("initialize", e))
}
fn platform_code(error: &(dyn std::error::Error + Send + Sync + 'static)) -> Option<i64> {
    #[cfg(windows)]
    if let Some(native) = error.downcast_ref::<keyring::windows::Error>() {
        return Some(native.0 as i64);
    }
    error
        .downcast_ref::<std::io::Error>()
        .and_then(|e| e.raw_os_error())
        .map(i64::from)
}
fn storage_error(operation: &str, error: keyring::Error) -> anyhow::Error {
    let (kind, code) = match &error {
        keyring::Error::NoEntry => ("NoEntry", None),
        keyring::Error::TooLong(_, _) => ("TooLong", None),
        keyring::Error::BadEncoding(_) => ("BadEncoding", None),
        keyring::Error::PlatformFailure(inner) | keyring::Error::NoStorageAccess(inner) => {
            ("PlatformFailure", platform_code(inner.as_ref()))
        }
        _ => ("CredentialBackendError", None),
    };
    let backend = if cfg!(windows) {
        "Windows Credential Manager"
    } else {
        "OS keyring"
    };
    let stage = match operation {
        "read" => "SECURE SESSION LOAD",
        "delete" => "SECURE SESSION DELETE",
        _ => "SECURE SESSION SAVE",
    };
    anyhow::anyhow!(
        "{stage}: {backend} {operation} failed ({kind}{}). No plaintext fallback was used.",
        code.map(|v| format!("; OS error {v}")).unwrap_or_default()
    )
}
impl Store for Keyring {
    fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>> {
        match entry(id)?.get_password() {
            Ok(v) => Ok(Some(Zeroizing::new(v))),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(e) => Err(storage_error("read", e)),
        }
    }
    fn set(&self, id: &str, value: &str) -> Result<()> {
        entry(id)?
            .set_password(value)
            .map_err(|e| storage_error("write", e))
    }
    fn delete(&self, id: &str) -> Result<()> {
        match entry(id)?.delete_credential() {
            Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
            Err(e) => Err(storage_error("delete", e)),
        }
    }
}
#[cfg(windows)]
impl windows_store::Backend for Keyring {
    fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>> {
        Store::get(self, id)
    }
    fn set(&self, id: &str, value: &str) -> Result<()> {
        Store::set(self, id, value)
    }
    fn delete(&self, id: &str) -> Result<()> {
        Store::delete(self, id)
    }
}
pub(crate) fn invalid_session(error: &anyhow::Error) -> bool {
    let safe = error.to_string();
    safe.starts_with("SECURE SESSION LOAD: Stored SPUDZWARE")
        || safe.contains("(BadEncoding)")
        || safe.starts_with("The stored sign-in is unavailable.")
}
fn platform_store() -> Arc<dyn Store> {
    #[cfg(windows)]
    {
        Arc::new(windows_store::WindowsSessionStore(Keyring))
    }
    #[cfg(not(windows))]
    {
        Arc::new(Keyring)
    }
}
pub(crate) struct Credentials {
    store: Arc<dyn Store>,
    io: Arc<tokio::sync::Mutex<()>>,
    sessions: tokio::sync::Mutex<()>,
    timeout: Duration,
}
impl Default for Credentials {
    fn default() -> Self {
        Self {
            store: platform_store(),
            io: Arc::new(tokio::sync::Mutex::new(())),
            sessions: tokio::sync::Mutex::new(()),
            timeout: Duration::from_secs(10),
        }
    }
}
impl Credentials {
    /// An explicit diagnostic uses its own random credential, never an account.
    /// The worker holds the IO gate through cleanup even if the caller times out.
    pub async fn probe(&self) -> Result<()> {
        let deadline = tokio::time::Instant::now() + self.timeout;
        let gate = tokio::time::timeout_at(deadline, self.io.clone().lock_owned())
            .await
            .map_err(|_| anyhow::anyhow!("The credential store is busy. Try again shortly."))?;
        let store = self.store.clone();
        let work = tokio::task::spawn_blocking(move || {
            let _gate = gate;
            let id = format!("microsoft-diagnostics-{}", uuid::Uuid::new_v4());
            let value = Zeroizing::new(format!("secure-storage-probe-{}", "x".repeat(8192)));
            let check = (|| {
                store.set(&id, &value)?;
                let found = store.get(&id)?;
                anyhow::ensure!(
                    found.as_deref().map(|s| s.as_str()) == Some(value.as_str()),
                    "The credential store could not verify its secure diagnostic entry"
                );
                Ok(())
            })();
            let cleanup = store.delete(&id);
            check.and(cleanup)
        });
        tokio::time::timeout_at(deadline, work)
            .await
            .map_err(|_| anyhow::anyhow!("The secure credential store did not respond in time."))?
            .map_err(|_| anyhow::anyhow!("The secure credential diagnostic did not complete"))?
    }
    pub async fn session(&self) -> Result<tokio::sync::MutexGuard<'_, ()>> {
        tokio::time::timeout(self.timeout, self.sessions.lock())
            .await
            .map_err(|_| {
                anyhow::anyhow!(
                    "Another Microsoft credential operation is still active. Try again shortly."
                )
            })
    }
    pub async fn read(&self, id: &str) -> Result<Zeroizing<String>> {
        let deadline = tokio::time::Instant::now() + self.timeout;
        let gate = tokio::time::timeout_at(deadline, self.io.clone().lock_owned())
            .await
            .map_err(|_| anyhow::anyhow!("The credential store is busy. Try again shortly."))?;
        let store = self.store.clone();
        let id = id.to_owned();
        let work = tokio::task::spawn_blocking(move || {
            let _gate = gate;
            store
                .get(&id)?
                .ok_or_else(|| anyhow::anyhow!("The stored sign-in is unavailable. Sign in again."))
        });
        tokio::time::timeout_at(deadline, work)
            .await
            .map_err(|_| {
                anyhow::anyhow!("The credential store did not respond in time. Try again shortly.")
            })?
            .map_err(|_| anyhow::anyhow!("The credential operation did not complete"))?
    }
    pub async fn save(
        &self,
        id: &str,
        value: Zeroizing<String>,
        check: impl Fn() -> Result<()>,
    ) -> Result<()> {
        let deadline = tokio::time::Instant::now() + self.timeout;
        let gate = tokio::time::timeout_at(deadline, self.io.clone().lock_owned())
            .await
            .map_err(|_| anyhow::anyhow!("The credential store is busy. Try again shortly."))?;
        check()?;
        let store = self.store.clone();
        let id = id.to_owned();
        let (ready, received) = tokio::sync::oneshot::channel();
        let (acknowledge, ack) = std::sync::mpsc::channel();
        let wait = self.timeout;
        tokio::task::spawn_blocking(move || {
            let _gate = gate;
            let previous = match store.get(&id) {
                Ok(v) => v,
                Err(e) if invalid_session(&e) => {
                    if let Err(error) = store.delete(&id) {
                        let _ = ready.send(Err(error));
                        return;
                    }
                    None
                }
                Err(e) => {
                    let _ = ready.send(Err(e));
                    return;
                }
            };
            let result = store.set(&id, &value);
            let saved = result.is_ok();
            let delivered = ready.send(result).is_ok();
            let accepted = saved && delivered && ack.recv_timeout(wait).unwrap_or(false);
            if !accepted {
                // The blocking worker retains the IO gate until rollback ends.
                // A later login cannot overwrite or observe this unaccepted write.
                let _ = match previous {
                    Some(v) => store.set(&id, &v),
                    None => store.delete(&id),
                };
            }
        });
        tokio::time::timeout_at(deadline, received)
            .await
            .map_err(|_| {
                anyhow::anyhow!(
                    "The credential store did not save in time. Sign in again after it recovers."
                )
            })?
            .map_err(|_| anyhow::anyhow!("The credential operation did not complete"))??;
        check()?;
        acknowledge
            .send(true)
            .map_err(|_| anyhow::anyhow!("The credential save was not acknowledged"))?;
        Ok(())
    }
    pub async fn delete(&self, id: &str) -> Result<()> {
        let deadline = tokio::time::Instant::now() + self.timeout;
        let gate = tokio::time::timeout_at(deadline, self.io.clone().lock_owned())
            .await
            .map_err(|_| anyhow::anyhow!("The credential store is busy. Try again shortly."))?;
        let store = self.store.clone();
        let id = id.to_owned();
        let work = tokio::task::spawn_blocking(move || {
            let _gate = gate;
            store.delete(&id)
        });
        tokio::time::timeout_at(deadline, work)
            .await
            .map_err(|_| {
                anyhow::anyhow!(
                    "The credential store did not respond in time. Try sign-out again shortly."
                )
            })?
            .map_err(|_| anyhow::anyhow!("The credential operation did not complete"))?
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::{
        atomic::{AtomicBool, Ordering},
        Mutex,
    };
    struct Memory {
        value: Mutex<Option<String>>,
        slow: AtomicBool,
    }
    impl Store for Memory {
        fn get(&self, _: &str) -> Result<Option<Zeroizing<String>>> {
            Ok(self.value.lock().unwrap().clone().map(Zeroizing::new))
        }
        fn set(&self, _: &str, value: &str) -> Result<()> {
            if self.slow.swap(false, Ordering::SeqCst) {
                std::thread::sleep(Duration::from_millis(60));
            }
            *self.value.lock().unwrap() = Some(value.into());
            Ok(())
        }
        fn delete(&self, _: &str) -> Result<()> {
            *self.value.lock().unwrap() = None;
            Ok(())
        }
    }
    fn fixture(value: Option<&str>, slow: bool) -> (Credentials, Arc<Memory>) {
        let store = Arc::new(Memory {
            value: Mutex::new(value.map(String::from)),
            slow: AtomicBool::new(slow),
        });
        let c = Credentials {
            store: store.clone(),
            io: Arc::new(tokio::sync::Mutex::new(())),
            sessions: tokio::sync::Mutex::new(()),
            timeout: Duration::from_millis(20),
        };
        (c, store)
    }
    struct ProbeStore(std::sync::Mutex<std::collections::HashMap<String, String>>);
    impl Store for ProbeStore {
        fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>> {
            Ok(self.0.lock().unwrap().get(id).cloned().map(Zeroizing::new))
        }
        fn set(&self, id: &str, value: &str) -> Result<()> {
            self.0.lock().unwrap().insert(id.into(), value.into());
            Ok(())
        }
        fn delete(&self, id: &str) -> Result<()> {
            self.0.lock().unwrap().remove(id);
            Ok(())
        }
    }
    #[test]
    fn backend_errors_include_only_operation_kind_and_numeric_os_code() {
        let error = storage_error(
            "write",
            keyring::Error::PlatformFailure(Box::new(std::io::Error::from_raw_os_error(5))),
        );
        assert!(error.to_string().contains("OS error 5"));
        let error = storage_error(
            "read",
            keyring::Error::BadEncoding(b"PRIVATE-REFRESH-FIXTURE".to_vec()),
        );
        assert!(!error.to_string().contains("PRIVATE"));
        assert!(invalid_session(&error));
        let error = storage_error(
            "write",
            keyring::Error::TooLong("PRIVATE-PAYLOAD-FIXTURE".into(), 2560),
        );
        assert!(error.to_string().contains("TooLong"));
        assert!(!error.to_string().contains("PRIVATE"));
    }
    #[tokio::test]
    async fn diagnostic_probe_cleans_up_without_touching_an_existing_account() {
        let store = Arc::new(ProbeStore(std::sync::Mutex::new(
            std::collections::HashMap::from([(
                "existing-account".into(),
                "existing-private-fixture".into(),
            )]),
        )));
        let c = Credentials {
            store: store.clone(),
            io: Arc::new(tokio::sync::Mutex::new(())),
            sessions: tokio::sync::Mutex::new(()),
            timeout: Duration::from_secs(2),
        };
        c.probe().await.unwrap();
        let values = store.0.lock().unwrap();
        assert_eq!(values.len(), 1);
        assert_eq!(
            values.get("existing-account").map(String::as_str),
            Some("existing-private-fixture")
        );
    }
    #[tokio::test]
    async fn timed_out_write_restores_old_session_before_a_later_login() {
        let (c, store) = fixture(Some("old-fixture"), true);
        assert!(c
            .save("fixture", Zeroizing::new("late-fixture".into()), || Ok(()))
            .await
            .is_err());
        tokio::time::sleep(Duration::from_millis(100)).await;
        assert_eq!(store.value.lock().unwrap().as_deref(), Some("old-fixture"));
        c.save("fixture", Zeroizing::new("new-fixture".into()), || Ok(()))
            .await
            .unwrap();
        assert_eq!(store.value.lock().unwrap().as_deref(), Some("new-fixture"));
    }
    #[tokio::test]
    async fn cancelled_acknowledgement_removes_only_the_new_credential() {
        let (c, store) = fixture(None, false);
        let calls = std::cell::Cell::new(0);
        assert!(c
            .save(
                "fixture",
                Zeroizing::new("unaccepted-fixture".into()),
                || {
                    calls.set(calls.get() + 1);
                    ensure!(calls.get() == 1, "cancelled");
                    Ok(())
                }
            )
            .await
            .is_err());
        tokio::time::sleep(Duration::from_millis(40)).await;
        assert!(store.value.lock().unwrap().is_none());
    }
}
