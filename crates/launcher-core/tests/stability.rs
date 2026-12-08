use launcher_core::{
    diagnostics::{Diagnostics, Lifecycle, MutexExt},
    model::*,
    security::*,
    storage::Store,
    tasks::{self, Tasks},
    Launcher, Request,
};
use rusqlite::Connection;
use serde_json::json;
use std::{
    fs,
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};
fn request(action: &str, payload: serde_json::Value) -> Request {
    Request {
        action: action.into(),
        payload,
    }
}
fn instance() -> Instance {
    Instance {
        id: uuid::Uuid::new_v4().to_string(),
        name: "Worlds · Café 你好".into(),
        minecraft: "1.21.4".into(),
        loader: Loader::Fabric,
        loader_version: Some("0.16.10".into()),
        status: "ready".into(),
        java_major: 21,
        ram_mb: 2048,
        custom_java: None,
        jvm_args: vec![],
        favorite: false,
        vr: false,
        created_at: now(),
        last_played: None,
        playtime_seconds: 0,
        sessions: 0,
        mods: vec![],
        background: None,
    }
}
#[test]
fn damaged_settings_use_session_defaults_without_overwriting_the_original() {
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path().into()).unwrap();
    let db = Connection::open(dir.path().join("launcher.sqlite")).unwrap();
    let original = "{broken access_token=abc-secret";
    db.execute("INSERT INTO settings VALUES('app',?1)", [original])
        .unwrap();
    assert_eq!(store.settings().unwrap().concurrent_downloads, 6);
    assert!(store.settings_damaged());
    assert!(store.put_settings(&Settings::default()).is_err());
    let stored: String = db
        .query_row("SELECT data FROM settings", [], |r| r.get(0))
        .unwrap();
    assert_eq!(stored, original);
    let backup = store.restore_settings().unwrap();
    assert_eq!(fs::read_to_string(backup).unwrap(), original);
    assert!(!store.settings_damaged());
    assert!(!fs::read_to_string(dir.path().join("logs/errors.log"))
        .unwrap()
        .contains("abc-secret"));
}
#[test]
fn one_corrupt_instance_row_does_not_block_the_rest() {
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path().into()).unwrap();
    let good = instance();
    fs::create_dir_all(store.game(&good.id).unwrap()).unwrap();
    store.put_instance(&good).unwrap();
    let bad = uuid::Uuid::new_v4().to_string();
    let db = Connection::open(dir.path().join("launcher.sqlite")).unwrap();
    db.execute("INSERT INTO instances VALUES(?1,'{')", [&bad])
        .unwrap();
    let rows = store.instances().unwrap();
    assert_eq!(rows.len(), 1);
    assert_eq!(rows[0].id, good.id);
    assert!(store.issues().iter().any(|i| i.id == bad));
    let original: String = db
        .query_row("SELECT data FROM instances WHERE id=?1", [bad], |r| {
            r.get(0)
        })
        .unwrap();
    assert_eq!(original, "{");
}
#[test]
fn damaged_instance_can_recover_from_a_matching_file_with_a_backup() {
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path().into()).unwrap();
    let good = instance();
    store.put_instance(&good).unwrap();
    let db = Connection::open(dir.path().join("launcher.sqlite")).unwrap();
    db.execute("UPDATE instances SET data='{' WHERE id=?1", [&good.id])
        .unwrap();
    let recovered = store.recover_instance(&good.id).unwrap();
    assert_eq!(recovered.id, good.id);
    assert_eq!(recovered.status, "failed");
    assert!(fs::read_dir(dir.path().join("backups")).unwrap().count() > 0);
}
#[test]
fn corrupt_database_returns_an_error_and_preserves_its_bytes() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("launcher.sqlite");
    let bytes = b"damaged SQLite database fixture";
    fs::write(&path, bytes).unwrap();
    assert!(Launcher::new(dir.path().into()).is_err());
    assert_eq!(fs::read(path).unwrap(), bytes);
}
#[test]
fn locked_database_can_be_retried_without_a_reset() {
    let dir = tempfile::tempdir().unwrap();
    drop(Store::new(dir.path().into()).unwrap());
    let db = Connection::open(dir.path().join("launcher.sqlite")).unwrap();
    db.execute_batch("BEGIN IMMEDIATE; UPDATE settings SET data=data;")
        .unwrap();
    let start = Instant::now();
    assert!(Store::new(dir.path().into()).is_err());
    assert!(start.elapsed() < Duration::from_secs(5));
    db.execute_batch("ROLLBACK").unwrap();
    assert!(Store::new(dir.path().into()).is_ok());
}
#[test]
fn lifecycle_detects_unclean_exit_and_clean_close() {
    let dir = tempfile::tempdir().unwrap();
    let d = Diagnostics::new(dir.path().into());
    let first = Lifecycle::begin(d.clone()).unwrap();
    assert!(!first.recovery);
    first.ready(true).unwrap();
    drop(first);
    let recovery = Lifecycle::begin(d.clone()).unwrap();
    assert!(recovery.recovery);
    recovery.ready(false).unwrap();
    recovery.clean().unwrap();
    drop(recovery);
    assert!(!Lifecycle::begin(d).unwrap().recovery);
}
#[test]
fn failed_atomic_replace_keeps_existing_content_and_removes_the_temporary_file() {
    let dir = tempfile::tempdir().unwrap();
    let destination = dir.path().join("directory");
    fs::create_dir(&destination).unwrap();
    fs::write(destination.join("keep"), b"keep").unwrap();
    assert!(atomic_write(&destination, b"replacement").is_err());
    assert_eq!(fs::read(destination.join("keep")).unwrap(), b"keep");
    assert_eq!(fs::read_dir(dir.path()).unwrap().count(), 1);
}
#[test]
fn poisoned_application_mutex_recovers_without_a_second_panic() {
    let mutex = Arc::new(Mutex::new(5));
    let copy = mutex.clone();
    let _ = std::thread::spawn(move || {
        let _held = copy.lock().unwrap();
        panic!("fixture");
    })
    .join();
    assert_eq!(*mutex.recover(), 5);
}
#[test]
fn diagnostic_tokens_and_headers_are_redacted() {
    let safe=redact("access_token=secret1 refreshToken: secret2 Authorization: Bearer secret3\napi_key=secret4 password=secret5\neyJabcdefghijk.abcdefghijklmnop.qrstuvwxyz",&[]);
    for secret in [
        "secret1",
        "secret2",
        "secret3",
        "secret4",
        "secret5",
        "eyJabcdefghijk",
    ] {
        assert!(!safe.contains(secret), "{safe}");
    }
}
#[test]
fn logs_rotate_and_retain_a_bounded_number_of_crash_reports() {
    let dir = tempfile::tempdir().unwrap();
    let d = Diagnostics::new(dir.path().into());
    fs::create_dir_all(dir.path().join("logs")).unwrap();
    fs::write(
        dir.path().join("logs/launcher.log"),
        vec![b'a'; 2 * 1024 * 1024],
    )
    .unwrap();
    d.log("launcher.log", "INFO", "fixture", "new entry");
    assert!(dir.path().join("logs/launcher.log.1").is_file());
    for n in 0..14 {
        d.crash("fixture", &format!("panic {n} access_token=topsecret"))
            .unwrap();
    }
    assert_eq!(
        fs::read_dir(dir.path().join("logs/crashes"))
            .unwrap()
            .count(),
        12
    );
    assert!(!d.tail("last-crash.json").unwrap().contains("topsecret"));
}
#[tokio::test]
async fn a_backend_panic_is_contained_and_the_next_request_still_works() {
    let dir = tempfile::tempdir().unwrap();
    let app = Launcher::new_with_stage(dir.path().into(), true, &|_, _| {}).unwrap();
    assert!(app
        .clone()
        .dispatch(request("dev_panic", json!({})))
        .await
        .is_err());
    let value = app
        .clone()
        .dispatch(request("bootstrap", json!({})))
        .await
        .unwrap();
    assert_eq!(value["version"], env!("CARGO_PKG_VERSION"));
    assert_eq!(app.tasks.list()[0].status, "failed");
    assert_eq!(app.pending.load(std::sync::atomic::Ordering::SeqCst), 0);
}
#[tokio::test]
async fn cancellation_clears_task_ownership_and_interruption_is_journaled() {
    let dir = tempfile::tempdir().unwrap();
    let d = Diagnostics::new(dir.path().into());
    let (events, _) = tokio::sync::broadcast::channel(20);
    let registry = Tasks::new(d.clone(), events.clone());
    let task = registry.begin("backup", &json!({"id":"fixture"})).unwrap();
    assert!(registry.begin("backup", &json!({"id":"fixture"})).is_err());
    tasks::scope(task.clone(), async {
        tasks::progress("Copying worlds", 2, 5, "files").unwrap();
    })
    .await;
    let recovered = Tasks::new(d, events);
    assert_eq!(recovered.list()[0].status, "interrupted");
    assert_eq!(recovered.list()[0].completed, 2);
    registry.cancel(&task.id).unwrap();
    assert!(task.check().is_err());
    task.finish(&Err(anyhow::anyhow!("cancelled")));
    assert_eq!(registry.list()[0].status, "cancelled");
    assert!(!registry.busy());
}
#[tokio::test]
async fn broken_jar_and_pack_report_errors_without_stopping_the_launcher() {
    let dir = tempfile::tempdir().unwrap();
    let app = Launcher::new(dir.path().into()).unwrap();
    let i = instance();
    let game = app.store.game(&i.id).unwrap();
    fs::create_dir_all(game.join("mods")).unwrap();
    app.store.put_instance(&i).unwrap();
    fs::write(game.join("mods/broken.jar"), b"not a JAR").unwrap();
    let checks = app
        .clone()
        .dispatch(request("mod_check", json!({"id":i.id})))
        .await
        .unwrap();
    assert!(checks
        .as_array()
        .unwrap()
        .iter()
        .any(|c| c["level"] == "error"));
    let path = dir.path().join("broken.mrpack");
    fs::write(&path, b"not a pack").unwrap();
    assert!(app
        .clone()
        .dispatch(request("pack_preview", json!({"path":path})))
        .await
        .is_err());
    assert!(app
        .clone()
        .dispatch(request("operation_tasks", json!({})))
        .await
        .is_ok());
}
#[tokio::test]
async fn failed_backup_keeps_every_original_world_byte() {
    let dir = tempfile::tempdir().unwrap();
    let app = Launcher::new(dir.path().into()).unwrap();
    let i = instance();
    let world = app.store.game(&i.id).unwrap().join("saves/Test World");
    fs::create_dir_all(&world).unwrap();
    let bytes = b"world bytes remain unchanged";
    fs::write(world.join("level.dat"), bytes).unwrap();
    app.store.put_instance(&i).unwrap();
    fs::remove_dir_all(dir.path().join("backups")).unwrap();
    fs::write(dir.path().join("backups"), b"unavailable drive fixture").unwrap();
    assert!(app
        .clone()
        .dispatch(request("backup", json!({"id":i.id})))
        .await
        .is_err());
    assert_eq!(fs::read(world.join("level.dat")).unwrap(), bytes);
}
#[test]
fn missing_java_is_an_actionable_error() {
    assert!(
        launcher_core::java::inspect(std::path::Path::new("/does-not-exist/java"), false).is_err()
    );
}
#[cfg(unix)]
#[test]
fn hung_java_inspection_has_a_deadline() {
    use std::os::unix::fs::PermissionsExt;
    let dir = tempfile::tempdir().unwrap();
    let java = dir.path().join("Java with spaces 你好");
    fs::write(&java, b"#!/bin/sh\nexec sleep 30\n").unwrap();
    fs::set_permissions(&java, fs::Permissions::from_mode(0o755)).unwrap();
    let start = Instant::now();
    let error = launcher_core::java::inspect(&java, false).err().unwrap();
    assert!(error.to_string().contains("3 seconds"));
    assert!(start.elapsed() < Duration::from_secs(5));
}
#[tokio::test]
async fn safe_launcher_start_reads_installed_instances_without_optional_scans() {
    let dir = tempfile::tempdir().unwrap();
    let root = dir.path().join("Profile with spaces 你好");
    let store = Store::new(root.clone()).unwrap();
    let i = instance();
    fs::create_dir_all(store.game(&i.id).unwrap()).unwrap();
    store.put_instance(&i).unwrap();
    drop(store);
    let app = Launcher::new_with_stage(root, true, &|_, _| {}).unwrap();
    let before = app.store.settings().unwrap();
    let data = app
        .clone()
        .dispatch(request("bootstrap", json!({})))
        .await
        .unwrap();
    assert_eq!(data["instances"].as_array().unwrap().len(), 1);
    assert_eq!(data["java"], json!([]));
    assert_eq!(data["safe_start"], true);
    assert_eq!(
        app.store.settings().unwrap().developer_mode,
        before.developer_mode
    );
}
