//! Two bounded Credential Manager banks; the stable account entry commits a generation.
//! Every secret stays in the OS vault. No file/database token fallback or global enumeration.
use super::Store;
use anyhow::{ensure, Result};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use zeroize::Zeroizing;
const PREFIX: &str = "SPUDZWARE_SESSION_V2:";
const SLOTS: usize = 64;
const CHUNK_UTF16_UNITS: usize = 1000; // 2000 bytes, below Windows' 2560-byte blob ceiling.
const MAX_BYTES: usize = 64 * 1024;
pub(super) trait Backend: Send + Sync {
    fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>>;
    fn set(&self, id: &str, value: &str) -> Result<()>;
    fn delete(&self, id: &str) -> Result<()>;
}
pub(super) struct WindowsSessionStore<B>(pub B);
#[derive(Serialize, Deserialize)]
struct Manifest {
    bank: usize,
    chunks: usize,
    bytes: usize,
    sha256: String,
}
fn manifest(value: &str) -> Result<Option<Manifest>> {
    let Some(value) = value.strip_prefix(PREFIX) else {
        return Ok(None);
    };
    let m: Manifest = serde_json::from_str(value).map_err(|_| {
        anyhow::anyhow!(
            "SECURE SESSION LOAD: Stored SPUDZWARE credential metadata is corrupt. Sign in again."
        )
    })?;
    ensure!(
        m.bank < 2
            && (1..=SLOTS).contains(&m.chunks)
            && m.bytes <= MAX_BYTES
            && m.sha256.len() == 64
            && m.sha256.bytes().all(|c| c.is_ascii_hexdigit()),
        "SECURE SESSION LOAD: Stored SPUDZWARE credential metadata is corrupt. Sign in again."
    );
    Ok(Some(m))
}
fn slot(id: &str, bank: usize, index: usize) -> String {
    format!(
        "ms-v2-{}-{bank}-{index}",
        &hex::encode(Sha256::digest(id.as_bytes()))[..24]
    )
}
fn chunks(value: &str) -> Result<Vec<Zeroizing<String>>> {
    ensure!(!value.is_empty() && value.len() <= MAX_BYTES, "SECURE SESSION SAVE: Session exceeds the bounded secure-storage budget. No plaintext fallback was used.");
    let mut out = Vec::new();
    let mut chunk = Zeroizing::new(String::new());
    let mut units = 0;
    for ch in value.chars() {
        if units + ch.len_utf16() > CHUNK_UTF16_UNITS {
            out.push(chunk);
            chunk = Zeroizing::new(String::new());
            units = 0;
        }
        chunk.push(ch);
        units += ch.len_utf16();
    }
    if !chunk.is_empty() {
        out.push(chunk);
    }
    ensure!(
        out.len() <= SLOTS,
        "SECURE SESSION SAVE: Session exceeds the bounded secure-storage budget."
    );
    Ok(out)
}
impl<B: Backend> WindowsSessionStore<B> {
    fn clear_bank(&self, id: &str, bank: usize, count: usize) -> Result<()> {
        let mut failure = None;
        for n in 0..count {
            if let Err(e) = self.0.delete(&slot(id, bank, n)) {
                if failure.is_none() {
                    failure = Some(e);
                }
            }
        }
        if let Some(e) = failure {
            return Err(e);
        }
        Ok(())
    }
}
impl<B: Backend> Store for WindowsSessionStore<B> {
    fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>> {
        let Some(root) = self.0.get(id)? else {
            return Ok(None);
        };
        let Some(m) = manifest(&root)? else {
            return Ok(Some(root));
        }; // Read legacy passwords without discarding them.
        let mut value = Zeroizing::new(String::new());
        for n in 0..m.chunks {
            let part = self.0.get(&slot(id, m.bank, n))?.ok_or_else(|| {
                anyhow::anyhow!(
                    "SECURE SESSION LOAD: Stored SPUDZWARE session is incomplete. Sign in again."
                )
            })?;
            ensure!(
                part.encode_utf16().count() <= CHUNK_UTF16_UNITS
                    && value.len() + part.len() <= MAX_BYTES,
                "SECURE SESSION LOAD: Stored SPUDZWARE session is corrupt. Sign in again."
            );
            value.push_str(&part);
        }
        ensure!(
            value.len() == m.bytes && hex::encode(Sha256::digest(value.as_bytes())) == m.sha256,
            "SECURE SESSION LOAD: Stored SPUDZWARE session integrity check failed. Sign in again."
        );
        Ok(Some(value))
    }
    fn set(&self, id: &str, value: &str) -> Result<()> {
        let parts = chunks(value)?;
        let previous = self.0.get(id)?;
        let old = previous
            .as_deref()
            .map(|v| manifest(v))
            .transpose()?
            .flatten();
        let bank = old.as_ref().map(|m| 1 - m.bank).unwrap_or(0);
        self.clear_bank(id, bank, SLOTS)?; // Also removes debris from a killed, uncommitted write.
        let result = (|| {
            for (n, part) in parts.iter().enumerate() {
                let target = slot(id, bank, n);
                self.0.set(&target, part)?;
                ensure!(
                    self.0.get(&target)?.as_deref().map(|v| v.as_str()) == Some(part.as_str()),
                    "SECURE SESSION SAVE: Windows Credential Manager could not verify its write."
                );
            }
            let marker = format!(
                "{PREFIX}{}",
                serde_json::to_string(&Manifest {
                    bank,
                    chunks: parts.len(),
                    bytes: value.len(),
                    sha256: hex::encode(Sha256::digest(value.as_bytes()))
                })?
            );
            self.0.set(id, &marker)?;
            ensure!(
                self.0.get(id)?.as_deref().map(|v| v.as_str()) == Some(marker.as_str()),
                "SECURE SESSION SAVE: Windows Credential Manager could not verify its commit."
            );
            Ok(())
        })();
        if result.is_err() {
            let rollback = match previous {
                Some(v) => self.0.set(id, &v),
                None => self.0.delete(id),
            };
            if rollback.is_ok() {
                let _ = self.clear_bank(id, bank, SLOTS);
            }
            return result;
        }
        if let Some(m) = old {
            self.clear_bank(id, m.bank, m.chunks)?;
        }
        Ok(())
    }
    fn delete(&self, id: &str) -> Result<()> {
        // Known SPUDZWARE-derived names only, even if the root record is malformed.
        let a = self.clear_bank(id, 0, SLOTS);
        let b = self.clear_bank(id, 1, SLOTS);
        let c = self.0.delete(id);
        a.and(b).and(c)
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    use std::{
        collections::HashMap,
        sync::{
            atomic::{AtomicBool, Ordering},
            Arc, Mutex,
        },
    };
    #[derive(Clone, Default)]
    struct NativeLimit {
        data: Arc<Mutex<HashMap<String, String>>>,
        fail: Arc<AtomicBool>,
    }
    impl Backend for NativeLimit {
        fn get(&self, id: &str) -> Result<Option<Zeroizing<String>>> {
            Ok(self
                .data
                .lock()
                .unwrap()
                .get(id)
                .cloned()
                .map(Zeroizing::new))
        }
        fn set(&self, id: &str, value: &str) -> Result<()> {
            ensure!(
                value.encode_utf16().count() * 2 <= 2560,
                "Windows TooLong fixture"
            );
            if self.fail.swap(false, Ordering::SeqCst) {
                anyhow::bail!("Windows write failure fixture")
            }
            self.data.lock().unwrap().insert(id.into(), value.into());
            Ok(())
        }
        fn delete(&self, id: &str) -> Result<()> {
            self.data.lock().unwrap().remove(id);
            Ok(())
        }
    }
    #[test]
    fn reproduces_original_combined_session_overflow_and_preserves_unicode() {
        let b = NativeLimit::default();
        let text = Zeroizing::new(format!(
            "{{\"refresh_token\":\"{}\",\"minecraft_token\":\"{}\"}}",
            "r".repeat(900),
            "m".repeat(1600)
        ));
        assert!(b.set("account", &text).is_err());
        let store = WindowsSessionStore(b.clone());
        store.set("account", &text).unwrap();
        assert_eq!(
            store.get("account").unwrap().unwrap().as_str(),
            text.as_str()
        );
        let unicode = "🔐é漢".repeat(3000);
        store.set("account", &unicode).unwrap();
        assert_eq!(store.get("account").unwrap().unwrap().as_str(), unicode);
    }
    #[test]
    fn restart_update_delete_and_unrelated_credentials_are_preserved() {
        let b = NativeLimit::default();
        b.set("unrelated-Microsoft", "private-unrelated-fixture")
            .unwrap();
        let store = WindowsSessionStore(b.clone());
        store.set("account", &"r".repeat(32000)).unwrap();
        let restarted = WindowsSessionStore(b.clone());
        assert_eq!(restarted.get("account").unwrap().unwrap().len(), 32000);
        restarted.set("account", "rotated-refresh-fixture").unwrap();
        assert_eq!(
            store.get("account").unwrap().unwrap().as_str(),
            "rotated-refresh-fixture"
        );
        store.delete("account").unwrap();
        assert_eq!(b.data.lock().unwrap().len(), 1);
        assert!(b.get("unrelated-Microsoft").unwrap().is_some());
    }
    #[test]
    fn failed_update_retains_previous_generation() {
        let b = NativeLimit::default();
        let s = WindowsSessionStore(b.clone());
        s.set("account", "old-private-fixture").unwrap();
        b.fail.store(true, Ordering::SeqCst);
        assert!(s.set("account", "new-private-fixture").is_err());
        assert_eq!(
            s.get("account").unwrap().unwrap().as_str(),
            "old-private-fixture"
        );
    }
    #[test]
    fn legacy_and_corrupt_records_can_be_removed_without_global_deletion() {
        let b = NativeLimit::default();
        b.set("account", "legacy-private-fixture").unwrap();
        let s = WindowsSessionStore(b.clone());
        assert_eq!(
            s.get("account").unwrap().unwrap().as_str(),
            "legacy-private-fixture"
        );
        s.set("account", "new-private-fixture").unwrap();
        let marker = b.get("account").unwrap().unwrap();
        let m = manifest(&marker).unwrap().unwrap();
        b.delete(&slot("account", m.bank, 0)).unwrap();
        assert!(s.get("account").is_err());
        s.delete("account").unwrap();
        assert!(b.data.lock().unwrap().is_empty());
        b.set("account", &format!("{PREFIX}{{\"bank\":999}}"))
            .unwrap();
        assert!(s.get("account").is_err());
        s.delete("account").unwrap();
    }
    #[test]
    fn oversized_payload_is_rejected_without_modifying_existing_credentials() {
        let b = NativeLimit::default();
        let s = WindowsSessionStore(b.clone());
        s.set("account", "kept-private-fixture").unwrap();
        assert!(s.set("account", &"x".repeat(MAX_BYTES + 1)).is_err());
        assert_eq!(
            s.get("account").unwrap().unwrap().as_str(),
            "kept-private-fixture"
        );
    }
}
