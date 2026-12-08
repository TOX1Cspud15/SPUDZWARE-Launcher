//! Distinguish unavailable prerequisites/time limits from damaged installation files.
use anyhow::Result;
use std::{cell::Cell, fmt, time::{Duration, Instant}};

#[derive(Debug)]
pub(crate) enum Problem {
    Java(String),
    Mods(String),
    Slow,
}
impl Problem {
    pub(crate) fn status(&self) -> &'static str {
        match self {
            Self::Java(_) => "JAVA REQUIRED",
            Self::Mods(_) => "MODS NEED ATTENTION",
            Self::Slow => "CHECK TIMED OUT",
        }
    }
}
impl fmt::Display for Problem {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Java(s) | Self::Mods(s) => f.write_str(s),
            Self::Slow => f.write_str("File checking exceeded 90 seconds. Check the drive and retry; no repair or files were changed."),
        }
    }
}
impl std::error::Error for Problem {}

thread_local! {
    static DEADLINE: Cell<Option<Instant>> = const { Cell::new(None) };
}
/// Scoped to one synchronous verifier; must not move across async workers.
pub(crate) struct Budget {
    previous: Option<Instant>,
    _same_thread: std::marker::PhantomData<std::rc::Rc<()>>,
}
impl Budget {
    pub(crate) fn start(duration: Duration) -> Self {
        Self::until(Some(Instant::now() + duration))
    }
    pub(crate) fn deadline() -> Option<Instant> {
        DEADLINE.with(Cell::get)
    }
    pub(crate) fn until(deadline: Option<Instant>) -> Self {
        let previous = DEADLINE.with(|d| {
            let old = d.get();
            d.set(match (old, deadline) {
                (Some(a), Some(b)) => Some(a.min(b)),
                (a, b) => a.or(b),
            });
            old
        });
        Self { previous, _same_thread: std::marker::PhantomData }
    }
}
impl Drop for Budget {
    fn drop(&mut self) {
        DEADLINE.with(|d| d.set(self.previous));
    }
}
pub(crate) fn check() -> Result<()> {
    if DEADLINE.with(|d| d.get().is_some_and(|v| Instant::now() >= v)) {
        return Err(Problem::Slow.into());
    }
    Ok(())
}

#[cfg(test)] mod tests {
 use super::*;
 use crate::{Launcher,model::{test_instance,Instance},security::atomic_write,instance_flow::fingerprint};
 use std::{fs,path::PathBuf,sync::Arc};
 fn fixture()->(tempfile::TempDir,Arc<Launcher>,Instance,PathBuf) {
  let d=tempfile::tempdir().unwrap();let app=Launcher::new(d.path().join("launcher")).unwrap();let mut i=test_instance();i.custom_java=Some(d.path().join("missing-java.exe").to_string_lossy().into());app.store.put_instance(&i).unwrap();let game=app.store.game(&i.id).unwrap();fs::create_dir_all(game.join("saves/world")).unwrap();fs::write(game.join("saves/world/level.dat"),b"PRESERVE WORLD").unwrap();let file=game.join("client.jar");fs::write(&file,b"VERIFIED").unwrap();
  let receipt=app.store.instance_dir(&i.id).unwrap().join("runtime-integrity.json");atomic_write(&receipt,&serde_json::to_vec(&serde_json::json!({"fingerprint":fingerprint(&i),"files":[{"path":file.strip_prefix(&app.store.root).unwrap().to_string_lossy().replace('\\',"/"),"sha256":crate::safe_archive::sha256(&file).unwrap()}]})).unwrap()).unwrap();(d,app,i,file)
 }
 #[tokio::test] async fn unavailable_java_does_not_permanently_mark_a_good_instance_for_repair() {
  let (_d,app,i,_file)=fixture();let receipt=app.store.instance_dir(&i.id).unwrap().join("runtime-integrity.json");let before=fs::read(&receipt).unwrap();let state=app.instance_runtime_state(&i.id).await.unwrap();assert_eq!(state["status"],"JAVA REQUIRED");assert_eq!(state["playEnabled"],false);assert_eq!(app.store.instance(&i.id).unwrap().status,"ready");assert_eq!(before,fs::read(receipt).unwrap());
 }
 #[tokio::test] async fn running_game_does_not_trigger_full_validation_or_repair() {
  let (_d,app,i,_file)=fixture();app.running.lock().unwrap().insert(i.id.clone(),12345);
  assert_eq!(app.instance_runtime_state(&i.id).await.unwrap()["status"],"RUNNING");assert_eq!(app.store.instance(&i.id).unwrap().status,"ready");
  app.running.lock().unwrap().remove(&i.id);assert_eq!(app.instance_runtime_state(&i.id).await.unwrap()["status"],"JAVA REQUIRED");
 }
 #[cfg(windows)]
 #[tokio::test]
 async fn edited_pack_can_play_with_a_missing_original_and_a_new_conflicting_mod() {
  use std::io::Write;
  let java = std::env::var_os("SPUDZWARE_TEST_JAVA").expect("Set SPUDZWARE_TEST_JAVA");
  let (_root, app, mut instance, client) = fixture();
  let runtime = crate::java::inspect(std::path::Path::new(&java), false).unwrap();
  instance.custom_java = Some(runtime.path);
  instance.java_major = runtime.major;
  instance.loader = crate::model::Loader::Fabric;
  app.store.put_instance(&instance).unwrap();
  let game = client.parent().unwrap();
  let mods = game.join("mods");
  fs::create_dir(&mods).unwrap();
  let mut jar = zip::ZipWriter::new(fs::File::create(mods.join("new.jar")).unwrap());
  jar.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default()).unwrap();
  jar.write_all(br#"{"schemaVersion":1,"id":"newmod","version":"1.0","depends":{"removedmod":"*"}}"#).unwrap();
  jar.finish().unwrap();
  let receipt = app.store.instance_dir(&instance.id).unwrap().join("runtime-integrity.json");
  let record_path = |path: &std::path::Path| path.strip_prefix(&app.store.root).unwrap().to_string_lossy().replace('\\', "/");
  let record = serde_json::json!({"fingerprint":fingerprint(&instance),"files":[
   {"path":record_path(&client),"sha256":crate::safe_archive::sha256(&client).unwrap()},
   {"path":record_path(&mods.join("removed.jar")),"sha256":"00".repeat(32)}
  ]});
  atomic_write(&receipt, &serde_json::to_vec(&record).unwrap()).unwrap();
  assert!(app.checked_runtime(&instance, false).is_err());
  let pack = crate::pack_workflow::PackRecord {
   name: "Edited pack".into(), version: "1".into(), minecraft: instance.minecraft.clone(),
   loader: instance.loader.clone(), loader_version: instance.loader_version.clone(), files: Default::default(),
   resolutions: vec![], launch_sha256: None,
  };
  atomic_write(&game.join("spudzware-pack.json"), &serde_json::to_vec(&pack).unwrap()).unwrap();
  app.checked_runtime(&instance, false).unwrap();
  assert_eq!(app.instance_runtime_status(&instance.id, true).await.unwrap()["status"], "READY");
  assert_eq!(serde_json::from_slice::<serde_json::Value>(&fs::read(&receipt).unwrap()).unwrap(), record);
  fs::write(&client, b"CORRUPTED GAME FILE").unwrap();
  assert!(app.checked_runtime(&instance, false).is_err());
 }
 #[cfg(windows)] #[tokio::test] async fn repaired_file_is_rechecked_without_reinstall_or_resealing() {
  let Some(java)=std::env::var_os("SPUDZWARE_TEST_JAVA") else {eprintln!("External Java fixture unavailable");return;};
  let (_d,app,mut i,file)=fixture();let runtime=crate::java::inspect(std::path::Path::new(&java),false).unwrap();i.custom_java=Some(runtime.path);i.java_major=runtime.major;app.store.put_instance(&i).unwrap();
  let receipt=app.store.instance_dir(&i.id).unwrap().join("runtime-integrity.json");let original=fs::read(&receipt).unwrap();
  fs::write(&file,b"CORRUPTED").unwrap();assert_eq!(app.instance_runtime_state(&i.id).await.unwrap()["status"],"REPAIR REQUIRED");assert_eq!(app.store.instance(&i.id).unwrap().status,"repair_required");
  fs::write(&file,b"VERIFIED").unwrap();assert_eq!(app.instance_runtime_state(&i.id).await.unwrap()["status"],"READY");assert_eq!(app.store.instance(&i.id).unwrap().status,"ready");assert_eq!(original,fs::read(receipt).unwrap());assert_eq!(fs::read(file.parent().unwrap().join("saves/world/level.dat")).unwrap(),b"PRESERVE WORLD");
 }
 #[test] fn deadline_is_thread_local_and_nested_scopes_cannot_extend_it() {
  let _outer=Budget::start(Duration::ZERO);{let _inner=Budget::start(Duration::from_secs(90));assert!(crate::tasks::check().is_err());}
  assert!(crate::tasks::check().is_err());std::thread::spawn(||crate::tasks::check().unwrap()).join().unwrap();
 }
 #[tokio::test] async fn navigation_reads_saved_state_without_probing_java_or_hashing_game_files() {
  let (_d,app,i,file)=fixture();fs::write(&file,b"changed bytes").unwrap();
  let state=app.instance_runtime_status(&i.id,false).await.unwrap();
  assert_eq!(state["status"],"READY");assert_eq!(state["checksDeferred"],true);
  assert_eq!(app.store.instance(&i.id).unwrap().status,"ready");
  // Full validation is still required; a missing Java runtime never gains launch authorization.
  assert_eq!(app.instance_runtime_state(&i.id).await.unwrap()["status"],"JAVA REQUIRED");
 }
 #[tokio::test] async fn navigation_keeps_missing_and_changed_receipts_actionable_without_resealing() {
  let (_d,app,mut i,_file)=fixture();let receipt=app.store.instance_dir(&i.id).unwrap().join("runtime-integrity.json");let original=fs::read(&receipt).unwrap();
  i.minecraft="different-version".into();app.store.put_instance(&i).unwrap();
  assert_eq!(app.instance_runtime_status(&i.id,false).await.unwrap()["status"],"REPAIR REQUIRED");assert_eq!(fs::read(&receipt).unwrap(),original);
  fs::remove_file(&receipt).unwrap();assert_eq!(app.instance_runtime_status(&i.id,false).await.unwrap()["playEnabled"],false);assert!(!receipt.exists());
 }
 #[tokio::test] async fn navigation_does_not_repair_or_recreate_missing_game_folders() {
  let (_d,app,i,file)=fixture();let game=file.parent().unwrap();fs::rename(game,game.with_extension("offline")).unwrap();
  let state=app.instance_runtime_status(&i.id,false).await.unwrap();assert_eq!(state["status"],"REPAIR REQUIRED");assert!(!game.exists());assert_eq!(app.store.instance(&i.id).unwrap().status,"ready");
 }
 #[cfg(windows)] #[tokio::test] async fn play_validation_still_rejects_corruption_after_fast_home_status() {
  let Some(java)=std::env::var_os("SPUDZWARE_TEST_JAVA") else {panic!("Set SPUDZWARE_TEST_JAVA for this check")};
  let (_d,app,mut i,file)=fixture();let runtime=crate::java::inspect(std::path::Path::new(&java),false).unwrap();i.custom_java=Some(runtime.path);i.java_major=runtime.major;app.store.put_instance(&i).unwrap();
  let receipt=app.store.instance_dir(&i.id).unwrap().join("runtime-integrity.json");let original=fs::read(&receipt).unwrap();
  fs::write(&file,b"CORRUPTED").unwrap();assert_eq!(app.instance_runtime_status(&i.id,false).await.unwrap()["status"],"READY");
  assert!(app.checked_runtime(&i,false).is_err());assert_eq!(fs::read(receipt).unwrap(),original);
 }
 #[tokio::test] async fn compact_progress_does_not_read_or_return_logs_until_details_are_requested() {
  let (_d,app,i,_file)=fixture();let log=app.store.game(&i.id).unwrap().join("logs/spudzware-console.log");
  fs::create_dir_all(log.parent().unwrap()).unwrap();fs::write(&log,"x".repeat(40*1024)).unwrap();
  let hidden=app.clone().dispatch(crate::Request{action:"launch_progress".into(),payload:serde_json::json!({"id":i.id,"include_log":false})}).await.unwrap();
  assert_eq!(hidden["log"],"");assert_eq!(hidden["running"],false);
  let details=app.clone().dispatch(crate::Request{action:"launch_progress".into(),payload:serde_json::json!({"id":i.id,"include_log":true})}).await.unwrap();
  assert_eq!(details["log"].as_str().unwrap().len(),32*1024);assert_eq!(fs::metadata(&log).unwrap().len(),40*1024);
  fs::remove_file(log).unwrap();
  assert!(app.dispatch(crate::Request{action:"launch_progress".into(),payload:serde_json::json!({"id":i.id,"include_log":false})}).await.is_ok());
 }
}
