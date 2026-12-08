//! Server installs use official artifacts in isolated staging; uploaded scripts never become entry points.
use crate::{
    diagnostics::MutexExt,
    java::JavaRuntime,
    local_host::ServerSettings,
    model::Loader,
    safe_archive::{self, Stage},
    security::*,
    tasks, Launcher,
};
use anyhow::{ensure, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    collections::BTreeMap,
    fs,
    path::{Path, PathBuf},
};
#[derive(Clone, Serialize, Deserialize)]
pub struct Selection {
    pub minecraft: String,
    pub software: String,
    pub loader_version: Option<String>,
}
#[derive(Clone, Serialize, Deserialize)]
pub struct ServerInstall {
    pub minecraft: String,
    pub software: String,
    pub loader_version: Option<String>,
    pub java_major: u32,
    pub entry: String,
    pub files: BTreeMap<String, String>,
}
pub fn approved_entry(root: &Path, entry: &Path) -> Result<()> {
    ensure!(
        [
            "paper.jar",
            "server.jar",
            "fabric-server-launch.jar",
            "quilt-server-launch.jar",
            "spudzware-server-args.txt"
        ]
        .iter()
        .any(|name| root.join(name) == entry),
        "The server process entry point is not controlled by the launcher"
    );
    safe_join(
        root,
        entry
            .file_name()
            .and_then(|s| s.to_str())
            .context("Invalid server entry point")?,
    )?;
    Ok(())
}
pub fn family(settings: &ServerSettings) -> Result<Loader> {
    serde_json::from_value(json!(settings.software))
        .context("This server software has no mod-loader adapter")
}
fn unavailable(mc: &str, family: &Loader) -> Option<&'static str> {
    if *family == Loader::Forge
        && mc.starts_with("1.")
        && mc
            .split('.')
            .nth(1)
            .and_then(|part| part.parse::<u32>().ok())
            .unwrap_or(0)
            < 17
    {
        Some("Forge Local Hosting requires Minecraft 1.17 or newer; older server installers do not provide the controlled argument-file entry point")
    } else {
        None
    }
}
fn official_server_download<'a>(metadata: &'a Value, minecraft: &str) -> Result<(&'a str, &'a str)> {
    let server = &metadata["downloads"]["server"];
    let url = server["url"].as_str().filter(|url| !url.is_empty()).with_context(|| {
        format!("Mojang does not provide a server download for Minecraft {minecraft}. You can still create a client instance for it.")
    })?;
    let sha1 = server["sha1"]
        .as_str()
        .filter(|hash| hash.len() == 40 && hash.bytes().all(|byte| byte.is_ascii_hexdigit()))
        .context("Minecraft server checksum missing or invalid")?;
    Ok((url, sha1))
}

pub async fn options(app: &Launcher, mc: &str) -> Result<Value> {
    let metadata = app.metadata(mc).await?;
    if let Err(reason) = official_server_download(&metadata, mc) {
        let reason = reason.to_string();
        return Ok(json!(["vanilla", "fabric", "forge", "neoforge", "quilt"].map(|loader| {
            json!({"loader": loader, "versions": [], "supported": false, "reason": reason})
        })));
    }
    let mut choices = crate::loaders::options(app, mc).await?;
    for choice in choices
        .as_array_mut()
        .context("Invalid server loader registry")?
    {
        let family: Loader = serde_json::from_value(choice["loader"].clone())?;
        if let Some(reason) = unavailable(mc, &family) {
            choice["supported"] = json!(false);
            choice["versions"] = json!([]);
            choice["reason"] = json!(reason);
        }
    }
    Ok(choices)
}
pub fn selection(root: &Path, settings: &ServerSettings) -> Result<Option<Selection>> {
    let path = safe_join(root, "spudzware-loader-selection.json")?;
    if !path.exists() {
        return Ok(None);
    }
    let value: Selection = serde_json::from_slice(&read_metadata(&path)?)?;
    if value.minecraft != settings.minecraft_version || value.software != settings.software {
        return Ok(None);
    }
    if let Some(v) = &value.loader_version {
        crate::loaders::version_name(v)?;
    }
    Ok(Some(value))
}
pub fn save_selection(
    root: &Path,
    settings: &ServerSettings,
    version: Option<String>,
) -> Result<()> {
    if let Some(v) = &version {
        crate::loaders::version_name(v)?;
    }
    atomic_write(
        &safe_join(root, "spudzware-loader-selection.json")?,
        &serde_json::to_vec(&Selection {
            minecraft: settings.minecraft_version.clone(),
            software: settings.software.clone(),
            loader_version: version,
        })?,
    )
}
pub async fn choose(
    app: &Launcher,
    settings: &ServerSettings,
    requested: Option<&str>,
) -> Result<Option<String>> {
    if settings.software == "paper" {
        ensure!(requested.is_none(), "Paper has no mod-loader release");
        return Ok(None);
    }
    let family = family(settings)?;
    if let Some(reason) = unavailable(&settings.minecraft_version, &family) {
        anyhow::bail!(reason);
    }
    let metadata = app.metadata(&settings.minecraft_version).await?;
    official_server_download(&metadata, &settings.minecraft_version)?;
    crate::loaders::choose(app, &settings.minecraft_version, &family, requested).await
}
pub fn read_install(root: &Path) -> Result<Option<ServerInstall>> {
    let path = safe_join(root, "spudzware-server-install.json")?;
    if !path.exists() {
        return Ok(None);
    }
    let value: ServerInstall = serde_json::from_slice(&read_metadata(&path)?)?;
    approved_entry(root, &root.join(&value.entry))?;
    ensure!(
        value.files.len() <= 50_000 && value.files.contains_key(&value.entry),
        "Invalid server installation inventory"
    );
    for (path, hash) in &value.files {
        safe_relative(path)?;
        ensure!(
            hash.len() == 64 && hash.bytes().all(|b| b.is_ascii_hexdigit()),
            "Invalid server installation checksum"
        );
    }
    Ok(Some(value))
}
fn verify_install(root: &Path, installation: &ServerInstall) -> Result<()> {
    for (path, hash) in &installation.files {
        tasks::check()?;
        verify(
            &safe_join(root, path)?,
            &BTreeMap::from([("sha256".into(), hash.clone())]),
        )?;
    }
    Ok(())
}
async fn lightweight_installer(app: &Launcher, family: &Loader) -> Result<PathBuf> {
    let (base, api, host, prefix) = if *family == Loader::Fabric {
        (
            "https://meta.fabricmc.net",
            "v2",
            "maven.fabricmc.net",
            "/net/fabricmc/fabric-installer/",
        )
    } else {
        (
            "https://meta.quiltmc.org",
            "v3",
            "maven.quiltmc.org",
            "/repository/release/org/quiltmc/quilt-installer/",
        )
    };
    let installers: Value = app
        .downloads
        .json(&format!("{base}/{api}/versions/installer"))
        .await?;
    let selected = installers
        .as_array()
        .context("Invalid official installer list")?
        .iter()
        .find(|v| v["stable"].as_bool().unwrap_or(true))
        .context("No official server installer is available")?;
    let url = selected["url"]
        .as_str()
        .context("Official installer URL missing")?;
    let parsed = allowed_url(url)?;
    ensure!(
        parsed.host_str() == Some(host)
            && parsed.path().starts_with(prefix)
            && parsed.path().ends_with(".jar"),
        "Official metadata returned an unexpected installer"
    );
    let hash = app
        .downloads
        .text(&format!("{url}.sha1"))
        .await?
        .trim()
        .to_string();
    ensure!(
        hash.len() == 40 && hash.bytes().all(|b| b.is_ascii_hexdigit()),
        "The official installer checksum is invalid"
    );
    app.downloads
        .fetch(
            url,
            &BTreeMap::from([("sha1".into(), hash)]),
            "Official server loader installer",
        )
        .await
}
async fn prefetch_lightweight(
    app: &Launcher,
    directory: &Path,
    mc: &str,
    family: &Loader,
    version: &str,
) -> Result<BTreeMap<String, String>> {
    let (base, api) = if *family == Loader::Fabric {
        ("https://meta.fabricmc.net", "v2")
    } else {
        ("https://meta.quiltmc.org", "v3")
    };
    let profile: Value = app
        .downloads
        .json(&format!(
            "{base}/{api}/versions/loader/{mc}/{version}/server/json"
        ))
        .await?;
    let mut expected = BTreeMap::new();
    for lib in profile["libraries"]
        .as_array()
        .context("Official server library manifest missing")?
    {
        let path = match lib["downloads"]["artifact"]["path"].as_str() {
            Some(path) => path.to_string(),
            None => crate::minecraft::maven_path(
                lib["name"]
                    .as_str()
                    .context("Server library coordinate missing")?,
            )?,
        };
        let url = lib["downloads"]["artifact"]["url"]
            .as_str()
            .map(str::to_string)
            .unwrap_or_else(|| {
                format!(
                    "{}/{}",
                    lib["url"]
                        .as_str()
                        .unwrap_or("https://libraries.minecraft.net/")
                        .trim_end_matches('/'),
                    path
                )
            });
        let hash = if let Some(hash) = lib["downloads"]["artifact"]["sha1"].as_str() {
            hash.into()
        } else {
            app.downloads
                .text(&format!("{url}.sha1"))
                .await?
                .trim()
                .to_string()
        };
        ensure!(
            hash.len() == 40 && hash.bytes().all(|b| b.is_ascii_hexdigit()),
            "Official server library checksum is invalid"
        );
        expected.insert(format!("libraries/{path}"), hash.clone());
        app.downloads
            .to(
                &url,
                &BTreeMap::from([("sha1".into(), hash)]),
                &safe_join(&directory.join("libraries"), &path)?,
                &path,
            )
            .await?;
    }
    Ok(expected)
}
pub struct Prepared {
    pub stage: Stage,
    pub install: ServerInstall,
}
pub async fn prepare_directory(
    app: &Launcher,
    settings: &ServerSettings,
    requested: Option<&str>,
) -> Result<Prepared> {
    settings.supported()?;
    ensure!(
        settings.software != "paper",
        "Paper uses its existing verified installer"
    );
    let mc = &settings.minecraft_version;
    let family = family(settings)?;
    let metadata = app.metadata(mc).await?;
    let (server_url, server_sha1) = official_server_download(&metadata, mc)?;
    if let Some(reason) = unavailable(mc, &family) {
        anyhow::bail!(reason);
    }
    let version = crate::loaders::choose(app, mc, &family, requested).await?;
    let major = metadata["javaVersion"]["majorVersion"]
        .as_u64()
        .unwrap_or(8) as u32;
    let stage;
    let entry;
    if matches!(family, Loader::Forge | Loader::Neoforge) {
        stage = crate::loaders::install_official(
            app,
            mc,
            &family,
            version.as_deref().context("Loader release missing")?,
            &metadata,
            true,
        )
        .await?;
        let suffix = if cfg!(windows) {
            "win_args.txt"
        } else {
            "unix_args.txt"
        };
        let args: Vec<_> = walkdir::WalkDir::new(stage.0.join("libraries"))
            .follow_links(false)
            .into_iter()
            .filter_map(|e| e.ok())
            .filter(|e| e.file_type().is_file() && e.file_name().to_str() == Some(suffix))
            .map(|e| e.path().to_path_buf())
            .collect();
        ensure!(
            args.len() == 1,
            "The official server installer did not produce a unique argument file"
        );
        let data = read_metadata(&args[0])?;
        ensure!(
            data.len() <= 64 * 1024 && !data.contains(&0),
            "Official server arguments are invalid"
        );
        let text = std::str::from_utf8(&data)?;
        ensure!(
            !text.lines().any(|l| l.trim_start().starts_with('@')),
            "Nested server argument files are not supported"
        );
        entry = "spudzware-server-args.txt".to_string();
        atomic_write(&stage.0.join(&entry), &data)?;
    } else {
        stage = Stage::new(&app.store.root, "server-loader")?;
        app.downloads
            .to(
                server_url,
                &BTreeMap::from([("sha1".into(), server_sha1.into())]),
                &stage.0.join("server.jar"),
                "Official Minecraft server",
            )
            .await?;
        if family == Loader::Vanilla {
            entry = "server.jar".into();
        } else {
            let loader = version
                .as_deref()
                .context("Server loader release missing")?;
            let hashes = prefetch_lightweight(app, &stage.0, mc, &family, loader).await?;
            let jar = lightweight_installer(app, &family).await?;
            let args = if family == Loader::Fabric {
                vec![
                    "server".into(),
                    "-dir".into(),
                    stage.0.to_string_lossy().into(),
                    "-mcversion".into(),
                    mc.clone(),
                    "-loader".into(),
                    loader.into(),
                    "-downloadMinecraft".into(),
                ]
            } else {
                vec![
                    "install".into(),
                    "server".into(),
                    mc.clone(),
                    loader.into(),
                    "--download-server".into(),
                    format!("--install-dir=\"{}\"", stage.0.display()),
                ]
            };
            crate::loaders::run_installer(app, &jar, major.max(17), &stage.0, &args).await?;
            for (path, hash) in hashes {
                verify(
                    &safe_join(&stage.0, &path)?,
                    &BTreeMap::from([("sha1".into(), hash)]),
                )?;
            }
            verify(
                &stage.0.join("server.jar"),
                &BTreeMap::from([("sha1".into(), server_sha1.into())]),
            )?;
            entry = if family == Loader::Fabric {
                "fabric-server-launch.jar"
            } else {
                "quilt-server-launch.jar"
            }
            .into();
            ensure!(
                stage.0.join(&entry).is_file(),
                "Official server installer did not generate the expected launcher JAR"
            );
        }
    }
    approved_entry(&stage.0, &stage.0.join(&entry))?;
    let mut files = BTreeMap::new();
    let mut total = 0u64;
    for category in [entry.as_str(), "server.jar", "libraries", "versions"] {
        let directory = stage.0.join(category);
        if !directory.exists() {
            continue;
        }
        for entry in walkdir::WalkDir::new(directory).follow_links(false) {
            let e = entry?;
            ensure!(
                !e.file_type().is_symlink(),
                "Official server output contains a link"
            );
            if e.file_type().is_file() {
                let relative = e
                    .path()
                    .strip_prefix(&stage.0)?
                    .to_str()
                    .context("Invalid server output path")?
                    .replace('\\', "/");
                safe_relative(&relative)?;
                total = total
                    .checked_add(e.metadata()?.len())
                    .context("Server installation size overflow")?;
                ensure!(
                    files.len() < 50_000
                        && total <= safe_archive::MAX_TOTAL
                        && e.metadata()?.len() <= safe_archive::MAX_FILE,
                    "Server installation exceeds its file or size limit"
                );
                files.insert(relative, safe_archive::sha256(e.path())?);
            }
        }
    }
    let install = ServerInstall {
        minecraft: mc.clone(),
        software: settings.software.clone(),
        loader_version: version,
        java_major: major,
        entry,
        files,
    };
    atomic_write(
        &stage.0.join("spudzware-server-install.json"),
        &serde_json::to_vec_pretty(&install)?,
    )?;
    Ok(Prepared { stage, install })
}
pub fn copy_prepared(prepared: &Prepared, directory: &Path) -> Result<()> {
    for (path, hash) in &prepared.install.files {
        tasks::check()?;
        let target = safe_join(directory, path)?;
        fs::create_dir_all(target.parent().unwrap())?;
        fs::copy(safe_join(&prepared.stage.0, path)?, &target)?;
        verify(&target, &BTreeMap::from([("sha256".into(), hash.clone())]))?;
    }
    atomic_write(
        &safe_join(directory, "spudzware-server-install.json")?,
        &serde_json::to_vec_pretty(&prepared.install)?,
    )?;
    Ok(())
}
fn commit_prepared(prepared: Prepared, directory: &Path) -> Result<()> {
    let rollback = prepared.stage.0.join("rollback");
    fs::create_dir_all(&rollback)?;
    let mut paths: Vec<_> = prepared.install.files.keys().cloned().collect();
    paths.push("spudzware-server-install.json".into());
    let mut swapped = Vec::new();
    tasks::commit("Committing the verified server loader installation")?;
    let result = (|| -> Result<()> {
        for path in paths {
            let source = safe_join(&prepared.stage.0, &path)?;
            let destination = safe_join(directory, &path)?;
            fs::create_dir_all(destination.parent().unwrap())?;
            let saved = safe_join(&rollback, &path)?;
            if destination.exists() {
                fs::create_dir_all(saved.parent().unwrap())?;
                fs::rename(&destination, &saved)?;
            }
            swapped.push(path);
            fs::rename(source, &destination)?;
        }
        Ok(())
    })();
    if let Err(error) = result {
        let mut failures = Vec::new();
        for path in swapped.into_iter().rev() {
            let destination = safe_join(directory, &path)?;
            if destination.exists() {
                if let Err(e) = fs::remove_file(&destination) {
                    failures.push(e.to_string());
                }
            }
            let saved = safe_join(&rollback, &path)?;
            if saved.exists() {
                if let Err(e) = fs::rename(saved, destination) {
                    failures.push(e.to_string());
                }
            }
        }
        if !failures.is_empty() {
            let recovery = directory
                .join("backups")
                .join(format!("loader-recovery-{}", uuid::Uuid::new_v4()));
            fs::create_dir_all(recovery.parent().unwrap())?;
            if fs::rename(&prepared.stage.0, &recovery).is_err() {
                std::mem::forget(prepared);
            }
            return Err(error.context(format!(
                "The previous server loader files were retained for recovery at {}. {}",
                recovery.display(),
                failures.join("; ")
            )));
        }
        return Err(error.context("Server loader installation was rolled back"));
    }
    Ok(())
}
pub async fn prepare(
    app: &Launcher,
    id: &str,
    settings: &ServerSettings,
) -> Result<(PathBuf, JavaRuntime)> {
    let directory = crate::local_host::server_directory(&app.store.root, id)?;
    let chosen = selection(&directory, settings)?.and_then(|s| s.loader_version);
    let chosen = choose(app, settings, chosen.as_deref()).await?;
    if directory.join("spudzware-pack.json").exists() {
        let pack: crate::pack_workflow::PackRecord =
            serde_json::from_slice(&read_metadata(&directory.join("spudzware-pack.json"))?)?;
        ensure!(
            pack.minecraft == settings.minecraft_version
                && pack.loader == family(settings)?
                && pack.loader_version == chosen,
            "This server's imported pack requires a different Minecraft or loader release. Restore matching settings or create a new hosted server"
        );
    }
    if let Some(installed) = read_install(&directory)? {
        if installed.minecraft == settings.minecraft_version
            && installed.software == settings.software
            && installed.loader_version == chosen
            && verify_install(&directory, &installed).is_ok()
        {
            let runtime = crate::loaders::java(app, installed.java_major).await?;
            return Ok((directory.join(installed.entry), runtime));
        }
    }
    let prepared = prepare_directory(app, settings, chosen.as_deref()).await?;
    let runtime = crate::loaders::java(app, prepared.install.java_major).await?;
    let entry = directory.join(&prepared.install.entry);
    fs::create_dir_all(&directory)?;
    commit_prepared(prepared, &directory)?;
    save_selection(&directory, settings, chosen)?;
    Ok((entry, runtime))
}
impl Launcher {
    pub fn server_pack_info(&self, id: &str) -> Result<Value> {
        let state = self.local_host.state(id)?;
        let directory = crate::local_host::server_directory(&self.store.root, id)?;
        let selected = selection(&directory, &state.server.settings)?;
        let pack = if directory.join("spudzware-pack.json").exists() {
            Some(serde_json::from_slice::<crate::pack_workflow::PackRecord>(
                &read_metadata(&directory.join("spudzware-pack.json"))?,
            )?)
        } else {
            None
        };
        Ok(json!({"loader_version":selected.and_then(|s|s.loader_version),"pack":pack}))
    }
    pub async fn server_pack_create(self: &std::sync::Arc<Self>, p: &Value) -> Result<Value> {
        let path = Path::new(p["path"].as_str().context("Missing modpack upload")?);
        let options: crate::pack_workflow::ImportOptions = serde_json::from_value(p.clone())?;
        let pack = crate::pack_workflow::stage_pack(self, path, &options, true).await?;
        let settings: ServerSettings = serde_json::from_value(p["settings"].clone())?;
        ensure!(
            settings.minecraft_version == pack.minecraft && settings.software == pack.loader.key(),
            "Server settings must match the pack's Minecraft and loader family"
        );
        settings.supported()?;
        let physical = self
            .runtime_cache
            .recover()
            .as_ref()
            .and_then(|v| v["system"]["ram_mb"].as_u64())
            .unwrap_or(0);
        crate::local_host::ram_safety(settings.ram_mb, physical, 0)?;
        let name = p["name"].as_str().context("Enter a server name")?.trim();
        ensure!(
            !name.is_empty() && name.chars().count() <= 48 && !name.chars().any(char::is_control),
            "Enter a server name of up to 48 characters"
        );
        let subdomain = p["subdomain"]
            .as_str()
            .context("Enter a SPUDZWARE subdomain")?;
        crate::local_host::validate_hostname(&format!("{subdomain}.spudzware.net"))?;
        let prepared = prepare_directory(self, &settings, pack.loader_version.as_deref()).await?;
        copy_prepared(&prepared, &pack.game)?;
        save_selection(&pack.game, &settings, pack.loader_version.clone())?;
        crate::pack_workflow::write_record(&pack)?;
        let metadata = self.metadata(&pack.minecraft).await?;
        let profile = crate::model::Instance {
            id: uuid::Uuid::new_v4().to_string(),
            name: name.into(),
            minecraft: pack.minecraft.clone(),
            loader: pack.loader.clone(),
            loader_version: pack.loader_version.clone(),
            status: "ready".into(),
            java_major: metadata["javaVersion"]["majorVersion"]
                .as_u64()
                .unwrap_or(8) as u32,
            ram_mb: settings.ram_mb,
            custom_java: None,
            jvm_args: Vec::new(),
            favorite: false,
            vr: false,
            created_at: crate::model::now(),
            last_played: None,
            playtime_seconds: 0,
            sessions: 0,
            mods: Vec::new(),
            background: None,
        };
        let checks = crate::mods::scan_for(&pack.game, &profile, true)?;
        ensure!(
            !checks.iter().any(|c| c.level == "error"),
            "Server pack has incompatible or missing mods: {}",
            serde_json::to_string(&checks)?
        );
        tasks::commit(
            "Registering the prepared server with ServerPC; this request is not retried",
        )?;
        let host = &self.local_host;
        let (response,account): (crate::local_host::ServerResponse,String)=host.api.request_owned(reqwest::Method::POST,"/api/launcher/local-host/servers",Some(json!({"name":name,"subdomain":subdomain,"settings":settings}))).await.context("The ServerPC creation response was not confirmed. Refresh Local Hosting before retrying; a route may have been created")?;
        response.validate(None)?;
        let id = &response.server.id;
        let _gate = host.gate(id).await;
        let destination = crate::local_host::server_directory(&host.root, id)?;
        ensure!(
            !destination.exists() && !host.states.recover().contains_key(id),
            "ServerPC returned an existing local server UUID; its route and files were retained"
        );
        let result=async {ensure!(response.server.settings.minecraft_version==settings.minecraft_version&&response.server.settings.software==settings.software,"ServerPC returned different Minecraft or server software settings");let directory=crate::local_host::server_directory(&host.root,id)?;ensure!(!directory.exists(),"ServerPC returned a server UUID that already has local files; those files were retained");fs::create_dir_all(directory.parent().unwrap())?;fs::rename(&pack.game,&directory)?;host.apply_record_locked(response.server.clone(),&account)?;host.change(id,|s|{s.message=Some(format!("{} {} is prepared. Match Minecraft {}, {} {}, and this pack version on your client before joining. Accept the Minecraft EULA when you start hosting.",pack.preview.name,pack.preview.version,pack.minecraft,pack.loader.key(),pack.loader_version.as_deref().unwrap_or("vanilla")));});Ok(json!(host.state(id)?))}.await;
        if result.is_err() {
            let deleted: Result<Value> = host
                .api
                .request(
                    reqwest::Method::DELETE,
                    &format!("/api/launcher/local-host/servers/{id}"),
                    None,
                )
                .await;
            if !deleted
                .as_ref()
                .map(|v| v["ok"].as_bool() == Some(true))
                .unwrap_or(false)
            {
                return Err(result.err().unwrap().context(format!("The new public route {id} could not be confirmed removed. Refresh Local Hosting to recover it; prepared local files were retained if committed")));
            }
            let _ = host.persist(id, None, true);
            host.states.recover().remove(id);
            host.disconnect_agent(id);
        }
        result
    }
}
#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hosting_requires_a_verified_official_server_download() {
        let client_only = json!({"downloads": {"client": {"url": "https://example.invalid/client.jar"}}});
        let error = official_server_download(&client_only, "1.0").unwrap_err();
        assert!(error.to_string().contains("Minecraft 1.0"));
        let mut metadata = json!({"downloads": {"server": {"url": "https://example.invalid/server.jar", "sha1": "bad"}}});
        assert!(official_server_download(&metadata, "26.4-snapshot-8").is_err());
        let checksum = "a".repeat(40);
        metadata["downloads"]["server"]["sha1"] = json!(checksum);
        assert_eq!(official_server_download(&metadata, "26.4-snapshot-8").unwrap().1, checksum);
    }
    #[test]
    fn legacy_forge_servers_are_explicitly_unavailable() {
        assert!(unavailable("1.16.5", &Loader::Forge).is_some());
        assert!(unavailable("1.17.1", &Loader::Forge).is_none());
        assert!(unavailable("1.20.1", &Loader::Forge).is_none());
        assert!(unavailable("1.16.5", &Loader::Fabric).is_none());
    }
    #[test]
    fn only_controlled_entry_points_are_accepted() {
        let d = tempfile::tempdir().unwrap();
        assert!(approved_entry(d.path(), &d.path().join("spudzware-server-args.txt")).is_ok());
        assert!(approved_entry(d.path(), &d.path().join("uploaded.jar")).is_err());
        assert!(approved_entry(d.path(), &d.path().join("../server.jar")).is_err());
    }
    #[test]
    fn altered_server_arguments_fail_cached_verification() {
        let d = tempfile::tempdir().unwrap();
        fs::write(d.path().join("spudzware-server-args.txt"), b"trusted").unwrap();
        let install = ServerInstall {
            minecraft: "1.20.1".into(),
            software: "forge".into(),
            loader_version: Some("47.2.0".into()),
            java_major: 17,
            entry: "spudzware-server-args.txt".into(),
            files: BTreeMap::from([(
                "spudzware-server-args.txt".into(),
                safe_archive::sha256(&d.path().join("spudzware-server-args.txt")).unwrap(),
            )]),
        };
        assert!(verify_install(d.path(), &install).is_ok());
        fs::write(
            d.path().join("spudzware-server-args.txt"),
            b"uploaded override",
        )
        .unwrap();
        assert!(verify_install(d.path(), &install).is_err());
    }
}
