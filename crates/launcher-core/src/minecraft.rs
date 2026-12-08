use crate::{model::*, security::*, Launcher};
use anyhow::{ensure, Context, Result};
use futures_util::{stream, StreamExt, TryStreamExt};
use serde_json::{json, Value};
use std::{collections::BTreeMap, fs, path::Path};

pub fn os() -> &'static str {
    if cfg!(windows) {
        "windows"
    } else if cfg!(target_os = "macos") {
        "osx"
    } else {
        "linux"
    }
}
pub fn rules_allow(item: &Value, features: &BTreeMap<String, bool>) -> bool {
    let Some(rules) = item["rules"].as_array() else {
        return true;
    };
    let mut allowed = false;
    for rule in rules {
        let mut matches = true;
        if let Some(name) = rule["os"]["name"].as_str() {
            matches &= name == os();
        }
        if let Some(arch) = rule["os"]["arch"].as_str() {
            matches &=
                arch == std::env::consts::ARCH || (arch == "x86" && cfg!(target_arch = "x86"));
        }
        if let Some(pattern) = rule["os"]["version"].as_str() {
            matches &= regex::Regex::new(pattern)
                .ok()
                .map(|r| r.is_match(&sysinfo::System::os_version().unwrap_or_default()))
                .unwrap_or(false);
        }
        if let Some(f) = rule["features"].as_object() {
            for (key, value) in f {
                matches &=
                    features.get(key).copied().unwrap_or(false) == value.as_bool().unwrap_or(false);
            }
        }
        if matches {
            allowed = rule["action"].as_str() == Some("allow");
        }
    }
    allowed
}
pub fn maven_path(coordinate: &str) -> Result<String> {
    let (base, extension) = coordinate.split_once('@').unwrap_or((coordinate, "jar"));
    let parts: Vec<_> = base.split(':').collect();
    ensure!(
        parts.len() == 3 || parts.len() == 4,
        "Invalid library coordinate"
    );
    for p in &parts {
        ensure!(
            !p.is_empty() && !p.contains(['/', '\\']),
            "Invalid library coordinate"
        );
    }
    let classifier = parts.get(3).map(|c| format!("-{c}")).unwrap_or_default();
    let path = format!(
        "{}/{}/{}/{}-{}{}.{}",
        parts[0].replace('.', "/"),
        parts[1],
        parts[2],
        parts[1],
        parts[2],
        classifier,
        extension
    );
    safe_relative(&path)?;
    Ok(path)
}
pub(crate) fn artifact(lib: &Value) -> Result<Option<(String, String, BTreeMap<String, String>)>> {
    if !rules_allow(lib, &BTreeMap::new()) {
        return Ok(None);
    }
    if let Some(a) = lib["downloads"]["artifact"].as_object() {
        let path = a
            .get("path")
            .and_then(Value::as_str)
            .context("Library path missing")?
            .to_string();
        safe_relative(&path)?;
        let url = a
            .get("url")
            .and_then(Value::as_str)
            .context("Library URL missing")?
            .to_string();
        let hashes = a
            .get("sha1")
            .and_then(Value::as_str)
            .map(|s| BTreeMap::from([("sha1".into(), s.into())]))
            .unwrap_or_default();
        return Ok(Some((path, url, hashes)));
    }
    if lib.get("downloads").is_some() {
        return Ok(None);
    }
    let path = maven_path(lib["name"].as_str().context("Library name missing")?)?;
    let base = lib["url"]
        .as_str()
        .unwrap_or("https://libraries.minecraft.net/");
    Ok(Some((
        path.clone(),
        format!("{}/{path}", base.trim_end_matches('/')),
        BTreeMap::new(),
    )))
}
pub fn substitute(input: &str, vars: &BTreeMap<String, String>) -> Result<String> {
    let mut out = input.to_string();
    for (k, v) in vars {
        out = out.replace(&format!("${{{k}}}"), v);
    }
    ensure!(
        !out.contains("${"),
        "Unsupported Minecraft launch argument: {input}"
    );
    Ok(out)
}
pub fn arguments(
    values: &Value,
    vars: &BTreeMap<String, String>,
    features: &BTreeMap<String, bool>,
) -> Result<Vec<String>> {
    let mut out = Vec::new();
    if let Some(a) = values.as_array() {
        for arg in a {
            if let Some(s) = arg.as_str() {
                out.push(substitute(s, vars)?);
            } else if rules_allow(arg, features) {
                if let Some(s) = arg["value"].as_str() {
                    out.push(substitute(s, vars)?);
                } else if let Some(items) = arg["value"].as_array() {
                    for s in items {
                        out.push(substitute(
                            s.as_str().context("Malformed game argument")?,
                            vars,
                        )?);
                    }
                }
            }
        }
    }
    Ok(out)
}

fn honor_bootstrap_client_exclusion(
    loader: &Loader,
    main_class: Option<&str>,
    version_name: &str,
    client: &Path,
    jvm: &mut [String],
) {
    if !matches!(loader, Loader::Forge | Loader::Neoforge)
        || main_class != Some("cpw.mods.bootstraplauncher.BootstrapLauncher")
    {
        return;
    }
    let Some(cached_name) = client.file_name().and_then(|name| name.to_str()) else {
        return;
    };
    let official_name = format!("{version_name}.jar");
    for arg in jvm {
        let Some(list) = arg.strip_prefix("-DignoreList=") else {
            continue;
        };
        // BootstrapLauncher matches filename prefixes. An official profile that
        // excludes <version>.jar must also exclude our cache's name for that JAR,
        // or it becomes a second Minecraft module beside Forge's patched game.
        if list.split(',').any(|prefix| prefix == official_name)
            && !list
                .split(',')
                .any(|prefix| !prefix.is_empty() && cached_name.starts_with(prefix))
        {
            arg.push(',');
            arg.push_str(cached_name);
        }
    }
}

fn merge_profile(mut base: Value, profile: Value) -> Result<Value> {
    if let Some(main) = profile.get("mainClass") {
        base["mainClass"] = main.clone();
    }
    let libraries = base["libraries"]
        .as_array_mut()
        .context("Missing Minecraft libraries")?;
    if let Some(extra) = profile["libraries"].as_array() {
        for lib in extra {
            let key = lib["name"]
                .as_str()
                .unwrap_or("")
                .split(':')
                .take(2)
                .collect::<Vec<_>>()
                .join(":");
            libraries.retain(|l| {
                l["name"]
                    .as_str()
                    .unwrap_or("")
                    .split(':')
                    .take(2)
                    .collect::<Vec<_>>()
                    .join(":")
                    != key
            });
            libraries.push(lib.clone());
        }
    }
    for kind in ["jvm", "game"] {
        if let Some(extra) = profile["arguments"][kind].as_array() {
            if !base["arguments"][kind].is_array() {
                base["arguments"][kind] = json!([]);
            }
            base["arguments"][kind]
                .as_array_mut()
                .context("Malformed loader arguments")?
                .extend(extra.clone());
        }
    }
    if let Some(old) = profile["minecraftArguments"].as_str() {
        base["minecraftArguments"] = json!(old);
    }
    Ok(base)
}
fn legacy_game_assets(metadata: &Value, game: &std::path::Path, shared: &std::path::Path) -> std::path::PathBuf {
    let index = metadata["assetIndex"]["id"].as_str()
        .or_else(|| metadata["assets"].as_str())
        .unwrap_or("legacy");
    if index == "pre-1.6" {
        game.join("resources")
    } else {
        shared.join("assets/virtual").join(index)
    }
}

impl Launcher {
    pub async fn versions(&self) -> Result<Value> {
        let cache = self.store.root.join("cache/version-manifest.json");
        match self
            .downloads
            .json::<Value>("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
            .await
        {
            Ok(v) => {
                atomic_write(&cache, &serde_json::to_vec(&v)?)?;
                Ok(v)
            }
            Err(error) => {
                if cache.is_file() {
                    Ok(serde_json::from_slice(&read_metadata(&cache)?)?)
                } else {
                    Err(error.context(
                        "Minecraft version list is unavailable. Check the connection and retry.",
                    ))
                }
            }
        }
    }
    pub(crate) async fn metadata(&self, version: &str) -> Result<Value> {
        crate::tasks::stage("Reading official Minecraft version metadata")?;
        let manifest = self.versions().await?;
        let item = manifest["versions"]
            .as_array()
            .context("Malformed version manifest")?
            .iter()
            .find(|v| v["id"].as_str() == Some(version))
            .context("Minecraft version is not in the official manifest")?;
        let url = item["url"].as_str().context("Version URL missing")?;
        let hashes = item["sha1"]
            .as_str()
            .map(|h| BTreeMap::from([("sha1".into(), h.into())]))
            .unwrap_or_default();
        let file = self
            .downloads
            .fetch(url, &hashes, &format!("Minecraft {version} metadata"))
            .await?;
        Ok(serde_json::from_slice(&read_metadata(&file)?)?)
    }
    pub async fn loaders(&self, minecraft: &str) -> Result<Value> {
        crate::loaders::options(self, minecraft).await
    }
    pub fn validate_ram(&self, ram: u64) -> Result<()> {
        let mut memory=sysinfo::System::new();
        memory.refresh_memory();
        let total = memory.total_memory() / 1024 / 1024;
        let max = total.saturating_sub(1536).min(65536).max(512);
        ensure!(
            ram >= 512 && ram <= max,
            "Choose between 512 MB and {max} MB so the operating system retains enough memory"
        );
        Ok(())
    }
    pub async fn create_instance(&self, r: CreateInstance) -> Result<Instance> {
        let i=self.create_instance_draft(r).await?; self.instance_install(&i.id).await
    }
    pub async fn repair_instance(&self,id:&str)->Result<Instance>{self.instance_install(id).await}
    pub(crate) async fn install_files_into(
        &self,
        i: &mut Instance,
        mut metadata: Value,
        game: std::path::PathBuf,
        commit: bool,
    ) -> Result<()> {
        crate::tasks::stage(
            "Verifying the selected Minecraft account before downloading game files",
        )?;
        let settings = self.store.settings()?;
        let account_id = settings.selected_account.as_deref()
            .context("Sign in with Microsoft before downloading Minecraft Java. SPUDZWARE must verify ownership first.")?;
        let (_, token) = self.account_token(account_id).await?;
        drop(zeroize::Zeroizing::new(token));
        crate::tasks::component_begin("minecraft")?;
        crate::tasks::stage("Downloading and verifying the Minecraft client")?;
        let client = &metadata["downloads"]["client"];
        let url = client["url"]
            .as_str()
            .context("This historical version has no supported client download")?;
        let hashes = BTreeMap::from([(
            "sha1".into(),
            client["sha1"]
                .as_str()
                .context("Client checksum missing")?
                .into(),
        )]);
        let shared = self.store.root.join("downloads");
        let client_path = safe_join(&shared, &format!("versions/{}/client.jar", i.minecraft))?;
        self.downloads
            .to(
                url,
                &hashes,
                &client_path,
                &format!("Minecraft {}", i.minecraft),
            )
            .await?;
        crate::tasks::component_complete("minecraft",false)?;
        crate::tasks::component_begin("loader")?;
        if i.loader != Loader::Vanilla {
            crate::tasks::stage("Resolving and installing the selected mod loader")?;
            let chosen =
                crate::loaders::choose(self, &i.minecraft, &i.loader, i.loader_version.as_deref())
                    .await?
                    .context("Loader version missing")?;
            i.loader_version = Some(chosen.clone());
            let profile =
                crate::loaders::client_profile(self, &i.minecraft, &i.loader, &chosen, &metadata)
                    .await?;
            metadata = merge_profile(metadata, profile)?;
        }
        crate::tasks::component_complete("loader",false)?;
        crate::tasks::component_begin("libraries")?;
        let libraries = metadata["libraries"]
            .as_array()
            .context("Version libraries missing")?;
        let mut files = Vec::new();
        let mut natives = Vec::new();
        for lib in libraries {
            if let Some((path, url, hash)) = artifact(lib)? {
                files.push((
                    safe_join(&shared.join("libraries"), &path)?,
                    url,
                    hash,
                    path,
                ));
            }
            if !rules_allow(lib, &BTreeMap::new()) {
                continue;
            }
            if let Some(class) = lib["natives"][os()].as_str() {
                let class = class.replace(
                    "${arch}",
                    if cfg!(target_pointer_width = "64") {
                        "64"
                    } else {
                        "32"
                    },
                );
                let a = &lib["downloads"]["classifiers"][class];
                if let (Some(path), Some(url)) = (a["path"].as_str(), a["url"].as_str()) {
                    let destination = safe_join(&shared.join("libraries"), path)?;
                    let hash = a["sha1"]
                        .as_str()
                        .map(|h| BTreeMap::from([("sha1".into(), h.into())]))
                        .unwrap_or_default();
                    natives.push(destination.clone());
                    files.push((destination, url.into(), hash, path.into()));
                }
            }
        }
        let library_total = files.len() as u64;
        let done = std::sync::atomic::AtomicU64::new(0);
        crate::tasks::progress(
            "Downloading and verifying libraries",
            0,
            library_total,
            "files",
        )?;
        stream::iter(files.into_iter().map(|(path, url, hash, label)| {
            let done = &done;
            async move {
                if url.is_empty() {
                    ensure!(
                        path.is_file(),
                        "Loader processor output is missing: {label}"
                    );
                    verify(&path, &hash)?;
                } else {
                    self.downloads.to(&url, &hash, &path, &label).await?;
                }
                crate::tasks::progress(
                    "Downloading and verifying libraries",
                    done.fetch_add(1, std::sync::atomic::Ordering::SeqCst) + 1,
                    library_total,
                    "files",
                )
            }
        }))
        .buffer_unordered(6)
        .try_collect::<Vec<_>>()
        .await?;
        crate::tasks::component_complete("libraries",false)?;
        crate::tasks::component_begin("natives")?;
        crate::tasks::stage("Extracting native libraries")?;
        let native_dir = game.join("natives");
        crate::tasks::blocking(move || -> Result<()> {
            for path in natives {
                crate::tasks::check()?;
                extract_zip(&path, &native_dir)?;
            }
            let _ = fs::remove_dir_all(native_dir.join("META-INF"));
            Ok(())
        })
        .await??;
        crate::tasks::component_complete("natives",false)?;
        crate::tasks::component_begin("assets")?;
        if let Some(url) = metadata["assetIndex"]["url"].as_str() {
            let index_id = metadata["assetIndex"]["id"]
                .as_str()
                .context("Asset index ID missing")?;
            let index_path =
                safe_join(&shared.join("assets"), &format!("indexes/{index_id}.json"))?;
            let hashes = metadata["assetIndex"]["sha1"]
                .as_str()
                .map(|h| BTreeMap::from([("sha1".into(), h.into())]))
                .unwrap_or_default();
            self.downloads
                .to(url, &hashes, &index_path, "Minecraft asset index")
                .await?;
            let index: Value = serde_json::from_slice(&read_metadata(&index_path)?)?;
            let assets = index["objects"]
                .as_object()
                .context("Asset objects missing")?;
            let mut work = Vec::new();
            for (name, v) in assets {
                let hash = v["hash"].as_str().context("Asset checksum missing")?;
                ensure!(
                    hash.len() == 40 && hash.chars().all(|c| c.is_ascii_hexdigit()),
                    "Invalid asset checksum"
                );
                let url = format!(
                    "https://resources.download.minecraft.net/{}/{hash}",
                    &hash[..2]
                );
                let output = shared.join("assets/objects").join(&hash[..2]).join(hash);
                work.push((
                    name.clone(),
                    url,
                    output,
                    BTreeMap::from([("sha1".into(), hash.into())]),
                ));
            }
            let asset_total = work.len() as u64;
            let done = std::sync::atomic::AtomicU64::new(0);
            crate::tasks::progress(
                "Downloading and verifying Minecraft assets",
                0,
                asset_total,
                "files",
            )?;
            let downloaded: Vec<_> =
                stream::iter(work.into_iter().map(|(name, url, path, hash)| {
                    let done = &done;
                    async move {
                        self.downloads.to(&url, &hash, &path, &name).await?;
                        crate::tasks::progress(
                            "Downloading and verifying Minecraft assets",
                            done.fetch_add(1, std::sync::atomic::Ordering::SeqCst) + 1,
                            asset_total,
                            "files",
                        )?;
                        Ok::<_, anyhow::Error>((name, path))
                    }
                }))
                .buffer_unordered(8)
                .try_collect()
                .await?;
            if index["virtual"].as_bool() == Some(true)
                || index["map_to_resources"].as_bool() == Some(true)
            {
                for (name, path) in downloaded {
                    if index["virtual"].as_bool() == Some(true) {
                        let out = safe_join(&shared.join("assets/virtual").join(index_id), &name)?;
                        fs::create_dir_all(out.parent().context("Missing destination directory")?)?;
                        fs::copy(&path, out)?;
                    }
                    if index["map_to_resources"].as_bool() == Some(true) {
                        let out = safe_join(&game.join("resources"), &name)?;
                        fs::create_dir_all(out.parent().context("Missing destination directory")?)?;
                        fs::copy(&path, out)?;
                    }
                }
            }
        }
        if let Some(url) = metadata["logging"]["client"]["file"]["url"].as_str() {
            let f = &metadata["logging"]["client"]["file"];
            let path = safe_join(
                &shared.join("logging"),
                f["id"].as_str().context("Logging filename missing")?,
            )?;
            let hashes = f["sha1"]
                .as_str()
                .map(|h| BTreeMap::from([("sha1".into(), h.into())]))
                .unwrap_or_default();
            self.downloads
                .to(url, &hashes, &path, "Minecraft logging configuration")
                .await?;
        }
        crate::tasks::component_complete("assets",false)?;
        if commit {
            crate::tasks::commit("Saving verified launch configuration")?;
        } else {
            crate::tasks::stage("Saving staged launch configuration")?;
        }
        atomic_write(
            &game.join("launch.json"),
            &serde_json::to_vec_pretty(&metadata)?,
        )?;
        Ok(())
    }
    pub fn launch_arguments(
        &self,
        i: &Instance,
        account: &Account,
        token: &str,
        server: Option<&str>,
    ) -> Result<(Vec<String>, Vec<String>)> {
        self.launch_arguments_target(i, account, token, server, None)
    }
    pub(crate) fn launch_arguments_target(
        &self, i: &Instance, account: &Account, token: &str,
        server: Option<&str>, world: Option<&str>,
    ) -> Result<(Vec<String>, Vec<String>)> {
        ensure!(server.is_none() || world.is_none(), "Choose a world or server, not both");
        let game = self.store.game(&i.id)?;
        let metadata: Value = serde_json::from_slice(
            &read_metadata(&game.join("launch.json"))
                .context("Minecraft metadata is missing. Repair the instance.")?,
        )?;
        let shared = self.store.root.join("downloads");
        let mut classpath = Vec::new();
        for lib in metadata["libraries"]
            .as_array()
            .context("Library metadata missing")?
        {
            if let Some((path, _, _)) = artifact(lib)? {
                let path = safe_join(&shared.join("libraries"), &path)?;
                ensure!(
                    path.is_file(),
                    "A Minecraft library is missing. Repair this instance."
                );
                classpath.push(path.to_string_lossy().into_owned());
            }
        }
        let client = safe_join(&shared, &format!("versions/{}/client.jar", i.minecraft))?;
        ensure!(
            client.is_file(),
            "Minecraft client is missing. Repair the instance."
        );
        classpath.push(client.to_string_lossy().into());
        let sep = if cfg!(windows) { ";" } else { ":" };
        let mut vars = BTreeMap::from([
            ("auth_player_name".into(), account.username.clone()),
            ("auth_uuid".into(), account.minecraft_profile_id.clone().context("Verified Minecraft profile missing")?),
            ("auth_access_token".into(), token.into()),
            (
                "auth_session".into(),
                format!("token:{token}:{}", account.minecraft_profile_id.as_deref().context("Verified Minecraft profile missing")?),
            ),
            ("auth_xuid".into(), String::new()),
            (
                "clientid".into(),
                // Account authorization uses the securely saved grant origin.
                // Optional public launch metadata must not invalidate a valid
                // session when the development override has been cleared.
                crate::microsoft_config::MicrosoftConfig::resolve(&self.store.settings()?)
                    .map(|config| config.client_id)
                    .unwrap_or_default(),
            ),
            ("user_type".into(), "msa".into()),
            ("user_properties".into(), "{}".into()),
            ("version_name".into(), i.minecraft.clone()),
            (
                "version_type".into(),
                metadata["type"].as_str().unwrap_or("release").into(),
            ),
            ("game_directory".into(), game.to_string_lossy().into()),
            (
                "assets_root".into(),
                shared.join("assets").to_string_lossy().into(),
            ),
            (
                "assets_index_name".into(),
                metadata["assetIndex"]["id"]
                    .as_str()
                    .unwrap_or(&i.minecraft)
                    .into(),
            ),
            (
                "game_assets".into(),
                legacy_game_assets(&metadata, &game, &shared).to_string_lossy().into(),
            ),
            (
                "natives_directory".into(),
                game.join("natives").to_string_lossy().into(),
            ),
            ("classpath".into(), classpath.join(sep)),
            ("classpath_separator".into(), sep.into()),
            (
                "library_directory".into(),
                shared.join("libraries").to_string_lossy().into(),
            ),
            ("launcher_name".into(), "SPUDZWARE".into()),
            ("launcher_version".into(), env!("CARGO_PKG_VERSION").into()),
            ("resolution_width".into(), "1280".into()),
            ("resolution_height".into(), "720".into()),
        ]);
        let mut features = BTreeMap::new();
        if let Some(address) = server {
            vars.insert("quickPlayMultiplayer".into(), address.into());
            features.insert("is_quick_play_multiplayer".into(), true);
            features.insert("has_quick_plays_support".into(), true);
            vars.insert(
                "quickPlayPath".into(),
                game.join("quickplay.json").to_string_lossy().into(),
            );
        }
        if let Some(folder) = world {
            self.validate_world_target(i, folder)?;
            vars.insert("quickPlaySingleplayer".into(), folder.into());
            vars.insert("quickPlayPath".into(), game.join("quickplay.json").to_string_lossy().into());
            features.insert("is_quick_play_singleplayer".into(), true);
            features.insert("has_quick_plays_support".into(), true);
        }
        let memory = self.launch_memory_plan(i)?;
        let mut jvm = vec![
            format!("-Xms{}M", memory.initial_heap_mb),
            format!("-Xmx{}M", memory.maximum_heap_mb),
        ];
        if metadata["arguments"]["jvm"].is_array() {
            jvm.extend(arguments(&metadata["arguments"]["jvm"], &vars, &features)?);
            honor_bootstrap_client_exclusion(
                &i.loader,
                metadata["mainClass"].as_str(),
                &i.minecraft,
                &client,
                &mut jvm,
            );
        } else {
            jvm.extend([
                format!("-Djava.library.path={}", game.join("natives").display()),
                "-cp".into(),
                classpath.join(sep),
            ]);
        }
        for arg in &i.jvm_args {
            ensure!(
                !arg.starts_with("-Xmx") && !arg.starts_with("-Xms") && !arg.contains('\0'),
                "Configure memory with the RAM control, not custom JVM arguments"
            );
        }
        jvm.extend(i.jvm_args.clone());
        if let Some(arg) = metadata["logging"]["client"]["argument"].as_str() {
            let file = metadata["logging"]["client"]["file"]["id"]
                .as_str()
                .context("Logging ID missing")?;
            jvm.push(arg.replace(
                "${path}",
                &shared.join("logging").join(file).to_string_lossy(),
            ));
        }
        jvm.push(
            metadata["mainClass"]
                .as_str()
                .context("Minecraft main class missing")?
                .into(),
        );
        let mut args = if metadata["arguments"]["game"].is_array() {
            arguments(&metadata["arguments"]["game"], &vars, &features)?
        } else {
            shlex::split(
                metadata["minecraftArguments"]
                    .as_str()
                    .context("Game arguments missing")?,
            )
            .context("Malformed legacy arguments")?
            .into_iter()
            .map(|s| substitute(&s, &vars))
            .collect::<Result<Vec<_>>>()?
        };
        if server.is_some() && !args.iter().any(|s| s == "--quickPlayMultiplayer") {
            // Older clients require manual connection; do not manufacture unsupported arguments.
            self.notice("This Minecraft version opens normally. Select Multiplayer to connect to the saved server.");
        }
        if let Some(folder) = world {
            ensure!(args.windows(2).any(|pair| pair[0] == "--quickPlaySingleplayer" && pair[1] == folder), "This version did not provide direct-world launch arguments. Open Minecraft and select Singleplayer instead.");
        }
        jvm.shrink_to_fit();
        args.shrink_to_fit();
        Ok((jvm, args))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pre_16_launchwrapper_reads_the_resources_we_install() {
        let game = std::path::Path::new("instance");
        let shared = std::path::Path::new("downloads");
        assert_eq!(
            legacy_game_assets(&json!({"assetIndex":{"id":"pre-1.6"}}), game, shared),
            game.join("resources")
        );
        assert_eq!(
            legacy_game_assets(&json!({"assets":"legacy"}), game, shared),
            shared.join("assets/virtual/legacy")
        );
    }
    const BOOTSTRAP: Option<&str> = Some("cpw.mods.bootstraplauncher.BootstrapLauncher");

    #[test]
    fn forge_profile_excludes_the_cached_client_from_bootstrap_modules() {
        // 1.19.2 / Forge 43.4.0 supplies this argument in its installer profile.
        let raw = json!(["-cp", "${classpath}", "-DignoreList=bootstraplauncher,securejarhandler,asm-commons,asm-util,asm-analysis,asm-tree,asm,JarJarFileSystems,client-extra,fmlcore,javafmllanguage,lowcodelanguage,mclanguage,forge-,${version_name}.jar"]);
        let classpath = "libraries/forge-runtime.jar;versions/1.19.2/client.jar";
        let vars = BTreeMap::from([
            ("classpath".into(), classpath.into()),
            ("version_name".into(), "1.19.2".into()),
        ]);
        let mut jvm = arguments(&raw, &vars, &BTreeMap::new()).unwrap();
        let original = jvm.clone();
        let client = Path::new("versions/1.19.2/client.jar");
        honor_bootstrap_client_exclusion(&Loader::Forge, BOOTSTRAP, "1.19.2", client, &mut jvm);
        assert_eq!(&jvm[..2], &original[..2]);
        assert_eq!(jvm[2], format!("{},client.jar", original[2]));
        let fixed = jvm.clone();
        honor_bootstrap_client_exclusion(&Loader::Forge, BOOTSTRAP, "1.19.2", client, &mut jvm);
        assert_eq!(jvm, fixed);
    }

    #[test]
    fn bootstrap_alias_requires_an_explicit_official_client_exclusion() {
        let client = Path::new("versions/1.20.1/client.jar");
        let base = "-DignoreList=asm,client-extra,1.20.1.jar";
        for (loader, main, arg, expected) in [
            (
                Loader::Neoforge, BOOTSTRAP, base,
                "-DignoreList=asm,client-extra,1.20.1.jar,client.jar",
            ),
            (Loader::Fabric, BOOTSTRAP, base, base),
            (Loader::Forge, Some("net.minecraft.client.main.Main"), base, base),
            (
                Loader::Forge, BOOTSTRAP, "-DignoreList=asm,client-extra",
                "-DignoreList=asm,client-extra",
            ),
            (
                Loader::Forge, BOOTSTRAP, "-DignoreList=asm,1.20.1.jar,client.jar",
                "-DignoreList=asm,1.20.1.jar,client.jar",
            ),
        ] {
            let mut jvm = vec![arg.to_owned()];
            honor_bootstrap_client_exclusion(&loader, main, "1.20.1", client, &mut jvm);
            assert_eq!(jvm, vec![expected.to_owned()]);
        }
    }
    #[test]
    fn rule_order_overrides() {
        let v = json!({"rules":[{"action":"allow"},{"action":"disallow","os":{"name":os()}}]});
        assert!(!rules_allow(&v, &BTreeMap::new()));
        assert!(rules_allow(&json!({}), &BTreeMap::new()));
    }
    #[test]
    fn coordinate_classifiers_and_extension() {
        assert_eq!(
            maven_path("org.example:thing:1.2:natives@zip").unwrap(),
            "org/example/thing/1.2/thing-1.2-natives.zip"
        );
        assert!(maven_path("a:b:../c").is_err());
    }
    #[test]
    fn substitutions_do_not_use_a_shell() {
        let m = BTreeMap::from([("token".into(), "$(echo secret)".into())]);
        assert_eq!(substitute("${token}", &m).unwrap(), "$(echo secret)");
        assert!(substitute("${unknown}", &m).is_err());
    }
}
