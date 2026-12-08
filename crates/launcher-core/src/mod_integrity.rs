//! Refresh only a reviewed mod change; never bless changed runtime files or unrelated mods.
use crate::{instance_flow::fingerprint, model::Instance, security::*, Launcher};
use anyhow::{ensure, Context, Result};
use serde_json::{json, Value};
use std::{collections::{BTreeMap, BTreeSet}, fs, path::{Path, PathBuf}};

/// Recognize only direct mod JARs belonging to this instance's mods folder.
pub(crate) fn is_mod_pin(row: &Value, relative_mods: &Path) -> bool {
    row["path"].as_str().and_then(|value| safe_relative(value).ok()).is_some_and(|path| {
        path.parent() == Some(relative_mods) && path.extension().is_some_and(|ext| ext.eq_ignore_ascii_case("jar"))
    })
}

impl Launcher {
    fn mod_integrity_record(&self, before:&Instance, after:&Instance)->Result<Option<(PathBuf,Vec<u8>)>> {
        let mut expected=before.clone();expected.mods=after.mods.clone();
        ensure!(serde_json::to_value(&expected)?==serde_json::to_value(after)?,"A mod change cannot alter the runtime profile");
        let receipt=self.store.instance_dir(&before.id)?.join("runtime-integrity.json");
        // Installation/repair owns its final complete seal. Drafts must not become READY here.
        let editable_pack = self.installed_modpack(before)?;
        if (before.status != "ready" && !(before.status == "repair_required" && editable_pack))
            || !receipt.is_file() || fingerprint(before) == fingerprint(after) {
            return Ok(None);
        }
        let saved:Value=serde_json::from_slice(&read_metadata(&receipt)?)?;
        ensure!(saved["fingerprint"].as_str()==Some(fingerprint(before).as_str()),"The existing runtime record is outdated. Validate or repair the instance before changing its mods.");
        let game=self.store.game(&before.id)?;
        let rows=saved["files"].as_array().context("Runtime integrity record damaged")?;
        if editable_pack {
            let mods = safe_join(&game, "mods")?;
            let relative_mods = mods.strip_prefix(&self.store.root)?;
            let runtime_rows: Vec<_> = rows.iter().filter(|row| !is_mod_pin(row, relative_mods)).collect();
            return Ok(Some((receipt, serde_json::to_vec_pretty(&json!({
                "fingerprint": fingerprint(after), "files": runtime_rows
            }))?)));
        }
        let mod_path=|name:&str|safe_join(&game.join("mods"),name);
        let old_paths:BTreeSet<_>=before.mods.iter().filter(|m|m.enabled&&m.kind=="mod").map(|m|mod_path(&m.filename)).collect::<Result<_>>()?;
        let mut records=Vec::new();let mut old_mod_pins=BTreeMap::new();
        for row in rows {
            let path=safe_join(&self.store.root,row["path"].as_str().context("Managed path missing")?)?;
            let pin=row["sha256"].as_str().context("Managed checksum missing")?;
            if old_paths.contains(&path){old_mod_pins.insert(path,pin.to_string());continue;}
            // Preserve the installed component hash; the normal launch verifier still checks it.
            records.push(row.clone());
        }
        for m in after.mods.iter().filter(|m|m.enabled&&m.kind=="mod") {
            let path=mod_path(&m.filename)?;
            ensure!(fs::symlink_metadata(&path)?.is_file()&&!fs::symlink_metadata(&path)?.file_type().is_symlink(),"Managed mod must remain a regular file");
            verify(&path,&m.hashes)?;
            if before.mods.iter().any(|old|old.enabled&&old.kind==m.kind&&old.filename==m.filename&&old.project_id==m.project_id&&old.version_id==m.version_id&&old.hashes==m.hashes) {
                let pin=old_mod_pins.get(&path).context("Existing mod has no integrity proof; repair the instance")?;
                verify(&path,&BTreeMap::from([("sha256".into(),pin.clone())]))
                    .with_context(||format!("Unchanged mod needs repair: {}",m.filename))?;
            }
            records.push(json!({"path":path.strip_prefix(&self.store.root)?.to_string_lossy().replace('\\',"/"),"sha256":crate::safe_archive::sha256(&path)?}));
        }
        Ok(Some((receipt,serde_json::to_vec_pretty(&json!({"fingerprint":fingerprint(after),"files":records}))?)))
    }

    pub(crate) fn commit_mod_state(&self,before:&Instance,after:&Instance)->Result<()> {
        // Complete all checksum checks before changing either persisted record.
        let update=self.mod_integrity_record(before,after)?;
        self.store.put_instance(after)?;
        if let Some((path,bytes))=update {
            if let Err(error)=atomic_write(&path,&bytes) {
                self.store.put_instance(before).context("Could not restore mod metadata after integrity-write failure")?;
                return Err(error.context("Mod integrity update failed; existing proof was kept"));
            }
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::{test_instance,InstalledMod};
    use std::sync::Arc;
    struct Fixture { _root:tempfile::TempDir, app:Arc<Launcher>, before:Instance, game:PathBuf, receipt:PathBuf }
    fn pin(path:&std::path::Path)->String {crate::safe_archive::sha256(path).unwrap()}
    fn row(app:&Launcher,path:&std::path::Path)->Value {json!({"path":path.strip_prefix(&app.store.root).unwrap().to_string_lossy().replace('\\',"/"),"sha256":pin(path)})}
    fn mod_record(name:&str,path:&std::path::Path)->InstalledMod {InstalledMod{project_id:name.into(),version_id:"release1".into(),name:name.into(),version:"1.0.0".into(),filename:format!("{name}.jar"),enabled:true,kind:"mod".into(),hashes:BTreeMap::from([("sha256".into(),pin(path))]),url:String::new(),published:String::new()}}
    fn fixture()->Fixture {
        let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();let mut before=test_instance();before.status="ready".into();app.store.put_instance(&before).unwrap();let game=app.store.game(&before.id).unwrap();fs::create_dir_all(game.join("mods")).unwrap();fs::create_dir_all(game.join("saves/world")).unwrap();fs::write(game.join("saves/world/level.dat"),b"KEEP WORLD").unwrap();
        fs::write(game.join("launch.json"),b"UNCHANGED RUNTIME").unwrap();fs::write(game.join("library.jar"),b"PINNED LIBRARY").unwrap();fs::write(game.join("mods/existing.jar"),b"ORIGINAL MOD").unwrap();before.mods.push(mod_record("existing",&game.join("mods/existing.jar")));app.store.put_instance(&before).unwrap();
        let receipt=app.store.instance_dir(&before.id).unwrap().join("runtime-integrity.json");let files=vec![row(&app,&game.join("launch.json")),row(&app,&game.join("library.jar")),row(&app,&game.join("mods/existing.jar"))];atomic_write(&receipt,&serde_json::to_vec(&json!({"fingerprint":fingerprint(&before),"files":files})).unwrap()).unwrap();Fixture{_root:root,app,before,game,receipt}
    }
    fn add(f:&Fixture)->Instance {let mut after=f.before.clone();let path=f.game.join("mods/added.jar");fs::write(&path,b"REVIEWED MOD").unwrap();after.mods.push(mod_record("added",&path));after}
    fn proof(f:&Fixture)->Value {serde_json::from_slice(&fs::read(&f.receipt).unwrap()).unwrap()}
    fn verify_saved_rows(f:&Fixture)->Result<()> {let receipt=proof(f);for row in receipt["files"].as_array().unwrap(){verify(&safe_join(&f.app.store.root,row["path"].as_str().unwrap())?,&BTreeMap::from([("sha256".into(),row["sha256"].as_str().unwrap().into())]))?;}Ok(())}
    #[test] fn reviewed_install_refreshes_fingerprint_and_preserves_runtime_pins(){let f=fixture();let original=proof(&f);let after=add(&f);f.app.commit_mod_state(&f.before,&after).unwrap();let next=proof(&f);assert_eq!(next["fingerprint"],fingerprint(&after));assert_eq!(next["files"][0],original["files"][0]);assert_eq!(next["files"][1],original["files"][1]);assert_eq!(next["files"].as_array().unwrap().len(),4);verify_saved_rows(&f).unwrap();assert_eq!(f.app.store.instance(&after.id).unwrap().mods.len(),2);assert_eq!(fs::read(f.game.join("saves/world/level.dat")).unwrap(),b"KEEP WORLD");}
    #[test] fn modified_runtime_is_never_rebaselined_by_a_mod_install(){let f=fixture();let original=proof(&f);let after=add(&f);fs::write(f.game.join("library.jar"),b"ALTERED LIBRARY").unwrap();f.app.commit_mod_state(&f.before,&after).unwrap();assert_eq!(proof(&f)["files"][1],original["files"][1]);assert!(verify_saved_rows(&f).is_err());}
    #[test] fn modified_unrelated_mod_refuses_the_change(){let f=fixture();let old=fs::read(&f.receipt).unwrap();let after=add(&f);fs::write(f.game.join("mods/existing.jar"),b"ALTERED MOD").unwrap();assert!(f.app.commit_mod_state(&f.before,&after).is_err());assert_eq!(fs::read(&f.receipt).unwrap(),old);assert_eq!(f.app.store.instance(&after.id).unwrap().mods.len(),1);}
    #[test] fn wrong_new_mod_checksum_refuses_the_change(){let f=fixture();let old=fs::read(&f.receipt).unwrap();let mut after=add(&f);after.mods[1].hashes.insert("sha256".into(),"00".repeat(32));assert!(f.app.commit_mod_state(&f.before,&after).is_err());assert_eq!(fs::read(&f.receipt).unwrap(),old);}
    #[tokio::test] async fn disable_enable_remove_use_the_same_instance_and_refresh_proof(){let f=fixture();let id=f.before.id.clone();let disabled=f.app.mod_action(&id,"existing","disable").await.unwrap();assert_eq!(proof(&f)["fingerprint"],fingerprint(&disabled));assert_eq!(proof(&f)["files"].as_array().unwrap().len(),2);assert!(f.game.join("mods/existing.jar.disabled").exists());let enabled=f.app.mod_action(&id,"existing","enable").await.unwrap();assert_eq!(proof(&f)["fingerprint"],fingerprint(&enabled));verify_saved_rows(&f).unwrap();let removed=f.app.mod_action(&id,"existing","remove").await.unwrap();assert_eq!(proof(&f)["fingerprint"],fingerprint(&removed));assert_eq!(proof(&f)["files"].as_array().unwrap().len(),2);assert_eq!(removed.id,id);assert_eq!(fs::read(f.game.join("saves/world/level.dat")).unwrap(),b"KEEP WORLD");}
    #[test] fn resource_pack_change_updates_fingerprint_without_repinning_runtime(){let f=fixture();let old=proof(&f);let mut after=f.before.clone();let mut pack=after.mods[0].clone();pack.kind="resourcepack".into();pack.project_id="pack".into();pack.filename="pack.zip".into();after.mods.push(pack);f.app.commit_mod_state(&f.before,&after).unwrap();assert_eq!(proof(&f)["fingerprint"],fingerprint(&after));assert_eq!(proof(&f)["files"],old["files"]);}
    #[test] fn outdated_existing_proof_requires_validation(){let f=fixture();let mut invalid=proof(&f);invalid["fingerprint"]=json!("outdated");atomic_write(&f.receipt,&serde_json::to_vec(&invalid).unwrap()).unwrap();assert!(f.app.commit_mod_state(&f.before,&add(&f)).is_err());assert_eq!(proof(&f),invalid);}
    #[test] fn mod_commit_cannot_change_minecraft_or_loader(){let f=fixture();let mut after=add(&f);after.minecraft="different".into();assert!(f.app.commit_mod_state(&f.before,&after).is_err());}
    #[test] fn installation_staging_does_not_touch_the_previous_receipt_or_become_ready(){let f=fixture();let old=fs::read(&f.receipt).unwrap();let mut before=f.before.clone();before.status="installing".into();f.app.store.put_instance(&before).unwrap();let mut after=add(&f);after.status="installing".into();f.app.commit_mod_state(&before,&after).unwrap();assert_eq!(fs::read(&f.receipt).unwrap(),old);assert_eq!(f.app.store.instance(&after.id).unwrap().status,"installing");}
    #[test] fn uninstalled_instance_does_not_acquire_an_integrity_seal(){let f=fixture();fs::remove_file(&f.receipt).unwrap();let after=add(&f);f.app.commit_mod_state(&f.before,&after).unwrap();assert!(!f.receipt.exists());}
    #[cfg(windows)] #[test] fn failed_atomic_receipt_write_restores_metadata_and_keeps_old_proof(){use std::os::windows::fs::OpenOptionsExt;let f=fixture();let old=fs::read(&f.receipt).unwrap();let after=add(&f);let locked=fs::OpenOptions::new().read(true).share_mode(3).open(&f.receipt).unwrap();assert!(f.app.commit_mod_state(&f.before,&after).is_err());assert_eq!(f.app.store.instance(&after.id).unwrap().mods.len(),1);assert_eq!(fs::read(&f.receipt).unwrap(),old);drop(locked);}
}
