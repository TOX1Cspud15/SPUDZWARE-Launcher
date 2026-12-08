//! Reviewed instance changes and local runtime integrity. No authentication or provider replacement.
use crate::{
    model::*,
    security::{atomic_write, read_metadata, safe_join, verify},
    Launcher,
};
use anyhow::{ensure, Context, Result};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::{
    collections::BTreeMap,
    fs,
    io::Read,
    path::{Path, PathBuf},
};

pub fn fingerprint(i: &Instance) -> String {
    let value = json!({"id":i.id,"minecraft":i.minecraft,"loader":i.loader,"loader_version":i.loader_version,"vr":i.vr,"mods":i.mods});
    hex::encode(Sha256::digest(value.to_string().as_bytes()))
}
fn sha256(path: &Path) -> Result<String> {
    let mut file = fs::File::open(path)?;
    let mut hash = Sha256::new();
    let mut bytes = [0u8; 65536];
    loop {
        crate::tasks::check()?;
        let count = file.read(&mut bytes)?;
        if count == 0 {
            break;
        }
        hash.update(&bytes[..count]);
    }
    Ok(hex::encode(hash.finalize()))
}
// Only installation extracts these archives. JVM/LWJGL/JNA also use this directory
// for disposable runtime files, so a recursive directory inventory is not a seal.
fn installed_native_paths(archives: &[PathBuf], directory: &Path) -> Result<Vec<PathBuf>> {
    let mut paths = std::collections::BTreeSet::new();
    for archive in archives {
        for entry in crate::safe_archive::inspect(archive)? {
            if !entry.directory && entry.path != "META-INF" && !entry.path.starts_with("META-INF/") {
                paths.insert(safe_join(directory, &entry.path)?);
            }
        }
    }
    Ok(paths.into_iter().collect())
}
#[cfg(test)]
mod native_inventory_tests {
    use super::*;
    use std::io::Write;
    fn archive(root: &Path, names: &[&str]) -> PathBuf {
        let path = root.join("natives.jar");
        let mut zip = zip::ZipWriter::new(fs::File::create(&path).unwrap());
        for name in names {
            zip.start_file(*name, zip::write::SimpleFileOptions::default()).unwrap();
            zip.write_all(b"installed native fixture").unwrap();
        }
        zip.finish().unwrap();
        path
    }
    #[test]
    fn runtime_jna_files_are_never_part_of_the_installed_inventory() {
        let root = tempfile::tempdir().unwrap();
        let directory = root.path().join("natives");
        fs::create_dir_all(directory.join("jna")).unwrap();
        let temp = directory.join("jna/jna1766360255638712723.dll");
        fs::write(&temp, b"runtime temporary library").unwrap();
        let jar = archive(root.path(), &["lwjgl.dll", "nested/native.dll", "META-INF/MANIFEST.MF"]);
        let paths = installed_native_paths(&[jar], &directory).unwrap();
        assert_eq!(paths, vec![directory.join("lwjgl.dll"), directory.join("nested/native.dll")]);
        assert_eq!(fs::read(&temp).unwrap(), b"runtime temporary library");
        fs::remove_file(&temp).unwrap();
        assert!(!paths.contains(&temp));
    }
    #[test]
    fn modern_runtime_extraction_cache_does_not_require_persistent_native_files() {
        let root = tempfile::tempdir().unwrap();
        assert!(installed_native_paths(&[], root.path()).unwrap().is_empty());
    }
    #[test]
    fn a_missing_installed_library_remains_required() {
        let root = tempfile::tempdir().unwrap();
        let jar = archive(root.path(), &["required.dll"]);
        let missing = root.path().join("natives/required.dll");
        assert!(!missing.exists());
        assert_eq!(installed_native_paths(&[jar], &root.path().join("natives")).unwrap(), vec![missing]);
    }
    #[test]
    fn unsafe_archive_paths_are_still_rejected() {
        let root = tempfile::tempdir().unwrap();
        let jar = archive(root.path(), &["../outside.dll"]);
        assert!(installed_native_paths(&[jar], root.path()).is_err());
    }
    #[test]
    fn runtime_inventory_uses_the_selected_native_archive_and_keeps_library_pins() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().join("launcher")).unwrap();
        let instance = crate::model::test_instance();
        app.store.put_instance(&instance).unwrap();
        let game = app.store.game(&instance.id).unwrap();
        fs::create_dir_all(&game).unwrap();
        let native = app.store.root.join("downloads/libraries/example/natives.jar");
        fs::create_dir_all(native.parent().unwrap()).unwrap();
        let jar = archive(root.path(), &["required.dll"]);
        fs::copy(jar, &native).unwrap();
        let metadata = json!({"downloads":{"client":{"sha1":"11".repeat(20)}},"libraries":[{"natives":{(crate::minecraft::os()):"selected"},"downloads":{"classifiers":{"selected":{"path":"example/natives.jar","sha1":"22".repeat(20)}}}}]});
        fs::write(game.join("launch.json"), serde_json::to_vec(&metadata).unwrap()).unwrap();
        fs::create_dir_all(game.join("natives/jna")).unwrap();
        fs::write(game.join("natives/jna/runtime.dll.x"), b"disposable").unwrap();
        let files = app.runtime_files(&instance).unwrap();
        assert!(files.iter().any(|(path, _)| path == &game.join("natives/required.dll")));
        assert!(!files.iter().any(|(path, _)| path.starts_with(game.join("natives/jna"))));
        assert!(files.iter().any(|(path, pins)| path == &native && pins.get("sha1") == Some(&"22".repeat(20))));
    }
}
fn apply_fields(current: &Instance, proposed: &Instance) -> Result<Instance> {
    ensure!(current.id == proposed.id, "The instance identity changed");
    let mut next = current.clone();
    next.minecraft = proposed.minecraft.clone();
    next.loader = proposed.loader.clone();
    next.loader_version = proposed.loader_version.clone();
    next.java_major = proposed.java_major;
    next.vr = proposed.vr;
    if fingerprint(current) != fingerprint(&next) {
        next.status = if current.status == "not_installed" {
            "not_installed"
        } else {
            "update_available"
        }
        .into();
    }
    Ok(next)
}
impl Launcher {
    pub async fn create_instance_draft(&self, r: CreateInstance) -> Result<Instance> {
        ensure!(
            !r.name.trim().is_empty()
                && r.name.trim().chars().count() <= 64
                && !r.name.chars().any(char::is_control),
            "Choose an instance name of 1–64 characters"
        );
        self.validate_ram(r.ram_mb)?;
        let metadata = self.metadata(&r.minecraft).await?;
        let loader_version =
            crate::loaders::choose(self, &r.minecraft, &r.loader, r.loader_version.as_deref())
                .await?;
        let i = Instance {
            id: uuid::Uuid::new_v4().to_string(),
            name: r.name.trim().into(),
            minecraft: r.minecraft,
            loader: r.loader,
            loader_version,
            status: "not_installed".into(),
            java_major: metadata["javaVersion"]["majorVersion"]
                .as_u64()
                .unwrap_or(8) as u32,
            ram_mb: r.ram_mb,
            custom_java: None,
            jvm_args: Vec::new(),
            favorite: false,
            vr: r.vr,
            created_at: now(),
            last_played: None,
            playtime_seconds: 0,
            sessions: 0,
            mods: Vec::new(),
            background: None,
        };
        self.store.put_instance(&i)?;
        let mut settings = self.store.settings()?;
        settings.selected_instance = Some(i.id.clone());
        self.store.put_settings(&settings)?;
        self.changed();
        Ok(i)
    }
    pub async fn instance_update_review(&self, p: &Value) -> Result<Value> {
        let id = p["id"].as_str().context("Choose an instance")?;
        let current = self.store.instance(id)?;
        self.ensure_stopped(id)?;
        let mc = p["minecraft"].as_str().unwrap_or(&current.minecraft);
        let loader: Loader =
            serde_json::from_value(p.get("loader").cloned().unwrap_or(json!(current.loader)))?;
        let metadata = self.metadata(mc).await?;
        let requested = p["loader_version"].as_str();
        let resolved = crate::loaders::choose(self, mc, &loader, requested).await?;
        let mut proposed = current.clone();
        proposed.minecraft = mc.into();
        proposed.loader = loader;
        proposed.loader_version = resolved;
        proposed.java_major = metadata["javaVersion"]["majorVersion"]
            .as_u64()
            .unwrap_or(8) as u32;
        let vr_version = if proposed.vr {
            self.provider.versions(crate::vr::VIVECRAFT_PROJECT,Some(mc),Some(proposed.loader.key())).await?
                .into_iter().find(|v|v.version_type=="release"&&v.compatible(&proposed,"mod"))
                .map(|v|json!({"id":v.id,"version":v.version_number})).context("Vivecraft is not available for this Minecraft version and loader. Choose a compatible combination in the VR page.")?
        } else {
            Value::Null
        };
        let known = metadata["downloads"]["client"]["size"]
            .as_u64()
            .unwrap_or(0)
            + metadata["assetIndex"]["totalSize"].as_u64().unwrap_or(0)
            + metadata["libraries"]
                .as_array()
                .into_iter()
                .flatten()
                .map(|v| v["downloads"]["artifact"]["size"].as_u64().unwrap_or(0))
                .sum::<u64>();
        Ok(
            json!({"originalFingerprint":fingerprint(&current),"instance":proposed,"vivecraft":vr_version,
            "platform":"Windows desktop","renderer":if current.vr {"Desktop OpenGL / SteamVR"}else{"Desktop OpenGL"},
            "knownDownloadBytes":known,"estimateComplete":false,"components":["Minecraft client","Minecraft libraries","Assets","Java runtime","Selected loader","Native libraries","Validate installation"],
            "warning":"Worlds, screenshots, mods, resource packs and settings are preserved. Existing mods are checked before Play; changing Minecraft can affect worlds when played."}),
        )
    }
    pub async fn instance_update_apply(&self, p: &Value) -> Result<Instance> {
        let id = p["id"].as_str().context("Choose an instance")?;
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        ensure!(
            !self
                .tasks
                .list()
                .iter()
                .any(|t| t.instance_id.as_deref() == Some(id)
                    && ["running", "cancelling"].contains(&t.status.as_str())
                    && ["instance_install", "instance_retry_validation", "repair_instance", "create_instance", "vr_create", "pack_import", "pack_import_options", "pack_resume", "pack_update"]
                        .contains(&t.action.as_str())),
            "Pause installation before changing its configuration"
        );
        let current = self.store.instance(id)?;
        ensure!(
            p["originalFingerprint"].as_str() == Some(fingerprint(&current).as_str()),
            "The instance changed while you were reviewing. Open the picker again."
        );
        ensure!(
            self.store.settings()?.selected_instance.as_deref() == Some(id),
            "The selected instance changed. Review again."
        );
        let review = self.instance_update_review(p).await?;
        let proposed: Instance = serde_json::from_value(review["instance"].clone())?;
        ensure!(
            self.store.settings()?.selected_instance.as_deref() == Some(id),
            "The selected instance changed while resolving. Review again."
        );
        let next = apply_fields(&self.store.instance(id)?, &proposed)?;
        atomic_write(
            &self.store.instance_dir(id)?.join("runtime-plan.json"),
            &serde_json::to_vec_pretty(&review)?,
        )?;
        self.store.put_instance(&next)?;
        self.changed();
        Ok(next)
    }
    fn runtime_files(&self, i: &Instance) -> Result<Vec<(PathBuf, BTreeMap<String, String>)>> {self.runtime_files_at(i,&self.store.game(&i.id)?)}
    fn runtime_files_at(&self, i: &Instance, game:&Path) -> Result<Vec<(PathBuf, BTreeMap<String, String>)>> {
        let metadata: Value = serde_json::from_slice(&read_metadata(&game.join("launch.json"))?)?;
        let shared = self.store.root.join("downloads");
        let mut native_archives = Vec::new();
        let mut files = vec![(game.join("launch.json"), BTreeMap::new())];
        files.push((
            safe_join(&shared, &format!("versions/{}/client.jar", i.minecraft))?,
            BTreeMap::from([(
                "sha1".into(),
                metadata["downloads"]["client"]["sha1"]
                    .as_str()
                    .context("Client checksum missing")?
                    .into(),
            )]),
        ));
        for lib in metadata["libraries"]
            .as_array()
            .context("Library metadata missing")?
        {
            if let Some((path, _, hashes)) = crate::minecraft::artifact(lib)? {
                files.push((safe_join(&shared.join("libraries"), &path)?, hashes));
            }
            if !crate::minecraft::rules_allow(lib, &BTreeMap::new()) {
                continue;
            }
            if let Some(name) = lib["natives"][crate::minecraft::os()].as_str() {
                let name = name.replace(
                    "${arch}",
                    if cfg!(target_pointer_width = "64") {
                        "64"
                    } else {
                        "32"
                    },
                );
                let native = &lib["downloads"]["classifiers"][name];
                if let Some(path) = native["path"].as_str() {
                    native_archives.push(safe_join(&shared.join("libraries"), path)?);
                    files.push((
                        safe_join(&shared.join("libraries"), path)?,
                        BTreeMap::from([(
                            "sha1".into(),
                            native["sha1"]
                                .as_str()
                                .context("Native checksum missing")?
                                .into(),
                        )]),
                    ));
                }
            }
        }
        if let Some(id) = metadata["assetIndex"]["id"].as_str() {
            let path = safe_join(&shared.join("assets"), &format!("indexes/{id}.json"))?;
            let index: Value = serde_json::from_slice(&read_metadata(&path)?)?;
            files.push((
                path,
                BTreeMap::from([(
                    "sha1".into(),
                    metadata["assetIndex"]["sha1"]
                        .as_str()
                        .context("Asset index checksum missing")?
                        .into(),
                )]),
            ));
            for asset in index["objects"]
                .as_object()
                .context("Asset objects missing")?
                .values()
            {
                let hash = asset["hash"].as_str().context("Asset checksum missing")?;
                ensure!(
                    hash.len() == 40 && hash.chars().all(|c| c.is_ascii_hexdigit()),
                    "Invalid asset hash"
                );
                files.push((
                    safe_join(
                        &shared.join("assets/objects"),
                        &format!("{}/{hash}", &hash[..2]),
                    )?,
                    BTreeMap::from([("sha1".into(), hash.into())]),
                ));
            }
        }
        for path in installed_native_paths(&native_archives, &game.join("natives"))? {
            files.push((path, BTreeMap::new()));
        }
        for m in i.mods.iter().filter(|m| m.enabled && m.kind == "mod") {
            files.push((
                safe_join(&game.join("mods"), &m.filename)?,
                m.hashes.clone(),
            ));
        }
        Ok(files)
    }
    pub(crate) fn verify_staged_runtime(&self,i:&Instance,game:&Path)->Result<()> {
        self.java_for(i)?;let checks=crate::mods::scan(game,i)?;ensure!(!checks.iter().any(|c|c.level=="error"),"{}",crate::mods::attention_summary(&checks));
        let files=self.runtime_files_at(i,game)?;let total=files.len() as u64;
        for (at,(path,pins)) in files.into_iter().enumerate(){crate::tasks::progress("Validating staged installation",at as u64,total,"files")?;ensure!(path.is_file(),"A required managed file is missing");verify(&path,&pins)?;}
        crate::tasks::progress("Validating staged installation",total,total,"files")?;Ok(())
    }
    pub(crate) fn verify_runtime(&self, i: &Instance, seal: bool) -> Result<()> {
        self.checked_runtime_policy(i,seal,false).map(|_|())
    }
    pub(crate) fn checked_runtime(&self, i: &Instance, seal: bool) -> Result<crate::java::JavaRuntime> {
        self.checked_runtime_policy(i,seal,true)
    }
    fn checked_runtime_policy(&self,i:&Instance,seal:bool,reuse_assets:bool)->Result<crate::java::JavaRuntime>{
        // Installation sealing already has cancellable component progress; do not impose a startup deadline on a large new install.
        let _deadline=(!seal).then(||crate::readiness::Budget::start(std::time::Duration::from_secs(90)));
        let check_started=std::time::Instant::now();
        let java=self.java_for(i).map_err(|e|crate::readiness::Problem::Java(e.to_string()))?;
        let java_ms=check_started.elapsed().as_millis();
        let game = self.store.game(&i.id)?;
        let editable_pack = self.installed_modpack(i)?;
        let mods_dir = if editable_pack { Some(safe_join(&game, "mods")?) } else { None };
        let errors: Vec<_> = crate::mods::scan(&game, i)?
            .into_iter()
            .filter(|c| c.level == "error")
            .collect();
        if !errors.is_empty() {
            let message = crate::mods::attention_summary(&errors);
            if editable_pack {
                self.store.log(&format!("Modpack compatibility warning: {message}"));
            } else {
                return Err(crate::readiness::Problem::Mods(message).into());
            }
        }
        let mods_ms=check_started.elapsed().as_millis().saturating_sub(java_ms);
        crate::tasks::stage("Verifying the installed runtime composition")?;
        if i.vr {
            ensure!(
                i.mods
                    .iter()
                    .any(|m| m.enabled && m.project_id == crate::vr::VIVECRAFT_PROJECT),
                "Vivecraft is missing or disabled"
            );
        }
        let receipt = self
            .store
            .instance_dir(&i.id)?
            .join("runtime-integrity.json");
        if !seal && receipt.is_file() {
            let saved: Value = serde_json::from_slice(&read_metadata(&receipt)?)?;
            ensure!(
                saved["fingerprint"].as_str() == Some(fingerprint(i).as_str()),
                "Runtime configuration changed; install the selected composition"
            );
            let mut rows = saved["files"].as_array().context("Runtime integrity record damaged")?.as_slice();
            let runtime_rows;
            if let Some(mods) = &mods_dir {
                let relative_mods = mods.strip_prefix(&self.store.root)?;
                runtime_rows = rows.iter().filter(|row| !crate::mod_integrity::is_mod_pin(row, relative_mods)).cloned().collect::<Vec<_>>();
                rows = &runtime_rows;
            }
            let file_started=std::time::Instant::now();
            let stats=if reuse_assets {crate::runtime_verify::check(&self.store.root, rows)?} else {crate::runtime_verify::check_full(&self.store.root,rows)?;crate::runtime_verify::Verification::default()};
            self.store.log(&format!("Runtime verification: javaMs={java_ms} modsMs={mods_ms} filesMs={} reusedAssets={} hashedAssets={} assetWorkerMs={} runtimeWorkerMs={}",file_started.elapsed().as_millis(),stats.reused,stats.hashed,stats.asset_worker_ms,stats.runtime_worker_ms));
            return Ok(java);
        }
        let mut records = Vec::new();
        let mut files = self.runtime_files(i)?;
        if let Some(mods) = &mods_dir {
            files.retain(|(path, _)| !path.starts_with(mods));
        }
        let count = files.len() as u64;
        for (at, (path, pins)) in files.into_iter().enumerate() {
            crate::tasks::progress("Verifying managed runtime files", at as u64, count, "files")?;
            ensure!(
                path.is_file(),
                "Missing managed component: {}",
                path.file_name().unwrap_or_default().to_string_lossy()
            );
            verify(&path, &pins).with_context(|| {
                format!(
                    "Component checksum failed: {}",
                    path.file_name().unwrap_or_default().to_string_lossy()
                )
            })?;
            records.push(json!({"path":path.strip_prefix(&self.store.root)?.to_string_lossy().replace('\\',"/"),"sha256":sha256(&path)?}));
        }
        crate::tasks::progress("Verifying managed runtime files",count,count,"files")?;
        atomic_write(
            &receipt,
            &serde_json::to_vec_pretty(&json!({"fingerprint":fingerprint(i),"files":records}))?,
        )?;
        Ok(java)
    }
    pub async fn instance_runtime_state(self: &std::sync::Arc<Self>, id: &str) -> Result<Value> {
        self.instance_runtime_status(id, true).await
    }
    /// Navigation shows installation metadata only. This does not authorize a
    /// launch: launch() still checks Java, mods, file hashes and the account.
    pub async fn instance_runtime_status(self: &std::sync::Arc<Self>, id: &str, verify_files: bool) -> Result<Value> {
        let mut i = self.store.instance(id)?;
        let mut candidates=self.tasks.list();candidates.sort_by_key(|t|(!["running","cancelling"].contains(&t.status.as_str()),std::cmp::Reverse(t.started)));
        let task = candidates.into_iter().find(|t| {
            t.instance_id.as_deref() == Some(id)
                && ["instance_install", "instance_retry_validation", "repair_instance", "create_instance", "vr_create", "pack_import", "pack_import_options", "pack_resume", "pack_update"].contains(&t.action.as_str())
                && (["running","cancelling"].contains(&t.status.as_str()) || t.installation.as_ref().map(|s|s.fingerprint==fingerprint(&i)).unwrap_or(true))
        });
        let active = task
            .as_ref()
            .is_some_and(|t| ["running", "cancelling"].contains(&t.status.as_str()));
        let paused = task
            .as_ref()
            .is_some_and(|t| ["paused", "cancelled", "interrupted"].contains(&t.status.as_str()));
        let mut reason = String::new();
        let status = if active {
            match task.as_ref(){Some(t) if t.status=="cancelling"=>if t.control_requested.as_deref()==Some("pause"){"PAUSING"}else{"CANCELLING"},Some(t)=>match t.installation.as_ref().map(|s|s.state.as_str()){Some("DOWNLOADING")=>"DOWNLOADING",Some("VALIDATING")=>"VALIDATING",Some("INSTALLING")=>"INSTALLING",_=>"PREPARING"},None=>"PREPARING"}
        } else if i.status == "not_installed" {
            "NOT INSTALLED"
        } else if i.status == "update_available" {
            "UPDATE AVAILABLE"
        } else if paused || ["paused","cancelled","interrupted"].contains(&i.status.as_str()) {
            match task.as_ref().map(|t|t.status.as_str()).unwrap_or(&i.status){"cancelled"=>"CANCELLED","interrupted"=>"INTERRUPTED",_=>"PAUSED"}
        } else if task.as_ref().is_some_and(|t|t.status=="failed") && !self.store.instance_dir(id)?.join("runtime-integrity.json").is_file() {
            "REPAIR REQUIRED"
        } else {
            // A mod commit updates metadata and its integrity proof under this same instance lock.
            let _lock=self.lock(id).await;
            i=self.store.instance(id)?;
            if self.is_running(id) {
                return Ok(json!({"instanceId":id,"fingerprint":fingerprint(&i),"status":"RUNNING","playEnabled":false,"resumable":false,"reason":"","task":task}));
            }
            if !verify_files {
                let game=self.store.game(id)?;
                let receipt=self.store.instance_dir(id)?.join("runtime-integrity.json");
                let saved = read_metadata(&receipt).ok().and_then(|bytes|serde_json::from_slice::<Value>(&bytes).ok());
                let matches=saved.as_ref().is_some_and(|v|v["fingerprint"].as_str()==Some(fingerprint(&i).as_str()));
                let ready=(i.status=="ready" || (i.status=="repair_required" && self.installed_modpack(&i)?)) && game.is_dir() && matches;
                let status=if ready {"READY"} else if !game.is_dir() {"REPAIR REQUIRED"} else if i.status=="ready" && !matches {"REPAIR REQUIRED"} else if i.status=="repair_required"||i.status=="broken" {"REPAIR REQUIRED"} else {"CHECK REQUIRED"};
                let reason=if ready {"Installed. Files, mods, Java and account are checked when you press Play."} else if !game.is_dir() {"The instance folder is missing. Check its drive or repair the installation."} else {"The saved installation needs a check. Existing files are preserved."};
                return Ok(json!({"instanceId":id,"fingerprint":fingerprint(&i),"status":status,"playEnabled":ready,"resumable":paused,"reason":reason,"task":task,"checksDeferred":ready}));
            }
            let app=self.clone();let checked=i.clone();
            match crate::tasks::blocking(move || app.verify_runtime(&checked,false)).await? {
                Ok(()) => {
                    if i.status != "ready" {
                        i.status = "ready".into();
                        self.store.put_instance(&i)?;
                        self.changed();
                    }
                    "READY"
                }
                Err(e) => {
                    crate::tasks::check()?;
                    reason = e.to_string();
                    if let Some(problem)=e.downcast_ref::<crate::readiness::Problem>() {
                        return Ok(json!({"instanceId":id,"fingerprint":fingerprint(&i),"status":problem.status(),"playEnabled":false,"resumable":paused,"reason":reason,"task":task}));
                    }
                    if i.status == "ready" {
                        i.status = "repair_required".into();
                        self.store.put_instance(&i)?;
                        self.changed();
                    }
                    "REPAIR REQUIRED"
                }
            }
        };
        Ok(
            json!({"instanceId":id,"fingerprint":fingerprint(&i),"status":status,"playEnabled":status=="READY","resumable":paused,"reason":reason,"task":task}),
        )
    }
    pub async fn instance_install(&self, id: &str) -> Result<Instance> {
        ensure!(!self.pack_pending(id)?,"This modpack is incomplete. Use its Resume or Review action so pack files are validated before READY.");
        let _lock=self.lock(id).await;self.ensure_stopped(id)?;
        let mut i=self.store.instance(id)?;
        if let Some(t)=crate::tasks::current(){t.installation(crate::install_state::Installation::runtime(fingerprint(&i),i.vr),id);}
        i.status="installing".into();self.store.put_instance(&i)?;self.changed();
        let result=async {
            crate::tasks::component_begin("prepare")?;
            let account=self.store.settings()?.selected_account.context("Sign in with Microsoft before installing Minecraft")?;
            let (_,token)=self.account_token(&account).await?;drop(zeroize::Zeroizing::new(token));
            let metadata=self.metadata(&i.minecraft).await?;i.java_major=metadata["javaVersion"]["majorVersion"].as_u64().unwrap_or(8) as u32;
            crate::tasks::component_complete("prepare",false)?;crate::tasks::component_begin("java")?;
            let reused=self.java_for(&i).is_ok();if !reused{self.install_java(i.java_major).await?;}self.java_for(&i)?;
            crate::tasks::component_complete("java",reused)?;crate::tasks::allow_cancel()?;
            self.install_files_into(&mut i,metadata,self.store.game(id)?,true).await?;
            self.store.put_instance(&i)?;crate::tasks::allow_cancel()?;
            if i.vr {
                crate::tasks::component_begin("vr")?;
                let path=self.store.instance_dir(id)?.join("runtime-plan.json");
                let pinned=if path.is_file(){serde_json::from_slice::<Value>(&read_metadata(&path)?)?["vivecraft"]["id"].as_str().map(String::from)}else{None};
                let plan=self.mod_plan(id,crate::vr::VIVECRAFT_PROJECT,pinned.as_deref()).await?;
                i=self.install_mod_plan_locked(plan).await?;self.configure_vr(&i,true)?;
                crate::tasks::component_complete("vr",false)?;
            }
            crate::tasks::component_begin("configure")?;
            let current=self.store.instance(id)?;
            ensure!(current.minecraft==i.minecraft&&current.loader==i.loader&&current.loader_version==i.loader_version,"Configuration changed during installation");
            i=current;if let Some(t)=crate::tasks::current(){t.refingerprint(fingerprint(&i));}crate::tasks::component_complete("configure",false)?;
            crate::tasks::component_begin("validate")?;self.verify_runtime(&i,true)?;
            crate::tasks::component_complete("validate",false)?;Ok::<(),anyhow::Error>(())
        }.await;
        if let Err(e)=result {i=self.store.instance(id)?;i.status=match crate::tasks::current(){Some(t) if t.is_paused()=>"paused",Some(t) if t.is_cancelled()=>"cancelled",_=>"repair_required"}.into();self.store.put_instance(&i)?;self.changed();return Err(e);}
        i.status="ready".into();self.store.put_instance(&i)?;self.changed();Ok(i)
    }
    pub async fn instance_retry_validation(&self,id:&str)->Result<Instance>{
        let _lock=self.lock(id).await;self.ensure_stopped(id)?;let mut i=self.store.instance(id)?;
        let mut state=self.tasks.list().into_iter().filter(|t|t.instance_id.as_deref()==Some(id)&&t.action!="instance_retry_validation").find_map(|t|t.installation).context("No completed installation proof; choose Repair")?;
        ensure!(state.fingerprint==fingerprint(&i)&&state.components.iter().filter(|c|c.id!="validate").all(|c|c.status=="COMPLETE"),"Required components are incomplete; choose Repair");
        state.current=None;state.components.iter_mut().find(|c|c.id=="validate").context("No validation component")?.status="QUEUED".into();
        if let Some(t)=crate::tasks::current(){t.installation(state,id);}
        crate::tasks::component_begin("validate")?;match self.verify_runtime(&i,true){Ok(())=>{crate::tasks::component_complete("validate",false)?;i.status="ready".into();},Err(e)=>{i.status="repair_required".into();self.store.put_instance(&i)?;self.changed();return Err(e);}}
        self.store.put_instance(&i)?;self.changed();Ok(i)
    }
    pub async fn instance_start_over(&self, id: &str) -> Result<Instance> {
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        ensure!(
            !self
                .tasks
                .list()
                .iter()
                .any(|t| t.instance_id.as_deref() == Some(id)
                    && ["running", "cancelling"].contains(&t.status.as_str())
                    && t.action != "instance_start_over"),
            "Pause installation before clearing staging"
        );
        let mut i = self.store.instance(id)?;
        // Windows downloads are content-addressed shared cache entries, not this instance’s staged user tree.
        // Preserve them and the active game; resetting an interrupted attempt never removes user folders.
        i.status = if self.verify_runtime(&i, false).is_ok() {
            "ready"
        } else {
            "not_installed"
        }
        .into();
        self.store.put_instance(&i)?;
        self.changed();
        Ok(i)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn instance() -> Instance {
        Instance {
            id: uuid::Uuid::new_v4().to_string(),
            name: "World".into(),
            minecraft: "1.20.1".into(),
            loader: Loader::Vanilla,
            loader_version: None,
            status: "ready".into(),
            java_major: 17,
            ram_mb: 4096,
            custom_java: None,
            jvm_args: vec!["-ea".into()],
            favorite: true,
            vr: false,
            created_at: 1,
            last_played: Some(2),
            playtime_seconds: 10,
            sessions: 1,
            mods: vec![],
            background: Some("user.png".into()),
        }
    }
    #[test]
    fn every_loader_updates_the_existing_instance_without_replacing_user_settings() {
        let original = instance();
        for loader in [
            Loader::Vanilla,
            Loader::Fabric,
            Loader::Quilt,
            Loader::Forge,
            Loader::Neoforge,
        ] {
            let mut draft = original.clone();
            draft.minecraft = "1.21.1".into();
            draft.loader = loader.clone();
            draft.loader_version = if loader == Loader::Vanilla {
                None
            } else {
                Some("fixture-version".into())
            };
            draft.java_major = 21;
            let next = apply_fields(&original, &draft).unwrap();
            assert_eq!(next.id, original.id);
            assert_eq!(next.name, original.name);
            assert_eq!(next.loader, loader);
            assert_eq!(next.minecraft, "1.21.1");
            assert_eq!(next.loader_version, draft.loader_version);
            assert_eq!(next.jvm_args, original.jvm_args);
            assert_eq!(next.background, original.background);
            assert_eq!(next.status, "update_available");
        }
    }
    #[test]
    fn version_loader_and_vr_changes_invalidate_the_runtime_fingerprint() {
        let original = instance();
        let mut draft = original.clone();
        draft.loader = Loader::Fabric;
        assert_ne!(fingerprint(&draft), fingerprint(&original));
        draft = original.clone();
        draft.minecraft = "1.21.1".into();
        assert_ne!(fingerprint(&draft), fingerprint(&original));
        draft = original.clone();
        draft.vr = true;
        assert_ne!(fingerprint(&draft), fingerprint(&original));
        draft = original.clone();
        draft.loader_version = Some("new".into());
        assert_ne!(fingerprint(&draft), fingerprint(&original));
    }
    #[test]
    fn cancelling_a_draft_leaves_the_original_ready() {
        let original = instance();
        let mut draft = original.clone();
        draft.minecraft = "1.21.1".into();
        assert_eq!(original.minecraft, "1.20.1");
        assert_eq!(original.status, "ready");
        assert!(apply_fields(
            &original,
            &Instance {
                id: uuid::Uuid::new_v4().to_string(),
                ..draft
            }
        )
        .is_err());
    }
    #[tokio::test]
    async fn selecting_and_resetting_an_interrupted_attempt_persists_without_deleting_user_data() {
        let root = std::env::temp_dir().join(format!("spudzware-ui-flow-{}", uuid::Uuid::new_v4()));
        let app = Launcher::new(root.clone()).unwrap();
        let i = instance();
        app.store.put_instance(&i).unwrap();
        app.clone()
            .dispatch(crate::Request {
                action: "select_instance".into(),
                payload: json!({"id":i.id}),
            })
            .await
            .unwrap();
        let game = app.store.game(&i.id).unwrap();
        let names = [
            "saves/world/level.dat",
            "screenshots/one.png",
            "mods/user.keep",
            "resourcepacks/user.zip",
            "options.txt",
            "config/user.json",
        ];
        for name in names {
            let p = game.join(name);
            fs::create_dir_all(p.parent().unwrap()).unwrap();
            fs::write(p, b"KEEP USER CONTENT").unwrap();
        }
        let extra = app
            .store
            .instance_dir(&i.id)
            .unwrap()
            .join("runtime-staging/user.keep");
        fs::create_dir_all(extra.parent().unwrap()).unwrap();
        fs::write(&extra, b"KEEP").unwrap();
        app.instance_start_over(&i.id).await.unwrap();
        for name in names {
            assert_eq!(fs::read(game.join(name)).unwrap(), b"KEEP USER CONTENT");
        }
        assert_eq!(fs::read(extra).unwrap(), b"KEEP");
        let reopened = crate::storage::Store::new(root.clone()).unwrap();
        assert_eq!(
            reopened.settings().unwrap().selected_instance,
            Some(i.id.clone())
        );
        assert_eq!(reopened.instance(&i.id).unwrap().loader, Loader::Vanilla);
        drop(reopened);
        drop(app);
        let _ = fs::remove_dir_all(root);
    }
}
