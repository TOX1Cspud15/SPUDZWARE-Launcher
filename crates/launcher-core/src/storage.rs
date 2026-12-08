use crate::diagnostics::{Diagnostics, MutexExt};
use crate::{model::*, security::*};
use anyhow::{ensure, Context, Result};
use rusqlite::{params, Connection, OptionalExtension};
use serde::{de::DeserializeOwned, Serialize};
use std::{
    fs,
    path::{Path, PathBuf},
    sync::Mutex,
};

pub struct Store {
    pub root: PathBuf,
    db: Mutex<Connection>,
    issues: Mutex<Vec<DataIssue>>,
}

#[derive(Clone, Serialize)]
pub struct DataIssue {
    pub kind: String,
    pub id: String,
    pub title: String,
    pub detail: String,
    pub path: PathBuf,
}
impl Store {
    pub fn new(root: PathBuf) -> Result<Self> {
        Self::new_with_stage(root, &|_, _| {})
    }
    pub fn new_with_stage(root: PathBuf, stage: &dyn Fn(&str, &str)) -> Result<Self> {
        stage("folders", "Preparing local folders");
        for name in [
            "instances",
            "cache",
            "java",
            "logs",
            "backups",
            "downloads",
            "settings",
        ] {
            fs::create_dir_all(root.join(name)).with_context(||format!("Cannot access the {name} folder. Check the drive, free space, and permissions."))?;
        }
        stage("database", "Opening and checking the local database");
        let db = Connection::open(root.join("launcher.sqlite"))
            .context("Cannot open launcher.sqlite. Your data has not been reset.")?;
        db.busy_timeout(std::time::Duration::from_secs(3))?;
        let check: String = db
            .query_row("PRAGMA quick_check(1)", [], |r| r.get(0))
            .context("The local database is damaged or unavailable. Back it up before recovery.")?;
        ensure!(
            check == "ok",
            "The local database failed its integrity check: {check}. It has not been reset."
        );
        db.pragma_update(None, "journal_mode", "WAL")?;
        let version: u32 = db.pragma_query_value(None, "user_version", |r| r.get(0))?;
        ensure!(version <= 1, "This database needs a newer launcher");
        db.execute_batch("CREATE TABLE IF NOT EXISTS instances(id TEXT PRIMARY KEY,data TEXT NOT NULL);CREATE TABLE IF NOT EXISTS accounts(id TEXT PRIMARY KEY,data TEXT NOT NULL);CREATE TABLE IF NOT EXISTS servers(id TEXT PRIMARY KEY,data TEXT NOT NULL);CREATE TABLE IF NOT EXISTS settings(id TEXT PRIMARY KEY,data TEXT NOT NULL);CREATE TABLE IF NOT EXISTS play_sessions(id TEXT PRIMARY KEY,instance_id TEXT NOT NULL,started_at INTEGER,ended_at INTEGER,exit_code INTEGER);PRAGMA user_version=1;")?;
        Ok(Self {
            root,
            db: Mutex::new(db),
            issues: Mutex::new(Vec::new()),
        })
    }
    pub fn issues(&self) -> Vec<DataIssue> {
        self.issues.recover().clone()
    }
    fn issue(&self, kind: &str, id: &str, error: &str) {
        let mut issues = self.issues.recover();
        if issues.iter().any(|i| i.kind == kind && i.id == id) {
            return;
        }
        issues.push(DataIssue {
            kind: kind.into(),
            id: id.into(),
            title: format!("Damaged {kind} record"),
            detail: redact(error, &[]),
            path: if kind == "instances" && valid_id(id).is_ok() {
                self.root.join("instances").join(id)
            } else {
                self.root.join("launcher.sqlite")
            },
        });
        drop(issues);
        Diagnostics::new(self.root.clone()).error("metadata", &format!("{kind} {id}: {error}"));
    }
    fn list<T: DeserializeOwned>(&self, table: &str) -> Result<Vec<T>> {
        let db = self.db.recover();
        let mut q = db.prepare(&format!("SELECT id,data FROM {table} ORDER BY rowid DESC"))?;
        let rows = q.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?)))?;
        let mut out = Vec::new();
        for row in rows {
            let (id, s) = match row {
                Ok(row) => row,
                Err(e) => {
                    self.issue(
                        table,
                        "unknown",
                        &format!("An unreadable database row was preserved: {e}"),
                    );
                    continue;
                }
            };
            if serde_json::from_str::<serde_json::Value>(&s)
                .ok()
                .and_then(|v| v["id"].as_str().map(String::from))
                .as_deref()
                != Some(id.as_str())
            {
                self.issue(table,&id,"The stored record identity does not match its database key. The row was preserved.");
                continue;
            }
            match serde_json::from_str(&s) {
                Ok(value) => out.push(value),
                Err(e) => self.issue(
                    table,
                    &id,
                    &format!("This record cannot be read: {e}. The original row was preserved."),
                ),
            }
        }
        Ok(out)
    }
    fn get<T: DeserializeOwned>(&self, table: &str, id: &str) -> Result<T> {
        let s: String = self.db.recover().query_row(
            &format!("SELECT data FROM {table} WHERE id=?1"),
            [id],
            |r| r.get(0),
        )?;
        Ok(serde_json::from_str(&s)?)
    }
    fn put<T: Serialize>(&self, table: &str, id: &str, value: &T) -> Result<()> {
        self.db.recover().execute(&format!("INSERT INTO {table}(id,data) VALUES (?1,?2) ON CONFLICT(id) DO UPDATE SET data=excluded.data"),params![id,serde_json::to_string(value)?])?;
        Ok(())
    }
    fn decode_desktop_record(raw: Option<String>) -> Result<crate::desktop_library::DesktopLibrary> {
        let config = match raw {
            Some(raw) => {
                ensure!(raw.len() <= 1024 * 1024, "Collection preferences are too large; the saved record was preserved");
                serde_json::from_str(&raw).context("Unreadable collection preferences; the saved record was preserved")?
            }
            None => crate::desktop_library::DesktopLibrary::default(),
        };
        config.validate()?;
        Ok(config)
    }
    pub(crate) fn read_desktop_record(&self) -> Result<crate::desktop_library::DesktopLibrary> {
        let raw = self.db.recover().query_row("SELECT data FROM settings WHERE id='desktop-library'", [], |r| r.get::<_, String>(0)).optional()?;
        Self::decode_desktop_record(raw)
    }
    pub fn update_desktop_library(&self, change: impl FnOnce(&mut crate::desktop_library::DesktopLibrary) -> Result<()>) -> Result<()> {
        // Keep read/modify/write under one database lock so background selection
        // and Home customisation cannot discard another collection edit.
        let db = self.db.recover();
        let raw = db.query_row("SELECT data FROM settings WHERE id='desktop-library'", [], |r| r.get::<_, String>(0)).optional()?;
        let mut config = Self::decode_desktop_record(raw)?;
        change(&mut config)?;
        config.validate()?;
        let encoded = serde_json::to_string(&config)?;
        ensure!(encoded.len() <= 1024 * 1024, "Collection preferences are too large");
        db.execute("INSERT INTO settings(id,data) VALUES ('desktop-library',?1) ON CONFLICT(id) DO UPDATE SET data=excluded.data", [encoded])?;
        Ok(())
    }
    pub fn instances(&self) -> Result<Vec<Instance>> {
        let rows: Vec<Instance> = self.list("instances")?;
        Ok(rows.into_iter().filter_map(|mut i| {
            if valid_id(&i.id).is_err() || i.name.trim().is_empty() || i.minecraft.is_empty() || i.minecraft.contains(['/', '\\']) {self.issue("instances",&i.id,"Invalid instance identity or profile. The row was preserved.");return None;}
            let directory=self.root.join("instances").join(&i.id);
            let mut damaged=false;
            let staged_pack = read_metadata(&directory.join("pack-install.json")).ok().and_then(|bytes|serde_json::from_slice::<serde_json::Value>(&bytes).ok()).is_some_and(|job|job["instance_id"].as_str()==Some(i.id.as_str())&&job["state"].as_str()!=Some("ready"));
            if !directory.join(".minecraft").is_dir() && !staged_pack && !["not_installed","incomplete","cancelled"].contains(&i.status.as_str()) {damaged=true;self.issue("installation",&i.id,"The instance folder is missing. Check its drive or use Repair.");i.status="failed".into();}
            let metadata=directory.join("instance.json");
            if metadata.exists(){match read_metadata(&metadata){Ok(bytes) if serde_json::from_slice::<Instance>(&bytes).map(|v|v.id==i.id).unwrap_or(false)=>{},_=>{damaged=true;self.issue("instance-file",&i.id,"instance.json is unreadable or has a mismatched identity. The database copy remains available for Repair.");i.status="failed".into();}}}
            if !damaged{self.issues.recover().retain(|issue|!(issue.id==i.id&&matches!(issue.kind.as_str(),"installation"|"instance-file")));}
            Some(i)
        }).collect())
    }
    pub fn instance(&self, id: &str) -> Result<Instance> {
        valid_id(id)?;
        let instance: Instance = self.get("instances", id)?;
        ensure!(
            instance.id == id
                && !instance.minecraft.is_empty()
                && !instance.minecraft.contains(['/', '\\']),
            "Instance profile is invalid. Open its recovery details in Library."
        );
        Ok(instance)
    }
    pub fn recover_instance(&self, id: &str) -> Result<Instance> {
        let path = self.instance_dir(id)?.join("instance.json");
        let mut instance:Instance=serde_json::from_slice(&fs::read(&path).context("No readable instance.json copy is available. Keep the original files and inspect the error log.")?)?;
        ensure!(
            instance.id == id
                && !instance.minecraft.is_empty()
                && !instance.minecraft.contains(['/', '\\']),
            "The saved instance file does not match this record"
        );
        let raw: Option<String> = self
            .db
            .recover()
            .query_row("SELECT data FROM instances WHERE id=?1", [id], |r| r.get(0))
            .optional()?;
        if let Some(raw) = raw {
            atomic_write(
                &self
                    .root
                    .join("backups")
                    .join(format!("damaged-instance-{id}-{}.json", now())),
                raw.as_bytes(),
            )?;
        }
        instance.status = "failed".into();
        self.put_instance(&instance)?;
        self.issues.recover().retain(|i| i.id != id);
        Ok(instance)
    }
    pub fn put_instance(&self, i: &Instance) -> Result<()> {
        let path = self.instance_dir(&i.id)?.join("instance.json");
        let previous = match read_metadata(&path) {
            Ok(bytes) => Some(bytes),
            Err(error)
                if error
                    .downcast_ref::<std::io::Error>()
                    .map(|e| e.kind() == std::io::ErrorKind::NotFound)
                    .unwrap_or(false) =>
            {
                None
            }
            Err(error) => return Err(error),
        };
        if let Some(bytes) = previous.as_ref() {
            if serde_json::from_slice::<Instance>(bytes).is_err() {
                atomic_write(
                    &self.root.join("backups").join(format!(
                        "damaged-instance-file-{}-{}.json",
                        i.id,
                        now()
                    )),
                    bytes,
                )?;
            }
        }
        let mut db = self.db.recover();
        let transaction = db.transaction()?;
        transaction.execute(
            "INSERT INTO instances(id,data) VALUES (?1,?2) ON CONFLICT(id) DO UPDATE SET data=excluded.data",
            params![i.id, serde_json::to_string(i)?],
        )?;
        atomic_write(&path, &serde_json::to_vec_pretty(i)?)?;
        if let Err(error) = transaction.commit() {
            let recovery = match previous {
                Some(bytes) => atomic_write(&path, &bytes),
                None => fs::remove_file(&path).map_err(anyhow::Error::from),
            };
            recovery
                .context("Database commit failed and instance metadata could not be restored")?;
            return Err(error)
                .context("Instance metadata commit failed; previous metadata was restored");
        }
        Ok(())
    }
    pub fn remove_instance(&self, id: &str) -> Result<()> {
        valid_id(id)?;
        self.db
            .recover()
            .execute("DELETE FROM instances WHERE id=?1", [id])?;
        Ok(())
    }
    pub fn instance_dir(&self, id: &str) -> Result<PathBuf> {
        valid_id(id)?;
        safe_join(&self.root.join("instances"), id)
    }
    pub fn game(&self, id: &str) -> Result<PathBuf> {
        Ok(self.instance_dir(id)?.join(".minecraft"))
    }
    pub fn settings(&self) -> Result<Settings> {
        let s: Option<String> = self
            .db
            .recover()
            .query_row("SELECT data FROM settings WHERE id='app'", [], |r| r.get(0))
            .optional()?;
        match s {
            None => Ok(Settings::default()),
            Some(raw) => match serde_json::from_str::<Settings>(&raw) {
                Ok(mut s)
                    if s.schema == 1
                        && (1..=12).contains(&s.concurrent_downloads)
                        && (1..=100).contains(&s.backup_retention)
                        && (512..=65536).contains(&s.default_ram_mb) =>
                {
                    // Retired Dev subscriptions return to Stable without resetting other settings.
                    if !matches!(s.update_channel.as_str(), "stable" | "beta") { s.update_channel = "stable".into(); }
                    Ok(crate::microsoft_config::migrate_legacy_settings(
                        &raw,
                        s,
                        crate::microsoft_config::publisher_client_id(),
                    ))
                }
                _ => {
                    self.issue("settings","app","Saved settings are unreadable or outside supported limits. Session defaults are in use. The original record has been preserved; use Restore settings in Settings to make a backup and reset it.");
                    Ok(Settings::default())
                }
            },
        }
    }
    pub fn settings_damaged(&self) -> bool {
        self.issues.recover().iter().any(|i| i.kind == "settings")
    }
    pub fn restore_settings(&self) -> Result<PathBuf> {
        let raw: String =
            self.db
                .recover()
                .query_row("SELECT data FROM settings WHERE id='app'", [], |r| r.get(0))?;
        let path = self.root.join("backups").join(format!(
            "damaged-settings-{}-{}.json",
            now(),
            uuid::Uuid::new_v4()
        ));
        atomic_write(&path, raw.as_bytes())?;
        self.put("settings", "app", &Settings::default())?;
        self.issues.recover().retain(|i| i.kind != "settings");
        Ok(path)
    }
    pub fn put_settings(&self, s: &Settings) -> Result<()> {
        let _ = self.settings()?;
        ensure!(!self.settings_damaged(),"Original damaged settings were preserved. Restore settings explicitly before saving changes.");
        ensure!(
            s.schema == 1
                && s.concurrent_downloads >= 1
                && s.concurrent_downloads <= 12
                && s.backup_retention >= 1
                && s.backup_retention <= 100,
            "Invalid settings limits"
        );
        if !s.microsoft_client_id.is_empty() {
            uuid::Uuid::parse_str(&s.microsoft_client_id)?;
        }
        self.put("settings", "app", s)
    }
    pub fn accounts(&self) -> Result<Vec<Account>> {
        self.list("accounts")
    }
    pub fn put_account(&self, a: &Account) -> Result<()> {
        self.put("accounts", &a.id, a)
    }
    pub fn remove_account(&self, id: &str) -> Result<()> {
        self.db
            .recover()
            .execute("DELETE FROM accounts WHERE id=?1", [id])?;
        Ok(())
    }
    pub fn servers(&self) -> Result<Vec<Server>> {
        self.list("servers")
    }
    pub fn put_server(&self, s: &Server) -> Result<()> {
        valid_id(&s.id)?;
        self.instance(&s.instance_id)?;
        ensure!(
            !s.name.trim().is_empty()
                && s.name.len() <= 100
                && s.address.len() <= 255
                && !s.address.is_empty()
                && s.address
                    .chars()
                    .all(|c| c.is_ascii_alphanumeric() || ".:-_[]".contains(c)),
            "Invalid server name or address"
        );
        self.put("servers", &s.id, s)
    }
    pub fn remove_server(&self, id: &str) -> Result<()> {
        valid_id(id)?;
        self.db
            .recover()
            .execute("DELETE FROM servers WHERE id=?1", [id])?;
        Ok(())
    }
    pub fn session(
        &self,
        id: &str,
        instance: &str,
        start: u64,
        end: u64,
        code: Option<i32>,
    ) -> Result<()> {
        self.db.recover().execute(
            "INSERT OR REPLACE INTO play_sessions VALUES (?1,?2,?3,?4,?5)",
            params![id, instance, start, end, code],
        )?;
        Ok(())
    }
    pub fn log(&self, message: &str) {
        Diagnostics::new(self.root.clone()).log("launcher.log", "INFO", "launcher", message);
    }
}
pub fn size(path: &Path) -> u64 {
    walkdir::WalkDir::new(path)
        .follow_links(false)
        .into_iter()
        .filter_map(|e| e.ok())
        .filter(|e| e.file_type().is_file())
        .filter_map(|e| e.metadata().ok())
        .map(|m| m.len())
        .sum()
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejected_database_update_preserves_instance_file() {
        let directory = tempfile::tempdir().unwrap();
        let store = Store::new(directory.path().into()).unwrap();
        let mut instance = test_instance();
        store.put_instance(&instance).unwrap();
        let path = store
            .instance_dir(&instance.id)
            .unwrap()
            .join("instance.json");
        let original = fs::read(&path).unwrap();
        store.db.lock().unwrap().execute_batch("CREATE TRIGGER reject_instance_update BEFORE UPDATE ON instances BEGIN SELECT RAISE(ABORT, 'simulated database rejection'); END;").unwrap();
        instance.name = "Should not be committed".into();
        assert!(store.put_instance(&instance).is_err());
        assert_eq!(fs::read(path).unwrap(), original);
        assert_eq!(store.instance(&instance.id).unwrap().name, "Recovery test");
    }
    #[test]
    fn metadata_roundtrip_and_migration_guard() {
        let d = tempfile::tempdir().unwrap();
        let s = Store::new(d.path().into()).unwrap();
        let mut x = Settings::default();
        x.backup_retention = 7;
        s.put_settings(&x).unwrap();
        assert_eq!(s.settings().unwrap().backup_retention, 7);
        assert_eq!(s.accounts().unwrap().len(), 0);
        drop(s);
        let db = Connection::open(d.path().join("launcher.sqlite")).unwrap();
        db.pragma_update(None, "user_version", 99).unwrap();
        drop(db);
        assert!(Store::new(d.path().into()).is_err());
    }
}

#[cfg(test)]
mod microsoft_publisher_config_tests {
    use super::*;
    #[test]
    fn saved_override_flag_and_id_survive_roundtrip() {
        let root = tempfile::tempdir().unwrap();
        let store = Store::new(root.path().into()).unwrap();
        let mut settings = Settings::default();
        settings.microsoft_client_id = "2a897b36-f38a-4b6d-8a6a-9fd203215d2e".into();
        settings.microsoft_development_override_enabled = true;
        store.put_settings(&settings).unwrap();
        let saved = store.settings().unwrap();
        assert_eq!(saved.microsoft_client_id, settings.microsoft_client_id);
        assert!(saved.microsoft_development_override_enabled);
        settings.microsoft_development_override_enabled = false;
        store.put_settings(&settings).unwrap();
        assert!(
            !store
                .settings()
                .unwrap()
                .microsoft_development_override_enabled
        );
    }
    #[test]
    fn new_settings_never_persist_a_build_default_as_an_override() {
        let root = tempfile::tempdir().unwrap();
        let store = Store::new(root.path().into()).unwrap();
        let settings = store.settings().unwrap();
        assert!(settings.microsoft_client_id.is_empty());
        assert!(!settings.microsoft_development_override_enabled);
    }
}
