use crate::{model::*, security::*, storage::size, Launcher};
use anyhow::{ensure, Context, Result};
use serde_json::{json, Value};
use std::{
    fs,
    io::{Read, Write},
    path::{Path, PathBuf},
    time::UNIX_EPOCH,
};

fn write_zip(path: &Path, roots: &[(PathBuf, String)], extras: &[(String, Vec<u8>)]) -> Result<()> {
    crate::tasks::stage("Scanning files for the backup archive")?;
    let mut files = Vec::new();
    for (root, prefix) in roots {
        if !root.exists() {
            continue;
        }
        for entry in walkdir::WalkDir::new(root).follow_links(false) {
            let entry = entry?;
            ensure!(
                !entry.file_type().is_symlink(),
                "Backups cannot include symbolic links"
            );
            if entry.file_type().is_file() {
                let rel = entry
                    .path()
                    .strip_prefix(root)?
                    .to_string_lossy()
                    .replace('\\', "/");
                let name = if rel.is_empty() {
                    prefix.clone()
                } else {
                    format!("{prefix}/{rel}")
                };
                safe_relative(&name)?;
                files.push((entry.path().to_path_buf(), name));
            }
        }
    }
    fs::create_dir_all(path.parent().context("Missing destination directory")?)?;
    let tmp = path.with_extension(format!("{}.tmp", uuid::Uuid::new_v4()));
    let result = (|| -> Result<()> {
        let mut zip = zip::ZipWriter::new(fs::File::create(&tmp)?);
        let options = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated);
        for (n, (file, name)) in files.iter().enumerate() {
            crate::tasks::progress(
                "Writing world and configuration files",
                n as u64,
                files.len() as u64,
                "files",
            )?;
            zip.start_file(name, options)?;
            let mut source = fs::File::open(file)?;
            let mut buffer = [0u8; 65536];
            loop {
                crate::tasks::check()?;
                let length = source.read(&mut buffer)?;
                if length == 0 {
                    break;
                }
                zip.write_all(&buffer[..length])?;
            }
        }
        for (name, bytes) in extras {
            safe_relative(name)?;
            zip.start_file(name, options)?;
            zip.write_all(bytes)?;
        }
        zip.finish()?.sync_all()?;
        crate::tasks::stage("Verifying every entry in the completed backup")?;
        let mut verify = zip::ZipArchive::new(fs::File::open(&tmp)?)?;
        for n in 0..verify.len() {
            crate::tasks::check()?;
            let mut file = verify.by_index(n)?;
            std::io::copy(&mut file, &mut std::io::sink())?;
        }
        drop(verify);
        crate::tasks::commit("Committing the verified backup archive")?;
        replace_file(&tmp, path)?;
        Ok(())
    })();
    if result.is_err() {
        let _ = fs::remove_file(tmp);
    }
    result
}
fn modified(path: &Path) -> u64 {
    fs::metadata(path)
        .and_then(|m| m.modified())
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|t| t.as_secs())
        .unwrap_or(0)
}
impl Launcher {
    pub fn files(&self, id: &str, kind: &str) -> Result<Value> {
        self.store.instance(id)?;
        let folder = match kind {
            "worlds" => "saves",
            "screenshots" => "screenshots",
            "resourcepack" => "resourcepacks",
            "shader" => "shaderpacks",
            _ => anyhow::bail!("Unknown file category"),
        };
        let root = self.store.game(id)?.join(folder);
        let mut rows = Vec::new();
        if root.exists() {
            for e in fs::read_dir(&root)? {
                let e = e?;
                if e.file_type()?.is_symlink() {
                    continue;
                }
                let p = e.path();
                let name = e.file_name().to_string_lossy().into_owned();
                safe_relative(&name)?;
                if kind == "worlds" && !p.is_dir() {
                    continue;
                }
                if kind == "screenshots" && !name.to_lowercase().ends_with(".png") {
                    continue;
                }
                rows.push(json!({"name":name,"path":p,"size":if p.is_dir(){size(&p)}else{e.metadata()?.len()},"modified":modified(&p),"thumbnail":if kind=="worlds"&&p.join("icon.png").is_file(){Some(p.join("icon.png"))}else if kind=="screenshots"{Some(p.clone())}else{None}}));
            }
        }
        rows.sort_by_key(|v| std::cmp::Reverse(v["modified"].as_u64().unwrap_or(0)));
        Ok(json!(rows))
    }
    pub fn backup_inner(&self, id: &str, world: Option<&str>) -> Result<String> {
        self.ensure_stopped(id)?;
        let i = self.store.instance(id)?;
        let game = self.store.game(id)?;
        let (root, prefix) = if let Some(name) = world {
            let p = safe_join(&game.join("saves"), name)?;
            ensure!(p.is_dir(), "World folder does not exist");
            (p, format!("saves/{name}"))
        } else {
            (game.join("saves"), "saves".into())
        };
        ensure!(
            root.exists() && size(&root) > 0,
            "There are no worlds to back up"
        );
        let dir = self.store.root.join("backups").join(id);
        let name = format!("worlds-{}-{}.zip", now(), uuid::Uuid::new_v4());
        write_zip(
            &dir.join(&name),
            &[(root, prefix)],
            &[(
                "backup-info.json".into(),
                serde_json::to_vec(
                    &json!({"instance_id":id,"instance_name":i.name,"minecraft":i.minecraft,"created_at":now(),"world":world}),
                )?,
            )],
        )?;
        self.retention(&dir, "worlds-")?;
        self.notice("World backup saved");
        self.changed();
        Ok(name)
    }
    pub fn snapshot_inner(&self, i: &Instance, label: &str) -> Result<String> {
        self.ensure_stopped(&i.id)?;
        let game = self.store.game(&i.id)?;
        let dir = self.store.root.join("backups").join(&i.id);
        let name = format!("snapshot-{}-{}.zip", now(), uuid::Uuid::new_v4());
        let roots = vec![
            (game.join("mods"), "mods".into()),
            (game.join("config"), "config".into()),
            (game.join("defaultconfigs"), "defaultconfigs".into()),
            (game.join("kubejs"), "kubejs".into()),
            (game.join("scripts"), "scripts".into()),
            (game.join("options.txt"), "options.txt".into()),
            (game.join("launch.json"), "launch.json".into()),
            (
                game.join("spudzware-pack.json"),
                "spudzware-pack.json".into(),
            ),
            (game.join("resourcepacks"), "resourcepacks".into()),
            (game.join("shaderpacks"), "shaderpacks".into()),
            (game.join("safe-mode.json"), "safe-mode.json".into()),
        ];
        write_zip(
            &dir.join(&name),
            &roots,
            &[
                ("instance.json".into(), serde_json::to_vec_pretty(i)?),
                (
                    "snapshot-info.json".into(),
                    serde_json::to_vec(&json!({"label":label,"created_at":now()}))?,
                ),
            ],
        )?;
        self.retention(&dir, "snapshot-")?;
        Ok(name)
    }
    fn retention(&self, dir: &Path, prefix: &str) -> Result<()> {
        let max = self.store.settings()?.backup_retention;
        let mut files: Vec<_> = fs::read_dir(dir)?
            .filter_map(|e| e.ok())
            .filter(|e| {
                e.file_name().to_string_lossy().starts_with(prefix)
                    && e.path().extension().and_then(|x| x.to_str()) == Some("zip")
            })
            .collect();
        files.sort_by_key(|e| std::cmp::Reverse(modified(&e.path())));
        for e in files.into_iter().skip(max) {
            fs::remove_file(e.path())?;
        }
        Ok(())
    }
    pub fn backups(&self, id: &str) -> Result<Value> {
        self.store.instance(id)?;
        let root = self.store.root.join("backups").join(id);
        let mut out = Vec::new();
        if root.exists() {
            for e in fs::read_dir(root)? {
                let e = e?;
                let name = e.file_name().to_string_lossy().into_owned();
                if !name.ends_with(".zip") {
                    continue;
                }
                let snapshot = name.starts_with("snapshot-");
                let mut label = if snapshot {
                    "Configuration snapshot"
                } else {
                    "World backup"
                }
                .to_string();
                if snapshot {
                    if let Ok(mut z) = zip::ZipArchive::new(fs::File::open(e.path())?) {
                        if let Ok(f) = z.by_name("snapshot-info.json") {
                            if f.size() < 1024 * 1024 {
                                if let Ok(v) = serde_json::from_reader::<_, Value>(f) {
                                    label = v["label"].as_str().unwrap_or(&label).into();
                                }
                            }
                        }
                    }
                }
                out.push(json!({"name":name,"label":label,"kind":if snapshot{"snapshot"}else{"worlds"},"size":e.metadata()?.len(),"created_at":modified(&e.path())}));
            }
        }
        out.sort_by_key(|v| std::cmp::Reverse(v["created_at"].as_u64().unwrap_or(0)));
        Ok(json!(out))
    }
    pub fn restore_snapshot_inner(&self, id: &str, name: &str) -> Result<Instance> {
        self.ensure_stopped(id)?;
        ensure!(
            name.starts_with("snapshot-") && name.ends_with(".zip") && !name.contains('/'),
            "Choose a configuration snapshot"
        );
        let archive = safe_join(&self.store.root.join("backups").join(id), name)?;
        let stage = self
            .store
            .root
            .join("downloads")
            .join(format!("restore-{}", uuid::Uuid::new_v4()));
        extract_zip(&archive, &stage)?;
        let mut restored: Instance =
            serde_json::from_slice(&fs::read(stage.join("instance.json"))?)?;
        let current = self.store.instance(id)?;
        ensure!(
            restored.id == id
                && restored.minecraft == current.minecraft
                && restored.loader == current.loader
                && (restored.loader_version == current.loader_version || {
                    let saved: Option<crate::pack_workflow::PackRecord> =
                        read_metadata(&stage.join("spudzware-pack.json"))
                            .ok()
                            .and_then(|b| serde_json::from_slice(&b).ok());
                    saved
                        .map(|p| {
                            p.minecraft == restored.minecraft
                                && p.loader == restored.loader
                                && p.loader_version == restored.loader_version
                                && p.launch_sha256
                                    .as_ref()
                                    .map(|hash| {
                                        crate::safe_archive::sha256(&stage.join("launch.json"))
                                            .map(|h| h == *hash)
                                            .unwrap_or(false)
                                    })
                                    .unwrap_or(false)
                        })
                        .unwrap_or(false)
                }),
            "Snapshot belongs to a different instance or installation profile"
        );
        restored.playtime_seconds = current.playtime_seconds;
        restored.sessions = current.sessions;
        restored.last_played = current.last_played;
        restored.status = current.status;
        let safe_state = stage.join("safe-mode.json");
        if safe_state.exists() {
            let names: Vec<String> = serde_json::from_slice(&fs::read(&safe_state)?)?;
            for name in names {
                safe_relative(&name)?;
                ensure!(
                    !name.contains('/') && name.ends_with(".jar"),
                    "Invalid safe-mode filename in snapshot"
                );
            }
        }
        let game = self.store.game(id)?;
        let old = stage.join("previous");
        ensure!(
            !old.exists(),
            "Snapshot contains a reserved recovery directory"
        );
        fs::create_dir_all(&old)?;
        let mut swapped = Vec::new();
        let result = (|| -> Result<()> {
            for folder in [
                "mods",
                "config",
                "defaultconfigs",
                "kubejs",
                "scripts",
                "options.txt",
                "launch.json",
                "spudzware-pack.json",
                "resourcepacks",
                "shaderpacks",
                "safe-mode.json",
            ] {
                let destination = game.join(folder);
                let saved = old.join(folder);
                if destination.exists() {
                    fs::rename(&destination, &saved)?;
                }
                swapped.push(folder);
                let staged = stage.join(folder);
                if staged.exists() {
                    fs::rename(staged, &destination)?;
                } else if ![
                    "safe-mode.json",
                    "options.txt",
                    "launch.json",
                    "spudzware-pack.json",
                ]
                .contains(&folder)
                {
                    fs::create_dir_all(&destination)?;
                }
            }
            self.store.put_instance(&restored)?;
            Ok(())
        })();
        if let Err(error) = result {
            for folder in swapped.into_iter().rev() {
                if [
                    "safe-mode.json",
                    "options.txt",
                    "launch.json",
                    "spudzware-pack.json",
                ]
                .contains(&folder)
                {
                    let _ = fs::remove_file(game.join(folder));
                } else {
                    let _ = fs::remove_dir_all(game.join(folder));
                }
                if old.join(folder).exists() {
                    let _ = fs::rename(old.join(folder), game.join(folder));
                }
            }
            let _ = fs::remove_dir_all(stage);
            return Err(error.context("Snapshot restoration was rolled back"));
        }
        fs::remove_dir_all(stage)?;
        self.changed();
        Ok(restored)
    }
    pub fn restore_worlds_inner(&self, id: &str, name: &str) -> Result<()> {
        self.ensure_stopped(id)?;
        ensure!(
            name.starts_with("worlds-") && name.ends_with(".zip") && !name.contains('/'),
            "Choose a world backup"
        );
        let archive = safe_join(&self.store.root.join("backups").join(id), name)?;
        let stage = self
            .store
            .root
            .join("downloads")
            .join(format!("world-restore-{}", uuid::Uuid::new_v4()));
        extract_zip(&archive, &stage)?;
        let source = stage.join("saves");
        ensure!(source.is_dir(), "Backup has no world folders");
        let saves = self.store.game(id)?.join("saves");
        if saves.exists() && size(&saves) > 0 {
            self.backup_inner(id, None)?;
        }
        let old = stage.join("old");
        fs::create_dir_all(&old)?;
        let mut swapped = Vec::new();
        let result = (|| -> Result<()> {
            fs::create_dir_all(&saves)?;
            for e in fs::read_dir(&source)? {
                let e = e?;
                ensure!(e.file_type()?.is_dir(), "Unexpected file in world backup");
                let name = e.file_name().to_string_lossy().into_owned();
                let dest = safe_join(&saves, &name)?;
                if dest.exists() {
                    fs::rename(&dest, old.join(&name))?;
                }
                if let Err(error) = fs::rename(e.path(), &dest) {
                    if old.join(&name).exists() {
                        let _ = fs::rename(old.join(&name), &dest);
                    }
                    return Err(error.into());
                }
                swapped.push(name);
            }
            Ok(())
        })();
        if let Err(error) = result {
            for n in swapped {
                let _ = fs::remove_dir_all(saves.join(&n));
                if old.join(&n).exists() {
                    let _ = fs::rename(old.join(&n), saves.join(&n));
                }
            }
            let _ = fs::remove_dir_all(stage);
            return Err(error);
        }
        fs::remove_dir_all(stage)?;
        self.changed();
        Ok(())
    }
    pub fn world_action_inner(
        &self,
        id: &str,
        name: &str,
        action: &str,
        destination: Option<&Path>,
    ) -> Result<Value> {
        self.ensure_stopped(id)?;
        let world = safe_join(&self.store.game(id)?.join("saves"), name)?;
        ensure!(world.is_dir(), "World was not found");
        match action {
            "backup" => Ok(json!(self.backup_inner(id, Some(name))?)),
            "duplicate" => {
                let copy = world.with_file_name(format!(
                    "{name}-copy-{}",
                    uuid::Uuid::new_v4().to_string().split('-').next().unwrap()
                ));
                copy_tree(&world, &copy)?;
                self.changed();
                Ok(json!(copy))
            }
            "delete" => {
                self.backup_inner(id, Some(name))?;
                fs::remove_dir_all(world)?;
                self.changed();
                Ok(Value::Null)
            }
            "export" => {
                let dest = destination.context("Choose an export location")?;
                ensure!(!dest.exists(), "Choose a new filename for this export");
                write_zip(dest, &[(world, name.into())], &[])?;
                Ok(json!(dest))
            }
            _ => anyhow::bail!("Unknown world action"),
        }
    }
    pub fn duplicate_inner(&self, id: &str, worlds: bool) -> Result<Instance> {
        crate::tasks::stage("Checking the source instance before duplication")?;
        self.ensure_stopped(id)?;
        let mut i = self.store.instance(id)?;
        let original = self.store.game(id)?;
        let new_id = uuid::Uuid::new_v4().to_string();
        let target = self
            .store
            .root
            .join("downloads")
            .join(format!("duplicate-stage-{new_id}"));
        struct Cleanup(PathBuf);
        impl Drop for Cleanup {
            fn drop(&mut self) {
                let _ = fs::remove_dir_all(&self.0);
            }
        }
        let _cleanup = Cleanup(target.clone());
        for folder in [
            "mods",
            "config",
            "resourcepacks",
            "shaderpacks",
            "screenshots",
            "natives",
        ] {
            crate::tasks::stage(&format!("Copying instance {folder}"))?;
            copy_tree(&original.join(folder), &target.join(folder))?;
        }
        if worlds {
            crate::tasks::stage("Copying world folders")?;
            copy_tree(&original.join("saves"), &target.join("saves"))?;
        }
        fs::create_dir_all(&target)?;
        if original.join("launch.json").exists() {
            fs::copy(original.join("launch.json"), target.join("launch.json"))?;
        }
        i.id = new_id.clone();
        i.name = format!("{} (copy)", i.name);
        i.created_at = now();
        i.last_played = None;
        i.playtime_seconds = 0;
        i.sessions = 0;
        i.favorite = false;
        i.background = None;
        crate::tasks::commit("Committing the duplicated instance and its metadata")?;
        let destination = self.store.game(&new_id)?;
        fs::create_dir_all(destination.parent().context("Missing instance directory")?)?;
        fs::rename(&target, &destination)?;
        if let Err(e) = self.store.put_instance(&i) {
            let _ = fs::remove_dir_all(destination.parent().context("Missing instance directory")?);
            return Err(e);
        }
        self.changed();
        Ok(i)
    }
    pub fn delete_instance_inner(&self, id: &str) -> Result<()> {
        self.ensure_stopped(id)?;
        let path = self.store.instance_dir(id)?;
        self.store.instance(id)?;
        let recovery = self
            .store
            .root
            .join("backups")
            .join(format!("deleted-{id}-{}", now()));
        fs::rename(&path, &recovery)?;
        if let Err(error) = self.store.remove_instance(id) {
            fs::rename(&recovery, &path)
                .context("Instance metadata removal failed and its files could not be restored")?;
            return Err(error.context("Instance removal failed; its files were restored"));
        }
        self.changed();
        Ok(())
    }
    pub fn screenshot_action(
        &self,
        id: &str,
        name: &str,
        action: &str,
        destination: Option<&Path>,
    ) -> Result<Value> {
        self.store.instance(id)?;
        ensure!(
            name.to_lowercase().ends_with(".png"),
            "Choose a PNG screenshot"
        );
        let path = safe_join(&self.store.game(id)?.join("screenshots"), name)?;
        ensure!(path.is_file(), "Screenshot not found");
        match action {
            "save" => {
                let dest = destination.context("Choose a save location")?;
                ensure!(!dest.exists(), "Choose a new filename");
                fs::copy(path, dest)?;
                Ok(Value::Null)
            }
            "delete" => {
                self.ensure_stopped(id)?;
                let dir = self
                    .store
                    .root
                    .join("backups")
                    .join(id)
                    .join("deleted-screenshots");
                fs::create_dir_all(&dir)?;
                fs::rename(&path, dir.join(format!("{}-{name}", now())))?;
                let mut i = self.store.instance(id)?;
                if i.background.as_deref() == Some(name) {
                    i.background = None;
                    self.store.put_instance(&i)?;
                }
                self.changed();
                Ok(Value::Null)
            }
            "background" => {
                let mut i = self.store.instance(id)?;
                i.background = Some(name.into());
                self.store.put_instance(&i)?;
                self.changed();
                Ok(json!(i))
            }
            _ => anyhow::bail!("Unknown screenshot action"),
        }
    }
    pub fn diagnose(&self, id: &str) -> Result<Value> {
        let game = self.store.game(id)?;
        let mut text = self.read_log(id)?;
        text.push_str(&crate::diagnostics::tail(
            &game.join("logs/latest.log"),
            256 * 1024,
        )?);
        if let Ok(entries) = fs::read_dir(game.join("crash-reports")) {
            let mut reports: Vec<_> = entries
                .filter_map(|e| e.ok())
                .filter(|e| {
                    e.file_type().map(|t| t.is_file()).unwrap_or(false)
                        && e.path().extension().map(|e| e == "txt").unwrap_or(false)
                })
                .collect();
            reports.sort_by_key(|e| std::cmp::Reverse(modified(&e.path())));
            for report in reports.into_iter().take(2) {
                text.push_str(&crate::diagnostics::tail(&report.path(), 256 * 1024)?);
            }
        }
        let mut findings = Vec::new();
        for(pattern,title,detail,confidence)in[("OutOfMemoryError","Java ran out of memory","Review RAM allocation and the mod list. Keep memory available for the operating system.","Likely"),("UnsupportedClassVersionError","Wrong Java version","Choose the Java major version required by the instance.","Likely"),("ModResolutionException","A mod dependency could not be resolved","Open Mods and review the compatibility checks.","Likely"),("duplicate","Possible duplicate mod","Inspect the mod IDs and filenames before removing anything.","Possible"),("GLFW error","Graphics initialization failed","Check the GPU driver and whether another display or VR application is interfering.","Likely"),("ZipException","Unreadable archive","Repair Minecraft or reinstall the named mod from its provider.","Likely"),("NoClassDefFoundError","A Java class is missing","Repair the installation and inspect dependency errors in the log.","Possible")]{if text.contains(pattern){findings.push(json!({"title":title,"detail":detail,"confidence":confidence}));}}
        for (pattern,title,detail) in [("MixinApplyError","A mod could not apply its game patch","Check the named mod's Minecraft and loader version. Review recent updates and restore a configuration snapshot if needed."),("Invalid session","Minecraft sign-in expired","Reconnect your Microsoft account in Accounts, then retry. Do not delete the instance."),("No space left on device","Storage is full","Free space on the instance drive, then repair the interrupted installation. Preserve saves and mods."),("There is insufficient memory for the Java Runtime Environment","Java could not reserve memory","Lower the instance memory allocation or close other apps before retrying.")] {
            if text.contains(pattern) {findings.push(json!({"title":title,"detail":detail,"confidence":"Likely"}));}
        }
        for finding in &mut findings {
            let evidence=text.lines().filter(|line| ["Exception","Error","Invalid session","No space left","insufficient memory"].iter().any(|p|line.contains(p))).take(2).map(|line|line.chars().take(220).collect::<String>()).collect::<Vec<_>>().join("\n");
            finding["evidence"]=json!(redact(&evidence,&[]));
        }
        if findings.is_empty() {
            findings.push(json!({"title":"No recognized crash pattern","detail":"Read the recent log and mod compatibility report. Exit codes alone do not identify a cause.","confidence":"Unknown"}));
        }
        Ok(json!(findings))
    }
    pub fn read_log(&self, id: &str) -> Result<String> {
        self.store.instance(id)?;
        let game = self.store.game(id)?;
        let latest = game.join("logs/spudzware-console.log");
        let path = if latest.exists() {
            latest
        } else {
            game.join("logs/latest.log")
        };
        if !path.exists() {
            return Ok(String::new());
        }
        let mut f = fs::File::open(path)?;
        use std::io::{Seek, SeekFrom};
        let length = f.metadata()?.len();
        f.seek(SeekFrom::Start(length.saturating_sub(1024 * 1024)))?;
        let mut bytes = Vec::new();
        f.read_to_end(&mut bytes)?;
        Ok(redact(&String::from_utf8_lossy(&bytes), &[]))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn crash_guidance_uses_observed_evidence_and_preserves_instance() {
        let directory=tempfile::tempdir().unwrap();
        let app=Launcher::new(directory.path().into()).unwrap();
        let instance=test_instance();app.store.put_instance(&instance).unwrap();
        let game=app.store.game(&instance.id).unwrap();fs::create_dir_all(game.join("logs")).unwrap();
        fs::write(game.join("logs/latest.log"),"MixinApplyError: example mod\nInvalid session\n").unwrap();
        let findings=app.diagnose(&instance.id).unwrap();
        let rows=findings.as_array().unwrap();
        assert!(rows.iter().any(|row|row["title"]=="A mod could not apply its game patch" && row["evidence"].as_str().unwrap().contains("MixinApplyError")));
        assert!(rows.iter().any(|row|row["title"]=="Minecraft sign-in expired"));
        assert_eq!(app.store.instance(&instance.id).unwrap().name,instance.name);
    }

    #[tokio::test]
    async fn restoring_snapshot_restores_safe_mode_state_and_files() {
        let directory = tempfile::tempdir().unwrap();
        let app = Launcher::new(directory.path().into()).unwrap();
        let instance = test_instance();
        app.store.put_instance(&instance).unwrap();
        let game = app.store.game(&instance.id).unwrap();
        fs::create_dir_all(game.join("mods")).unwrap();
        fs::write(game.join("mods/test.jar"), b"original mod bytes").unwrap();
        let before = app.snapshot_inner(&instance, "Before safe mode").unwrap();
        app.safe_mode(&instance.id, false).await.unwrap();
        let during = app
            .snapshot_inner(
                &app.store.instance(&instance.id).unwrap(),
                "During safe mode",
            )
            .unwrap();
        app.restore_snapshot_inner(&instance.id, &before).unwrap();
        assert!(!game.join("safe-mode.json").exists());
        assert_eq!(
            fs::read(game.join("mods/test.jar")).unwrap(),
            b"original mod bytes"
        );
        app.restore_snapshot_inner(&instance.id, &during).unwrap();
        assert!(game.join("safe-mode.json").is_file());
        assert!(!game.join("mods/test.jar").exists());
        app.safe_mode(&instance.id, true).await.unwrap();
        assert_eq!(
            fs::read(game.join("mods/test.jar")).unwrap(),
            b"original mod bytes"
        );
    }
    #[tokio::test]
    async fn invalid_safe_mode_record_cannot_mutate_installed_files() {
        let directory = tempfile::tempdir().unwrap();
        let app = Launcher::new(directory.path().into()).unwrap();
        let instance = test_instance();
        app.store.put_instance(&instance).unwrap();
        let game = app.store.game(&instance.id).unwrap();
        fs::create_dir_all(game.join("mods")).unwrap();
        fs::write(game.join("mods/test.jar"), b"keep these bytes").unwrap();
        fs::write(game.join("safe-mode.json"), b"[]").unwrap();
        let name = "snapshot-invalid.zip";
        write_zip(
            &app.store.root.join("backups").join(&instance.id).join(name),
            &[],
            &[
                (
                    "instance.json".into(),
                    serde_json::to_vec(&instance).unwrap(),
                ),
                ("safe-mode.json".into(), br#"["../outside.jar"]"#.to_vec()),
            ],
        )
        .unwrap();
        assert!(app.restore_snapshot_inner(&instance.id, name).is_err());
        assert_eq!(
            fs::read(game.join("mods/test.jar")).unwrap(),
            b"keep these bytes"
        );
        assert_eq!(fs::read(game.join("safe-mode.json")).unwrap(), b"[]");
    }
    #[test]
    fn backups_keep_exact_bytes_and_relative_paths() {
        let d = tempfile::tempdir().unwrap();
        let root = d.path().join("source");
        fs::create_dir_all(root.join("region")).unwrap();
        fs::write(root.join("region/a.mca"), b"world-data").unwrap();
        let zip = d.path().join("backup.zip");
        write_zip(&zip, &[(root, "saves/Test World".into())], &[]).unwrap();
        extract_zip(&zip, &d.path().join("out")).unwrap();
        assert_eq!(
            fs::read(d.path().join("out/saves/Test World/region/a.mca")).unwrap(),
            b"world-data"
        );
    }
}
