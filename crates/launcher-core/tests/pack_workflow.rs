use launcher_core::{model::*, mods, pack_workflow::*, safe_archive, security, Launcher};
use serde_json::json;
use std::{collections::BTreeMap, fs, io::Write, path::Path};
fn zip(path: &Path, files: &[(&str, Vec<u8>)]) {
    let mut z = zip::ZipWriter::new(fs::File::create(path).unwrap());
    for (name, bytes) in files {
        z.start_file(*name, zip::write::SimpleFileOptions::default())
            .unwrap();
        z.write_all(bytes).unwrap();
    }
    z.finish().unwrap();
}
fn jar(loader: &str, mc: &str, client: bool) -> Vec<u8> {
    let mut z = zip::ZipWriter::new(std::io::Cursor::new(Vec::new()));
    z.start_file(
        if loader == "fabric" {
            "fabric.mod.json"
        } else if loader == "quilt" {
            "quilt.mod.json"
        } else if loader == "neoforge" {
            "META-INF/neoforge.mods.toml"
        } else {
            "META-INF/mods.toml"
        },
        zip::write::SimpleFileOptions::default(),
    )
    .unwrap();
    if loader == "fabric" {
        z.write_all(serde_json::to_string(&json!({"schemaVersion":1,"id":"fixture","version":"1.0.0","environment":if client{"client"}else{"*"},"depends":{"minecraft":mc}})).unwrap().as_bytes()).unwrap();
    } else if loader == "quilt" {
        z.write_all(serde_json::to_string(&json!({"quilt_loader":{"id":"fixture","version":"1.0.0","depends":[{"id":"minecraft","versions":mc}]},"minecraft":{"environment":if client{"client"}else{"*"}}})).unwrap().as_bytes()).unwrap();
    } else {
        z.write_all(format!("modLoader='javafml'\nloaderVersion='[1,)'\nlicense='MIT'\n[[mods]]\nmodId='fixture'\nversion='1.0.0'\n[[dependencies.fixture]]\nmodId='minecraft'\nmandatory=true\ntype='required'\nversionRange='{mc}'\nside='BOTH'\n[[dependencies.fixture]]\nmodId='client_helper'\nmandatory=true\nversionRange='*'\nside='CLIENT'\n").as_bytes()).unwrap();
    }
    z.finish().unwrap().into_inner()
}
fn instance(app: &Launcher, loader: Loader) -> Instance {
    let i = Instance {
        id: uuid::Uuid::new_v4().to_string(),
        name: "Fixture".into(),
        minecraft: "1.20.1".into(),
        loader,
        loader_version: Some("47.2.0".into()),
        status: "ready".into(),
        java_major: 17,
        ram_mb: 2048,
        custom_java: None,
        jvm_args: Vec::new(),
        favorite: false,
        vr: false,
        created_at: 1,
        last_played: None,
        playtime_seconds: 0,
        sessions: 0,
        mods: Vec::new(),
        background: None,
    };
    app.store.put_instance(&i).unwrap();
    for dir in CONTENT_DIRS.into_iter().chain(["saves", "screenshots"]) {
        fs::create_dir_all(app.store.game(&i.id).unwrap().join(dir)).unwrap();
    }
    i
}
#[test]
fn forge_and_neoforge_toml_are_inspected_without_execution() {
    let d = tempfile::tempdir().unwrap();
    for family in ["forge", "neoforge"] {
        let path = d.path().join(format!("{family}.jar"));
        fs::write(&path, jar(family, "[1.20.1,1.21)", false)).unwrap();
        let descriptors = mods::inspect_mod(&path).unwrap();
        assert_eq!(descriptors[0].loader, family);
        assert_eq!(descriptors[0].id, "fixture");
        assert_eq!(descriptors[0].minecraft, vec!["[1.20.1,1.21)"]);
    }
    assert_eq!(
        mods::version_satisfies("1.20.1", "[1.20.1,1.21)"),
        Some(true)
    );
    assert_eq!(
        mods::version_satisfies("1.21", "[1.20.1,1.21)"),
        Some(false)
    );
}
#[test]
fn server_scans_skip_client_dependencies_but_client_scans_require_them() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Forge);
    let game = app.store.game(&i.id).unwrap();
    fs::write(
        game.join("mods/fixture.jar"),
        jar("forge", "[1.20.1,1.21)", false),
    )
    .unwrap();
    assert!(mods::scan(&game, &i)
        .unwrap()
        .iter()
        .any(|c| c.detail.contains("client_helper")));
    assert!(!mods::scan_for(&game, &i, true)
        .unwrap()
        .iter()
        .any(|c| c.level == "error"));
}
#[test]
fn wrapped_generic_pack_infers_exact_minecraft_and_server_skips_client_mods() {
    let d = tempfile::tempdir().unwrap();
    let p = d.path().join("pack.zip");
    zip(
        &p,
        &[
            ("wrapper/mods/fixture.jar", jar("fabric", "1.20.1", true)),
            ("wrapper/config/a.cfg", b"display=true".to_vec()),
            ("wrapper/run.bat", b"DO NOT EXECUTE".to_vec()),
        ],
    );
    let client = inspect_pack(&p, false).unwrap();
    assert_eq!(client.preview.minecraft.as_deref(), Some("1.20.1"));
    assert_eq!(client.preview.mods, 1);
    assert!(client.preview.loader.is_none());
    assert!(client
        .preview
        .warnings
        .iter()
        .any(|w| w.contains("start script")));
    let server = inspect_pack(&p, true).unwrap();
    assert_eq!(server.preview.mods, 0);
    assert!(!server.selected.values().any(|v| v.ends_with("fixture.jar")));
    assert!(server
        .preview
        .warnings
        .iter()
        .any(|w| w.contains("client-only")));
}
#[test]
fn curseforge_manifest_reports_exact_missing_required_files() {
    let d = tempfile::tempdir().unwrap();
    let p = d.path().join("curse.zip");
    zip(&p,&[("manifest.json",serde_json::to_vec(&json!({"manifestType":"minecraftModpack","manifestVersion":1,"name":"Fixture","version":"1","minecraft":{"version":"1.20.1","modLoaders":[{"id":"forge-47.2.0","primary":true}]},"overrides":"overrides","files":[{"projectID":123,"fileID":456,"required":true}]})).unwrap()),("overrides/config/a.cfg",b"display=true".to_vec())]);
    let plan = inspect_pack(&p, false).unwrap();
    assert_eq!(plan.preview.loader, Some(Loader::Forge));
    assert!(plan.preview.missing[0].contains("123") && plan.preview.missing[0].contains("456"));
}
#[test]
fn modrinth_dedup_only_omits_identical_manifest_files_and_preserves_pack_targets() {
    let d = tempfile::tempdir().unwrap();
    let p = d.path().join("pack.mrpack");
    let file = |path: &str, hash: &str| json!({"path":path,"hashes":{"sha1":hash.repeat(40),"sha512":hash.repeat(128)},"downloads":[format!("https://cdn.modrinth.com/data/fixture/{path}")],"fileSize":123});
    let manifest = json!({"formatVersion":1,"game":"minecraft","versionId":"1","name":"Fixture","dependencies":{"minecraft":"1.21.1","fabric-loader":"0.19.3"},"files":[file("mods/a.jar","1"),file("mods/a-copy.jar","1"),file("mods/other-version.jar","2")]});
    zip(&p, &[("modrinth.index.json",serde_json::to_vec(&manifest).unwrap()),("overrides/config/common.cfg",b"common=true".to_vec()),("client-overrides/config/client.cfg",b"client=true".to_vec())]);
    let plan = inspect_pack(&p, false).unwrap();
    assert_eq!(plan.preview.minecraft.as_deref(), Some("1.21.1"));
    assert_eq!(plan.preview.loader, Some(Loader::Fabric));
    assert_eq!(plan.preview.loader_version.as_deref(), Some("0.19.3"));
    assert_eq!(plan.remote.len(), 2);
    assert!(plan.remote.iter().any(|f| f.path == "mods/other-version.jar"));
    assert!(plan.remote.iter().all(|f| f.hashes.len() == 2 && f.size == 123));
    assert!(plan.selected.values().any(|path| path == "config/common.cfg"));
    assert!(plan.selected.values().any(|path| path == "config/client.cfg"));
    assert!(plan.preview.warnings.iter().any(|w| w.contains("Exact duplicate file")));
}
#[test]
fn conflicting_modrinth_overrides_and_executable_content_are_rejected() {
    let d = tempfile::tempdir().unwrap();
    let p = d.path().join("pack.zip");
    let manifest = json!({"formatVersion":1,"game":"minecraft","versionId":"1","name":"Fixture","dependencies":{"minecraft":"1.20.1","fabric-loader":"0.16.0"},"files":[{"path":"config/a.cfg","hashes":{"sha1":"0".repeat(40),"sha512":"0".repeat(128)},"downloads":["https://cdn.modrinth.com/data/fixture/a.cfg"],"fileSize":1}]});
    zip(
        &p,
        &[
            (
                "modrinth.index.json",
                serde_json::to_vec(&manifest).unwrap(),
            ),
            ("overrides/config/a.cfg", b"collision".to_vec()),
        ],
    );
    assert!(inspect_pack(&p, false).is_err());
    zip(
        &p,
        &[
            ("config/a.cfg", b"x".to_vec()),
            ("config/evil.exe", b"DO NOT EXECUTE".to_vec()),
        ],
    );
    assert!(inspect_pack(&p, false).is_err());
}
#[tokio::test]
async fn stale_pack_review_cleans_staging_and_retains_original_upload() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let p = d.path().join("original.zip");
    zip(&p, &[("config/a.cfg", b"display=true".to_vec())]);
    let original = fs::read(&p).unwrap();
    let result = app
        .pack_import_options(
            &p,
            None,
            ImportOptions {
                minecraft: Some("1.20.1".into()),
                loader: Some(Loader::Forge),
                sha256: Some("0".repeat(64)),
                confirmed: true,
                ..Default::default()
            },
        )
        .await;
    assert!(result.is_err());
    assert_eq!(fs::read(&p).unwrap(), original);
    assert!(app.store.instances().unwrap().is_empty());
    assert!(!fs::read_dir(app.store.root.join("downloads"))
        .unwrap()
        .any(|e| e
            .unwrap()
            .file_name()
            .to_string_lossy()
            .starts_with("pack-")));
}
#[test]
fn exports_require_local_redistribution_permission_and_exclude_private_and_world_files() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let game = app.store.game(&i.id).unwrap();
    fs::write(
        game.join("mods/fixture.jar"),
        jar("fabric", "1.20.1", false),
    )
    .unwrap();
    fs::write(game.join("config/display.cfg"), b"display=true").unwrap();
    fs::write(
        game.join("config/api.cfg"),
        b"api_key=PRIVATE_FIXTURE_SECRET",
    )
    .unwrap();
    fs::write(game.join("saves/private-world"), b"PRIVATE_WORLD_BYTES").unwrap();
    fs::write(
        game.join("screenshots/private.png"),
        b"PRIVATE_SCREENSHOT_BYTES",
    )
    .unwrap();
    let mr = d.path().join("reference.mrpack");
    assert!(app.pack_export_options(&i.id, &mr, false).is_err());
    assert!(!mr.exists());
    let references = d.path().join("references.zip");
    let report = app.pack_export_options(&i.id, &references, false).unwrap();
    assert_eq!(report["missing_files"][0], "mods/fixture.jar");
    let custom = d.path().join("permitted.spw");
    assert!(app.pack_export_options(&i.id, &custom, false).is_err());
    app.pack_export_options(&i.id, &custom, true).unwrap();
    assert_eq!(inspect_pack(&custom, false).unwrap().preview.format, "SPUDZWARE .spw");
    let full = d.path().join("permitted.zip");
    let report = app.pack_export_options(&i.id, &full, true).unwrap();
    assert_eq!(report["bundled_files"], 1);
    assert_eq!(report["excluded_private_files"][0], "config/api.cfg");
    let mut archive = zip::ZipArchive::new(fs::File::open(&full).unwrap()).unwrap();
    for n in 0..archive.len() {
        let entry = archive.by_index(n).unwrap();
        assert!(
            !entry.name().contains("saves")
                && !entry.name().contains("screenshots")
                && !entry.name().contains("api.cfg")
        );
    }
    assert!(inspect_pack(&full, false)
        .unwrap()
        .preview
        .missing
        .is_empty());
}
#[test]
fn privacy_filter_catches_credentials_headers_and_nontext_configuration() {
    assert!(private_config(
        "config/ordinary.json",
        br#"{"password":"private"}"#
    ));
    assert!(private_config(
        "config/ordinary.cfg",
        b"Authorization=Bearer fixture"
    ));
    assert!(private_config("config/accounts.json", b"{}"));
    assert!(private_config("config/binary", &[255, 0]));
    assert!(!private_config("config/display.cfg", b"brightness=80"));
    assert_eq!(
        security::redact(
            "Password recovery is temporarily unavailable. Link code expired.",
            &[]
        ),
        "Password recovery is temporarily unavailable. Link code expired."
    );
}
#[test]
fn pack_snapshot_restores_options_and_loader_profile_without_touching_worlds() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let mut i = instance(&app, Loader::Fabric);
    i.loader_version = Some("0.16.0".into());
    app.store.put_instance(&i).unwrap();
    let game = app.store.game(&i.id).unwrap();
    fs::write(game.join("options.txt"), b"original-options").unwrap();
    fs::write(game.join("launch.json"), b"{\"mainClass\":\"fixture\"}").unwrap();
    fs::write(game.join("saves/private-world"), b"unchanged-world").unwrap();
    let record = PackRecord {
        resolutions: Vec::new(),
        name: "Fixture".into(),
        version: "1".into(),
        minecraft: i.minecraft.clone(),
        loader: i.loader.clone(),
        loader_version: i.loader_version.clone(),
        files: BTreeMap::new(),
        launch_sha256: Some(safe_archive::sha256(&game.join("launch.json")).unwrap()),
    };
    fs::write(
        game.join("spudzware-pack.json"),
        serde_json::to_vec(&record).unwrap(),
    )
    .unwrap();
    let snapshot = app.snapshot_inner(&i, "Before pack update").unwrap();
    i.loader_version = Some("0.17.0".into());
    app.store.put_instance(&i).unwrap();
    fs::write(game.join("options.txt"), b"new-options").unwrap();
    let restored = app.restore_snapshot_inner(&i.id, &snapshot).unwrap();
    assert_eq!(restored.loader_version.as_deref(), Some("0.16.0"));
    assert_eq!(
        fs::read(game.join("options.txt")).unwrap(),
        b"original-options"
    );
    assert_eq!(
        fs::read(game.join("saves/private-world")).unwrap(),
        b"unchanged-world"
    );
}

#[tokio::test]
async fn uploaded_mod_uses_reviewed_bytes_and_preserves_the_original_and_world() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let game = app.store.game(&i.id).unwrap();
    fs::write(game.join("saves/private-world"), b"original-world").unwrap();
    let upload = d.path().join("original.jar");
    let bytes = jar("fabric", "1.20.1", false);
    fs::write(&upload, &bytes).unwrap();
    let preview = app.mod_upload_preview(&i.id, &upload).unwrap();
    let hash = preview["sha256"].as_str().unwrap();
    let installed = app
        .import_file_reviewed(&i.id, &upload, "mod", false, Some(hash))
        .await
        .unwrap();
    assert_eq!(installed.mods.len(), 1);
    assert_eq!(fs::read(game.join("mods/original.jar")).unwrap(), bytes);
    assert_eq!(fs::read(&upload).unwrap(), bytes);
    assert_eq!(
        fs::read(game.join("saves/private-world")).unwrap(),
        b"original-world"
    );
    assert!(app
        .import_file_reviewed(&i.id, &upload, "mod", true, Some(hash))
        .await
        .is_err());
    assert_eq!(app.store.instance(&i.id).unwrap().mods.len(), 1);
}

#[tokio::test]
async fn changed_mod_after_review_does_not_change_instance_files() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let upload = d.path().join("changed.jar");
    fs::write(&upload, jar("fabric", "1.20.1", false)).unwrap();
    let preview = app.mod_upload_preview(&i.id, &upload).unwrap();
    fs::write(&upload, jar("fabric", "1.21.1", false)).unwrap();
    let new_bytes = fs::read(&upload).unwrap();
    assert!(app
        .import_file_reviewed(&i.id, &upload, "mod", true, preview["sha256"].as_str())
        .await
        .is_err());
    assert!(app.store.instance(&i.id).unwrap().mods.is_empty());
    assert!(!app
        .store
        .game(&i.id)
        .unwrap()
        .join("mods/changed.jar")
        .exists());
    assert_eq!(fs::read(&upload).unwrap(), new_bytes);
}

#[tokio::test]
async fn uploaded_mod_creates_missing_mods_directory() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let game = app.store.game(&i.id).unwrap();
    fs::remove_dir(game.join("mods")).unwrap();
    fs::write(game.join("saves/private-world"), b"KEEP WORLD").unwrap();
    let upload = d.path().join("first.JAR");
    let bytes = jar("fabric", "1.20.1", false);
    fs::write(&upload, &bytes).unwrap();
    let preview = app.mod_upload_preview(&i.id, &upload).unwrap();
    let installed = app.import_file_reviewed(&i.id, &upload, "mod", false, preview["sha256"].as_str()).await.unwrap();
    assert_eq!(installed.mods.len(), 1);
    assert_eq!(fs::read(game.join("mods/first.jar")).unwrap(), bytes);
    assert_eq!(fs::read(game.join("saves/private-world")).unwrap(), b"KEEP WORLD");
}

#[tokio::test]
async fn uploaded_dependency_can_be_added_after_consumer() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let consumer = d.path().join("consumer.jar");
    let provider = d.path().join("provider.jar");
    fn fabric_file(path: &Path, id: &str, depends: serde_json::Value) {
        zip(path, &[("fabric.mod.json", serde_json::to_vec(&json!({
            "schemaVersion":1,"id":id,"version":"1.0.0","depends":depends
        })).unwrap())]);
    }
    fabric_file(&consumer, "consumer", json!({"minecraft":"1.20.1","provider":">=1.0.0"}));
    fabric_file(&provider, "provider", json!({"minecraft":"1.20.1"}));
    for file in [&consumer, &provider] {
        let preview = app.mod_upload_preview(&i.id, file).unwrap();
        app.import_file_reviewed(&i.id, file, "mod", false, preview["sha256"].as_str()).await.unwrap();
    }
    let installed = app.store.instance(&i.id).unwrap();
    assert_eq!(installed.mods.len(), 2);
    assert!(!mods::scan(&app.store.game(&i.id).unwrap(), &installed).unwrap().iter().any(|c| c.level == "error"));
}

#[test]
fn disabled_old_version_does_not_block_a_different_uploaded_filename() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let game = app.store.game(&i.id).unwrap();
    fs::write(game.join("mods/old.jar.disabled"), jar("fabric", "1.20.1", false)).unwrap();
    let upload = d.path().join("new.jar");
    fs::write(&upload, jar("fabric", "1.20.1", false)).unwrap();
    assert_eq!(app.mod_upload_preview(&i.id, &upload).unwrap()["errors"], json!([]));
    fs::rename(game.join("mods/old.jar.disabled"), game.join("mods/old.jar")).unwrap();
    let preview=app.mod_upload_preview(&i.id, &upload).unwrap();
    assert!(preview["uncertain"].as_bool().unwrap());
    assert!(preview["warnings"].as_array().unwrap().iter().any(|w|w.as_str().unwrap().contains("already present")));
}

#[tokio::test]
async fn known_minecraft_mismatch_suggests_a_separate_profile_and_can_be_copied_after_review() {
    let d=tempfile::tempdir().unwrap(); let app=Launcher::new(d.path().join("data")).unwrap();
    let i=instance(&app,Loader::Fabric); let upload=d.path().join("other-version.jar");
    let bytes=jar("fabric","=1.21.1",false); fs::write(&upload,&bytes).unwrap();
    let preview=app.mod_upload_preview(&i.id,&upload).unwrap();
    assert_eq!(preview["suggested_profile"]["minecraft"],"1.21.1");
    assert_eq!(preview["suggested_profile"]["loader"],"fabric");
    assert_eq!(preview["errors"],json!([])); assert_eq!(preview["uncertain"],true);
    assert!(app.import_file_reviewed(&i.id,&upload,"mod",false,preview["sha256"].as_str()).await.is_err());
    let installed=app.import_file_reviewed(&i.id,&upload,"mod",true,preview["sha256"].as_str()).await.unwrap();
    let game=app.store.game(&i.id).unwrap();
    assert_eq!(fs::read(game.join("mods/other-version.jar")).unwrap(),bytes);
    assert_eq!(installed.minecraft,"1.20.1");
    assert!(mods::scan(&game,&installed).unwrap().iter().any(|c|c.level=="error"&&c.title=="Incompatible dependency"));
}

#[tokio::test]
async fn unsupported_metadata_can_be_imported_but_a_corrupt_archive_cannot() {
    let d=tempfile::tempdir().unwrap(); let app=Launcher::new(d.path().join("data")).unwrap();
    let i=instance(&app,Loader::Fabric); let upload=d.path().join("custom.jar");
    zip(&upload,&[("fabric.mod.json",b"not valid json".to_vec())]);
    let preview=app.mod_upload_preview(&i.id,&upload).unwrap();
    assert_eq!(preview["uncertain"],true);
    let installed=app.import_file_reviewed(&i.id,&upload,"mod",true,preview["sha256"].as_str()).await.unwrap();
    assert_eq!(installed.mods.len(),1);
    assert!(mods::scan(&app.store.game(&i.id).unwrap(),&installed).unwrap().iter().any(|c|c.title=="Unreadable mod"));
    let corrupt=d.path().join("broken.jar"); fs::write(&corrupt,b"not a zip").unwrap();
    assert!(app.mod_upload_preview(&i.id,&corrupt).is_err());
    assert!(!app.store.game(&i.id).unwrap().join("mods/broken.jar").exists());
}

#[test]
fn loose_jar_zip_and_wrapped_jar_zip_are_real_modpacks() {
    let d=tempfile::tempdir().unwrap();
    for (name,files) in [
        ("single.zip",vec![("one.jar",jar("fabric","1.20.1",false))]),
        ("wrapped.zip",vec![("downloaded/one.jar",jar("fabric","1.20.1",false)),("downloaded/config/options.cfg",b"keep".to_vec())])
    ] {
        let path=d.path().join(name); zip(&path,&files);
        let inspected=inspect_pack(&path,false).unwrap();
        assert_eq!(inspected.preview.mods,1,"{name}");
        assert_eq!(inspected.preview.minecraft.as_deref(),Some("1.20.1"));
        assert!(inspected.preview.needs_loader_choice); // Fabric also supports Quilt; retain the user's explicit choice.
        assert!(inspected.selected.values().any(|s|s=="mods/one.jar"));
        if name=="wrapped.zip" {assert!(inspected.selected.values().any(|s|s=="config/options.cfg"));}
    }
}

#[test]
fn server_plugin_is_identified_instead_of_claimed_as_a_client_mod() {
    let d=tempfile::tempdir().unwrap(); let app=Launcher::new(d.path().join("data")).unwrap();
    let i=instance(&app,Loader::Fabric); let path=d.path().join("plugin.jar");
    zip(&path,&[("plugin.yml",b"name: Example\nmain: example.Plugin\nversion: 1".to_vec())]);
    let preview=app.mod_upload_preview(&i.id,&path).unwrap();
    assert!(preview["warnings"].as_array().unwrap().iter().any(|w|w.as_str().unwrap().contains("server plugin")));
}

struct UploadProvider {
    root: Option<launcher_core::provider::ModVersion>,
    api: launcher_core::provider::ModVersion,
}
#[async_trait::async_trait]
impl launcher_core::provider::ModProvider for UploadProvider {
    fn name(&self)->&str {"Local fixture"}
    async fn search(&self,_:&str,_:&str,_:Option<&str>,_:Option<&str>,_:u64,_:&str)->anyhow::Result<serde_json::Value> {unreachable!()}
    async fn project(&self,id:&str)->anyhow::Result<serde_json::Value> {Ok(json!({"id":id,"title":id,"project_type":"mod"}))}
    async fn versions(&self,id:&str,_:Option<&str>,_:Option<&str>)->anyhow::Result<Vec<launcher_core::provider::ModVersion>> {assert_eq!(id,"fabric-api");Ok(vec![self.api.clone()])}
    async fn version(&self,id:&str)->anyhow::Result<launcher_core::provider::ModVersion> {
        if id==self.api.id {Ok(self.api.clone())} else {Ok(self.root.clone().unwrap())}
    }
    async fn version_by_file(&self,sha512:&str)->anyhow::Result<Option<launcher_core::provider::ModVersion>> {
        assert_eq!(sha512.len(),128);
        if let Some(root)=&self.root {assert_eq!(root.primary().unwrap().hashes["sha512"],sha512);}
        Ok(self.root.clone())
    }
}
fn provider_release(project:&str,id:&str,hash:String)->launcher_core::provider::ModVersion {
    serde_json::from_value(json!({"id":id,"project_id":project,"name":project,"version_number":"1.0.0",
        "game_versions":["1.20.1"],"loaders":["fabric"],"files":[{"url":format!("https://cdn.modrinth.com/data/{project}/{id}.jar"),
        "filename":format!("{project}.jar"),"primary":true,"size":10,"hashes":{"sha512":hash}}],
        "dependencies":[],"version_type":"release","date_published":"2026-10-22T00:00:00Z"})).unwrap()
}
#[tokio::test]
async fn local_fabric_api_requirement_gets_a_reviewed_compatible_plan() {
    let d=tempfile::tempdir().unwrap();let mut app=Launcher::new(d.path().join("data")).unwrap();
    std::sync::Arc::get_mut(&mut app).unwrap().provider=std::sync::Arc::new(UploadProvider {root:None,api:provider_release("fabric-api","api-v1","a".repeat(128))});
    let i=instance(&app,Loader::Fabric);let path=d.path().join("local.jar");
    zip(&path,&[("fabric.mod.json",serde_json::to_vec(&json!({"schemaVersion":1,"id":"consumer","version":"1.0.0","depends":{"minecraft":"1.20.1","fabric-api":"*"}})).unwrap())]);
    let preview=app.mod_upload_preview(&i.id,&path).unwrap();
    assert_eq!(preview["dependencies"][0]["project"],"fabric-api");
    let plans=app.mod_upload_dependency_plans(&i.id,&path,preview["sha256"].as_str().unwrap()).await.unwrap();
    assert_eq!(plans[0]["root_project"],"fabric-api");assert_eq!(plans[0]["items"][0]["version"]["game_versions"][0],"1.20.1");
    assert!(app.store.instance(&i.id).unwrap().mods.is_empty());
    assert!(app.mod_upload_dependency_plans(&i.id,&path,&"0".repeat(64)).await.is_err());
}
#[tokio::test]
async fn recognized_upload_uses_exact_file_and_full_provider_dependency_graph() {
    use sha2::{Digest,Sha512};
    let d=tempfile::tempdir().unwrap();let mut app=Launcher::new(d.path().join("data")).unwrap();
    let bytes=jar("fabric","1.20.1",false);let digest=hex::encode(Sha512::digest(&bytes));
    let mut root=provider_release("recognized","root-v1",digest);
    root.dependencies.push(launcher_core::provider::Dependency{project_id:Some("fabric-api".into()),version_id:Some("api-v1".into()),dependency_type:"required".into()});
    std::sync::Arc::get_mut(&mut app).unwrap().provider=std::sync::Arc::new(UploadProvider {root:Some(root),api:provider_release("fabric-api","api-v1","b".repeat(128))});
    let i=instance(&app,Loader::Fabric);let path=d.path().join("recognized.jar");fs::write(&path,&bytes).unwrap();
    let preview=app.mod_upload_preview(&i.id,&path).unwrap();
    let plans=app.mod_upload_dependency_plans(&i.id,&path,preview["sha256"].as_str().unwrap()).await.unwrap();
    assert_eq!(plans[0]["upload_sha256"],preview["sha256"]);
    assert_eq!(plans[0]["root_project"],"recognized");assert_eq!(plans[0]["items"].as_array().unwrap().len(),2);
    assert!(app.store.instance(&i.id).unwrap().mods.is_empty());assert_eq!(fs::read(&path).unwrap(),bytes);
}

#[tokio::test]
#[ignore = "Optional local-file probe, using only a disposable instance"]
async fn real_uploaded_jar_in_disposable_instance() {
    let source=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_MOD_PROBE").expect("Set a local mod path"));
    let expected=safe_archive::sha256(&source).unwrap();
    let d=tempfile::tempdir().unwrap();let app=Launcher::new(d.path().join("data")).unwrap();
    let mut i=instance(&app,Loader::Fabric); i.minecraft="26.3".into();i.java_major=25;i.loader_version=Some("0.19.5".into());app.store.put_instance(&i).unwrap();
    let before=app.mod_upload_preview(&i.id,&source).unwrap();
    assert_eq!(before["suggested_profile"]["minecraft"],"1.21.1");
    i.minecraft="1.21.1".into();i.java_major=21;app.store.put_instance(&i).unwrap();
    let preview=app.mod_upload_preview(&i.id,&source).unwrap();
    assert_eq!(preview["uncertain"],false, "A provided alias must not obscure the real mod's exact compatibility");
    let installed=app.import_file_reviewed(&i.id,&source,"mod",true,preview["sha256"].as_str()).await.unwrap();
    let target=app.store.game(&i.id).unwrap().join("mods").join(source.file_name().unwrap());
    assert_eq!(safe_archive::sha256(&target).unwrap(),expected);
    assert_eq!(safe_archive::sha256(&source).unwrap(),expected);
    let checks=mods::scan(&app.store.game(&i.id).unwrap(),&installed).unwrap();
    assert!(checks.iter().any(|c|c.title=="Missing dependency"&&c.detail.contains("fabric-api")));
    println!("REAL_MOD_PROBE {}",json!({"sha256":expected,"preview26_3":before,"preview1_21_1":preview,"checksWithoutFabricApi":checks,"sourceUnchanged":true,"installedBytesMatch":true,"gameExecuted":false}));
    if std::env::var_os("SPUDZWARE_MOD_LIVE_METADATA").is_some() {
        // Read public release metadata only. No mod download or execution.
        // Use a fresh clean instance so a local copy does not conflict with
        // the managed root during this separate planning check.
        let mut clean=instance(&app,Loader::Fabric);clean.minecraft="1.21.1".into();clean.java_major=21;clean.loader_version=Some("0.19.5".into());app.store.put_instance(&clean).unwrap();
        let plans=app.mod_upload_dependency_plans(&clean.id,&source,&expected).await.unwrap();
        let items:Vec<_>=plans.as_array().unwrap().iter().flat_map(|p|p["items"].as_array().unwrap()).collect();
        assert!(items.iter().any(|item|item["name"]=="Fabric API"));
        assert!(items.iter().all(|item|item["version"]["game_versions"].as_array().unwrap().contains(&json!("1.21.1"))));
        println!("REAL_MOD_DEPENDENCIES {}",plans);
        let clean_game=app.store.game(&clean.id).unwrap();
        fs::write(clean_game.join("saves/private-world"),b"PRESERVE WORLD").unwrap();
        for plan in plans.as_array().unwrap() {
            app.install_mod_plan(serde_json::from_value(plan.clone()).unwrap()).await.unwrap();
        }
        // An exact managed root might already have installed the uploaded file.
        let complete = if plans.as_array().unwrap().iter().any(|p|p["upload_sha256"]==expected) {
            app.store.instance(&clean.id).unwrap()
        } else {
            let reviewed=app.mod_upload_preview(&clean.id,&source).unwrap();
            app.import_file_reviewed(&clean.id,&source,"mod",false,reviewed["sha256"].as_str()).await.unwrap()
        };
        let complete_checks=mods::scan(&clean_game,&complete).unwrap();
        assert!(!complete_checks.iter().any(|c|c.level=="error"),"{}",serde_json::to_string(&complete_checks).unwrap());
        assert_eq!(safe_archive::sha256(&clean_game.join("mods").join(source.file_name().unwrap())).unwrap(),expected);
        assert_eq!(fs::read(clean_game.join("saves/private-world")).unwrap(),b"PRESERVE WORLD");
        assert_eq!(safe_archive::sha256(&source).unwrap(),expected);
        println!("REAL_MOD_COMPLETE {}",json!({"minecraft":complete.minecraft,"mods":complete.mods.iter().map(|m|&m.filename).collect::<Vec<_>>(),"checks":complete_checks,"worldPreserved":true,"sourcePreserved":true,"gameExecuted":false}));
    }
}

#[test]
fn upload_to_missing_instance_folder_has_actionable_error() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Fabric);
    let game = app.store.game(&i.id).unwrap();
    fs::remove_dir_all(&game).unwrap();
    let upload = d.path().join("new.jar");
    fs::write(&upload, jar("fabric", "1.20.1", false)).unwrap();
    let error = app.mod_upload_preview(&i.id, &upload).unwrap_err().to_string();
    assert!(error.contains("instance folder is missing"), "{error}");
    assert!(!game.exists());
}

#[tokio::test]
async fn missing_uploaded_dependency_keeps_mod_and_reports_it_without_touching_world() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let i = instance(&app, Loader::Forge);
    let game = app.store.game(&i.id).unwrap();
    fs::write(game.join("config/existing.cfg"), b"original-config").unwrap();
    fs::write(game.join("saves/private-world"), b"original-world").unwrap();
    let upload = d.path().join("missing-dependency.jar");
    fs::write(&upload, jar("forge", "[1.20.1,1.21)", false)).unwrap();
    let preview = app.mod_upload_preview(&i.id, &upload).unwrap();
    let installed = app
        .import_file_reviewed(&i.id, &upload, "mod", true, preview["sha256"].as_str())
        .await
        .unwrap();
    assert_eq!(installed.mods.len(), 1);
    assert!(game.join("mods/missing-dependency.jar").is_file());
    assert!(mods::scan(&game, &installed).unwrap().iter().any(|c|
        c.level == "error" && c.title == "Missing dependency" && c.detail.contains("client_helper")));
    assert_eq!(
        fs::read(game.join("config/existing.cfg")).unwrap(),
        b"original-config"
    );
    assert_eq!(
        fs::read(game.join("saves/private-world")).unwrap(),
        b"original-world"
    );
    assert!(upload.is_file());
}

#[tokio::test]
async fn cancelled_pack_import_cleans_owned_staging_and_preserves_upload() {
    let d = tempfile::tempdir().unwrap();
    let app = Launcher::new(d.path().join("data")).unwrap();
    let upload = d.path().join("cancelled.zip");
    zip(
        &upload,
        &[("config/original.cfg", b"original-config".to_vec())],
    );
    let original = fs::read(&upload).unwrap();
    let task = app.tasks.begin("pack_import_options", &json!({})).unwrap();
    app.tasks.cancel(&task.id).unwrap();
    let result = launcher_core::tasks::scope(
        task,
        app.pack_import_options(
            &upload,
            None,
            ImportOptions {
                minecraft: Some("1.20.1".into()),
                loader: Some(Loader::Fabric),
                confirmed: true,
                ..Default::default()
            },
        ),
    )
    .await;
    assert!(result.unwrap_err().to_string().contains("cancelled"));
    assert!(app.store.instances().unwrap().is_empty());
    assert_eq!(fs::read(&upload).unwrap(), original);
    assert!(!fs::read_dir(app.store.root.join("downloads"))
        .unwrap()
        .any(|entry| entry
            .unwrap()
            .file_name()
            .to_string_lossy()
            .starts_with("pack-")));
}

#[test]
fn spw_export_roundtrips_with_brand_metadata_and_excludes_private_data() {
    let d=tempfile::tempdir().unwrap();let app=Launcher::new(d.path().join("data")).unwrap();let i=instance(&app,Loader::Fabric);let game=app.store.game(&i.id).unwrap();
    fs::write(game.join("config/display.cfg"),b"display=true").unwrap();fs::write(game.join("config/api.cfg"),b"api_key=PRIVATE_FIXTURE_SECRET").unwrap();fs::write(game.join("saves/private-world"),b"PRIVATE_WORLD_BYTES").unwrap();
    let destination=d.path().join("Friends setup.spw");app.pack_export_options(&i.id,&destination,false).unwrap();
    let reviewed=inspect_pack(&destination,false).unwrap();assert_eq!(reviewed.preview.format,"SPUDZWARE .spw");assert_eq!(reviewed.preview.minecraft,Some(i.minecraft));
    let mut archive=zip::ZipArchive::new(fs::File::open(&destination).unwrap()).unwrap();assert!(archive.by_name("spudzware.pack.json").is_ok());assert!(archive.by_name("modrinth.index.json").is_ok());assert!(archive.by_name("overrides/config/display.cfg").is_ok());assert!(archive.by_name("overrides/config/api.cfg").is_err());assert!(archive.by_name("saves/private-world").is_err());
    assert!(app.pack_export_options(&i.id,&destination,false).is_err());
}
