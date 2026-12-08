//! Official loader adapters share Minecraft's downloader, Java selection, and task lifecycle.
use crate::{java::JavaRuntime, model::Loader, safe_archive::Stage, security::*, tasks, Launcher};
use anyhow::{ensure, Context, Result};
use serde_json::{json, Value};
use std::{
    collections::BTreeMap,
    fs,
    io::Read,
    path::{Path, PathBuf},
    process::Stdio,
    time::{Duration, Instant},
};
pub const CLIENT_LOADERS: [Loader; 5] = [
    Loader::Vanilla,
    Loader::Fabric,
    Loader::Forge,
    Loader::Neoforge,
    Loader::Quilt,
];
pub fn version_name(value: &str) -> Result<()> {
    ensure!(
        !value.is_empty()
            && value.len() <= 128
            && value
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b"._-+".contains(&b)),
        "Invalid loader or Minecraft version"
    );
    safe_relative(value)?;
    Ok(())
}
fn stable(v: &str) -> bool {
    !v.contains("beta") && !v.contains("alpha") && !v.contains("rc")
}
fn neo_prefix(mc: &str) -> Option<String> {
    let p: Vec<_> = mc.split('.').collect();
    if p.iter().any(|p| p.parse::<u32>().is_err()) {
        return None;
    }
    if p.first() == Some(&"1") {
        if p.len() == 2 {
            return Some(format!("{}.0.", p[1]));
        }
        if p.len() == 3 {
            return Some(format!("{}.{}.", p[1], p[2]));
        }
        None
    } else if p.len() >= 2 {
        Some(format!("{mc}."))
    } else {
        None
    }
}
fn xml_versions(text: &str) -> Result<Vec<String>> {
    ensure!(
        !text.contains("<!DOCTYPE") && !text.contains("<!ENTITY"),
        "Unsafe loader metadata"
    );
    let re = regex::Regex::new(r"<version>\s*([^<\s]+)\s*</version>")?;
    let mut v = Vec::new();
    for c in re.captures_iter(text) {
        if version_name(&c[1]).is_ok() {
            v.push(c[1].into());
        }
    }
    ensure!(!v.is_empty(), "Official Maven metadata has no releases");
    Ok(v)
}
fn sort_versions(v: &mut Vec<String>) {
    fn key(s: &str) -> Vec<u64> {
        s.split(|c: char| !c.is_ascii_digit())
            .filter_map(|s| s.parse().ok())
            .collect()
    }
    v.sort_by(|a, b| key(b).cmp(&key(a)).then_with(|| b.cmp(a)));
    v.dedup();
}
pub async fn releases(app: &Launcher, mc: &str, family: &Loader) -> Result<Vec<Value>> {
    if *family != Loader::Vanilla {
        version_name(mc)?;
    }
    let mut versions = match family {
        Loader::Vanilla => return Ok(Vec::new()),
        Loader::Fabric | Loader::Quilt => {
            let (base, api) = if *family == Loader::Fabric {
                ("https://meta.fabricmc.net", "v2")
            } else {
                ("https://meta.quiltmc.org", "v3")
            };
            let items = app
                .downloads
                .json::<Value>(&format!("{base}/{api}/versions/loader/{mc}"))
                .await?;
            return Ok(items.as_array().context("Invalid loader metadata")?.iter().filter_map(|v|v["loader"]["version"].as_str().filter(|s|version_name(s).is_ok()).map(|s|json!({"version":s,"stable":v["loader"]["stable"].as_bool().unwrap_or_else(||stable(s))}))).collect());
        }
        Loader::Forge => {
            let minor = mc
                .split('.')
                .nth(1)
                .and_then(|s| s.parse::<u32>().ok())
                .unwrap_or(0);
            ensure!(
                !mc.starts_with("1.") || minor >= 13,
                "Legacy Forge installers before Minecraft 1.13 are not supported"
            );
            let all = app
                .downloads
                .json::<Value>(
                    "https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.json",
                )
                .await?;
            let prefix = format!("{mc}-");
            all[mc]
                .as_array()
                .context("No official Forge release for this Minecraft version")?
                .iter()
                .filter_map(|v| {
                    v.as_str()
                        .and_then(|s| s.strip_prefix(&prefix))
                        .filter(|s| version_name(s).is_ok())
                        .map(str::to_string)
                })
                .collect()
        }
        Loader::Neoforge => {
            let legacy = mc == "1.20.1";
            let project = if legacy { "forge" } else { "neoforge" };
            let xml=app.downloads.text(&format!("https://maven.neoforged.net/releases/net/neoforged/{project}/maven-metadata.xml")).await?;
            let prefix = if legacy {
                format!("{mc}-")
            } else {
                neo_prefix(mc)
                    .context("NeoForge has no version mapping for this Minecraft release")?
            };
            xml_versions(&xml)?
                .into_iter()
                .filter_map(|s| {
                    if legacy {
                        s.strip_prefix(&prefix).map(str::to_string)
                    } else if s.starts_with(&prefix) {
                        Some(s)
                    } else {
                        None
                    }
                })
                .collect()
        }
    };
    sort_versions(&mut versions);
    Ok(versions
        .into_iter()
        .map(|v| json!({"stable":stable(&v),"version":v}))
        .collect())
}
pub async fn options(app: &Launcher, mc: &str) -> Result<Value> {
    // Some official version IDs contain spaces. Vanilla uses Mojang's exact
    // ID; mod loader registries retain their stricter identifier validation.
    ensure!(safe_relative(mc)?.components().count() == 1, "Invalid Minecraft version");
    let choices=futures_util::future::join_all(CLIENT_LOADERS.iter().map(|family|async move{match releases(app,mc,family).await{Ok(v)=>{let supported=*family==Loader::Vanilla||!v.is_empty();json!({"loader":family,"versions":v,"supported":supported,"reason":if supported{None}else{Some("No official release is available for this Minecraft version".to_string())}})},Err(e)=>json!({"loader":family,"versions":[],"supported":false,"reason":crate::security::redact(&e.to_string(),&[])})}})).await;
    Ok(json!(choices))
}
pub async fn choose(
    app: &Launcher,
    mc: &str,
    family: &Loader,
    requested: Option<&str>,
) -> Result<Option<String>> {
    if *family == Loader::Vanilla {
        ensure!(requested.is_none(), "Vanilla has no loader version");
        return Ok(None);
    }
    let versions = releases(app, mc, family).await?;
    let version = if let Some(v) = requested {
        version_name(v)?;
        ensure!(
            versions.iter().any(|s| s["version"].as_str() == Some(v)),
            "The selected loader release is not available for Minecraft {mc}"
        );
        v.into()
    } else {
        versions
            .iter()
            .find(|v| v["stable"].as_bool() == Some(true))
            .or_else(|| versions.first())
            .and_then(|v| v["version"].as_str())
            .context("No compatible official loader release is available")?
            .into()
    };
    Ok(Some(version))
}
pub async fn java(app: &Launcher, major: u32) -> Result<JavaRuntime> {
    let root = app.store.root.clone();
    let found = tasks::blocking(move || {
        crate::java::detect(&root)
            .into_iter()
            .find(|j| j.major == major)
    })
    .await?;
    if let Some(j) = found {
        Ok(j)
    } else {
        app.install_java(major).await
    }
}
pub async fn run_installer(
    app: &Launcher,
    jar: &Path,
    major: u32,
    directory: &Path,
    args: &[String],
) -> Result<()> {
    let mut arguments = vec!["-jar".to_string(), jar.to_string_lossy().into_owned()];
    arguments.extend_from_slice(args);
    run_java(app, major, directory, &arguments).await
}
async fn run_java(app: &Launcher, major: u32, directory: &Path, args: &[String]) -> Result<()> {
    let runtime = java(app, major).await?;
    tasks::stage("Running the verified official loader installer")?;
    let log = app
        .store
        .root
        .join("logs")
        .join(format!("loader-install-{}.log", uuid::Uuid::new_v4()));
    fs::create_dir_all(log.parent().unwrap())?;
    let output = fs::OpenOptions::new()
        .create_new(true)
        .write(true)
        .open(&log)?;
    let mut command = tokio::process::Command::new(&runtime.path);
    command
        .arg("-Djava.awt.headless=true")
        .args(args)
        .current_dir(directory)
        .stdin(Stdio::null())
        .stdout(Stdio::from(output.try_clone()?))
        .stderr(Stdio::from(output))
        .kill_on_drop(true);
    #[cfg(windows)]
    command.creation_flags(0x08000000);
    let mut child = command
        .spawn()
        .context("The official loader installer could not be started")?;
    let start = Instant::now();
    loop {
        if let Err(e) = tasks::check() {
            let _ = child.kill().await;
            let _ = child.wait().await;
            return Err(e);
        }
        if start.elapsed() > Duration::from_secs(300)
            || fs::metadata(&log)
                .map(|m| m.len() > 16 * 1024 * 1024)
                .unwrap_or(false)
        {
            let _ = child.kill().await;
            let _ = child.wait().await;
            anyhow::bail!(
                "Loader installation exceeded its time or output limit. Retry or check the loader installation log."
            );
        }
        if let Some(status) = child.try_wait()? {
            ensure!(
                status.success(),
                "Official loader installation failed; inspect {}",
                log.display()
            );
            return Ok(());
        }
        tokio::time::sleep(Duration::from_millis(150)).await;
    }
}
async fn installer(app: &Launcher, mc: &str, family: &Loader, version: &str) -> Result<PathBuf> {
    let url = match family {
        Loader::Forge => format!(
            "https://maven.minecraftforge.net/net/minecraftforge/forge/{mc}-{version}/forge-{mc}-{version}-installer.jar"
        ),
        Loader::Neoforge => {
            let legacy = mc == "1.20.1";
            let project = if legacy { "forge" } else { "neoforge" };
            let version = if legacy {
                format!("{mc}-{version}")
            } else {
                version.into()
            };
            format!(
                "https://maven.neoforged.net/releases/net/neoforged/{project}/{version}/{project}-{version}-installer.jar"
            )
        }
        _ => anyhow::bail!("Unsupported installer family"),
    };
    let sha1 = app
        .downloads
        .text(&format!("{url}.sha1"))
        .await?
        .trim()
        .to_string();
    ensure!(
        sha1.len() == 40 && sha1.bytes().all(|b| b.is_ascii_hexdigit()),
        "Official loader checksum is invalid"
    );
    app.downloads
        .fetch(
            &url,
            &BTreeMap::from([("sha1".into(), sha1)]),
            "Official loader installer",
        )
        .await
}
fn jar_json(jar: &Path, name: &str) -> Result<Value> {
    let mut zip = zip::ZipArchive::new(fs::File::open(jar)?)?;
    let f = zip.by_name(name)?;
    ensure!(
        f.size() <= 4 * 1024 * 1024,
        "Official loader manifest is too large"
    );
    let mut bytes = Vec::new();
    f.take(4 * 1024 * 1024 + 1).read_to_end(&mut bytes)?;
    ensure!(
        bytes.len() <= 4 * 1024 * 1024,
        "Official loader manifest is too large"
    );
    Ok(serde_json::from_slice(&bytes)?)
}
async fn prefetch(
    app: &Launcher,
    jar: &Path,
    stage: &Path,
    profile: &Value,
    version: &Value,
) -> Result<()> {
    let mut zip = zip::ZipArchive::new(fs::File::open(jar)?)?;
    for root in [profile, version] {
        if let Some(libs) = root["libraries"].as_array() {
            for lib in libs {
                tasks::check()?;
                let a = &lib["downloads"]["artifact"];
                let Some(path) = a["path"].as_str() else {
                    continue;
                };
                let target = safe_join(&stage.join("libraries"), path)?;
                let hashes = a["sha1"]
                    .as_str()
                    .map(|s| BTreeMap::from([("sha1".into(), s.into())]))
                    .unwrap_or_default();
                if let Some(url) = a["url"].as_str().filter(|s| !s.is_empty()) {
                    app.downloads.to(url, &hashes, &target, path).await?;
                } else if let Ok(mut f) = zip.by_name(&format!("maven/{path}")) {
                    ensure!(
                        f.size() <= 512 * 1024 * 1024,
                        "Embedded loader library is too large"
                    );
                    fs::create_dir_all(target.parent().unwrap())?;
                    let mut out = fs::File::create(&target)?;
                    std::io::copy(&mut f, &mut out)?;
                    verify(&target, &hashes)?;
                }
            }
        }
    }
    Ok(())
}
pub fn copy_libraries(from: &Path, to: &Path) -> Result<()> {
    let mut count = 0;
    let mut total = 0u64;
    for entry in walkdir::WalkDir::new(from).follow_links(false) {
        tasks::check()?;
        let e = entry?;
        ensure!(
            !e.file_type().is_symlink(),
            "Official loader output contains a link"
        );
        if !e.file_type().is_file() {
            continue;
        }
        count += 1;
        total = total
            .checked_add(e.metadata()?.len())
            .context("Loader output size overflow")?;
        ensure!(
            count <= 50_000 && total <= 4 * 1024 * 1024 * 1024,
            "Official loader output exceeded its size limit"
        );
        let relative = e
            .path()
            .strip_prefix(from)?
            .to_str()
            .context("Invalid loader output path")?
            .replace('\\', "/");
        let target = safe_join(to, &relative)?;
        fs::create_dir_all(target.parent().unwrap())?;
        let hash = crate::safe_archive::sha256(e.path())?;
        if target.is_file()
            && verify(&target, &BTreeMap::from([("sha256".into(), hash.clone())])).is_ok()
        {
            continue;
        }
        atomic_copy(e.path(), &target)?;
        verify(&target, &BTreeMap::from([("sha256".into(), hash)]))?;
    }
    Ok(())
}
fn resolve_processor(
    value: &str,
    values: &BTreeMap<String, String>,
    stage: &Path,
) -> Result<String> {
    let mut result = value.to_string();
    let tokens = regex::Regex::new(r"\{([A-Z_]+)\}")?;
    for _ in 0..8 {
        if !tokens.is_match(&result) {
            break;
        }
        let mut next = result.clone();
        for capture in tokens.captures_iter(&result) {
            let replacement = values
                .get(&capture[1])
                .with_context(|| format!("Unknown official installer variable {}", &capture[1]))?;
            next = next.replace(&capture[0], replacement);
        }
        result = next;
    }
    ensure!(
        !tokens.is_match(&result),
        "Recursive official installer variables"
    );
    if let Some(coordinate) = result.strip_prefix('[').and_then(|v| v.strip_suffix(']')) {
        return Ok(safe_join(
            &stage.join("libraries"),
            &crate::minecraft::maven_path(coordinate)?,
        )?
        .to_string_lossy()
        .into_owned());
    }
    if result.starts_with('\'') && result.ends_with('\'') && result.len() >= 2 {
        result = result[1..result.len() - 1].to_string();
    }
    if result.starts_with("/data/") {
        return Ok(safe_join(stage, result.trim_start_matches('/'))?
            .to_string_lossy()
            .into_owned());
    }
    ensure!(
        result.len() <= 8192 && !result.contains('\0'),
        "Invalid official processor argument"
    );
    Ok(result)
}
fn processor_main(jar: &Path) -> Result<String> {
    let mut zip = zip::ZipArchive::new(fs::File::open(jar)?)?;
    let file = zip.by_name("META-INF/MANIFEST.MF")?;
    ensure!(
        file.size() <= 64 * 1024,
        "Official processor manifest is too large"
    );
    let mut text = String::new();
    file.take(64 * 1024 + 1).read_to_string(&mut text)?;
    let main = text
        .lines()
        .find_map(|line| line.strip_prefix("Main-Class: "))
        .context("Official processor main class is missing")?
        .trim()
        .to_string();
    ensure!(
        !main.is_empty()
            && main
                .bytes()
                .all(|c| c.is_ascii_alphanumeric() || b"._$".contains(&c)),
        "Invalid official processor main class"
    );
    Ok(main)
}
/// Execute the signed-by-checksum official installer recipe without giving a
/// Java processor responsibility for unverified network downloads.
async fn process_official(
    app: &Launcher,
    jar: &Path,
    stage: &Path,
    profile: &Value,
    base: &Value,
    mc: &str,
    server: bool,
) -> Result<()> {
    let side = if server { "server" } else { "client" };
    let mut values = BTreeMap::from([
        ("ROOT".into(), stage.to_string_lossy().into_owned()),
        (
            "LIBRARY_DIR".into(),
            stage.join("libraries").to_string_lossy().into_owned(),
        ),
        ("INSTALLER".into(), jar.to_string_lossy().into_owned()),
        ("SIDE".into(), side.to_string()),
        ("MINECRAFT_VERSION".into(), mc.to_string()),
        (
            "MINECRAFT_JAR".into(),
            if server {
                stage.join("server.jar")
            } else {
                stage.join("versions").join(mc).join(format!("{mc}.jar"))
            }
            .to_string_lossy()
            .into_owned(),
        ),
    ]);
    if let Some(data) = profile["data"].as_object() {
        ensure!(
            data.len() <= 128,
            "Official installer has too many variables"
        );
        for (key, value) in data {
            if let Some(text) = value[side].as_str() {
                values.insert(key.clone(), text.to_string());
            }
        }
    }
    // Installer resources are authenticated by the installer JAR checksum. They
    // remain in our private stage; generated scripts are never run.
    {
        let mut zip = zip::ZipArchive::new(fs::File::open(jar)?)?;
        let mut total = 0u64;
        for index in 0..zip.len() {
            let mut entry = zip.by_index(index)?;
            if !entry.name().starts_with("data/") || entry.is_dir() {
                continue;
            }
            total += entry.size();
            ensure!(
                total <= 512 * 1024 * 1024 && entry.size() <= 128 * 1024 * 1024,
                "Official installer resources exceed the size limit"
            );
            let path = safe_join(stage, entry.name())?;
            fs::create_dir_all(path.parent().unwrap())?;
            let mut output = fs::OpenOptions::new()
                .write(true)
                .create_new(true)
                .open(path)?;
            std::io::copy(&mut entry, &mut output)?;
        }
    }
    let processors = profile["processors"]
        .as_array()
        .context("Official installer has no processor recipe")?;
    ensure!(
        processors.len() <= 128,
        "Official installer has too many processors"
    );
    let major = base["javaVersion"]["majorVersion"].as_u64().unwrap_or(8) as u32;
    for processor in processors {
        tasks::check()?;
        if let Some(sides) = processor["sides"].as_array() {
            if !sides.iter().any(|s| s.as_str() == Some(side)) {
                continue;
            }
        }
        let raw = processor["args"]
            .as_array()
            .context("Official processor arguments are missing")?;
        ensure!(
            raw.len() <= 256,
            "Official processor has too many arguments"
        );
        let args: Vec<String> = raw
            .iter()
            .map(|value| {
                resolve_processor(
                    value
                        .as_str()
                        .context("Invalid official processor argument")?,
                    &values,
                    stage,
                )
            })
            .collect::<Result<_>>()?;
        let task = args
            .windows(2)
            .find(|a| a[0] == "--task")
            .map(|a| a[1].as_str());
        if task == Some("DOWNLOAD_MOJMAPS") {
            let argument = |name: &str| {
                args.windows(2)
                    .find(|a| a[0] == name)
                    .map(|a| a[1].as_str())
                    .with_context(|| format!("Official mapping processor is missing {name}"))
            };
            ensure!(
                argument("--version")? == mc && argument("--side")? == side,
                "Official mapping processor targets a different game or side"
            );
            let output = PathBuf::from(argument("--output")?);
            ensure!(
                output.starts_with(stage),
                "Official mapping output escapes staging"
            );
            let artifact = &base["downloads"][format!("{side}_mappings")];
            let hash = artifact["sha1"]
                .as_str()
                .context("Official Minecraft mappings checksum is missing")?;
            ensure!(
                hash.len() == 40 && hash.bytes().all(|b| b.is_ascii_hexdigit()),
                "Invalid Minecraft mapping checksum"
            );
            app.downloads
                .to(
                    artifact["url"]
                        .as_str()
                        .context("Official Minecraft mappings URL is missing")?,
                    &BTreeMap::from([("sha1".into(), hash.into())]),
                    &output,
                    "Official Minecraft mappings",
                )
                .await?;
            ensure!(
                !args.iter().any(|a| a == "--sanitize"),
                "This installer requires a mapping conversion that is not supported. Choose another official loader release"
            );
        } else {
            let coordinate = processor["jar"]
                .as_str()
                .context("Official processor JAR is missing")?;
            let executable = safe_join(
                &stage.join("libraries"),
                &crate::minecraft::maven_path(coordinate)?,
            )?;
            ensure!(
                executable.is_file(),
                "Official processor library is missing: {coordinate}"
            );
            let mut classpath = vec![executable.clone()];
            if let Some(libraries) = processor["classpath"].as_array() {
                ensure!(
                    libraries.len() <= 256,
                    "Official processor classpath is too large"
                );
                for library in libraries {
                    let coordinate = library.as_str().context("Invalid processor library")?;
                    let file = safe_join(
                        &stage.join("libraries"),
                        &crate::minecraft::maven_path(coordinate)?,
                    )?;
                    ensure!(
                        file.is_file(),
                        "Official processor dependency is missing: {coordinate}"
                    );
                    classpath.push(file);
                }
            }
            let mut command = vec![
                "-cp".into(),
                std::env::join_paths(classpath)?
                    .to_string_lossy()
                    .into_owned(),
                processor_main(&executable)?,
            ];
            command.extend(args);
            run_java(app, major.max(17), stage, &command).await?;
        }
        if let Some(outputs) = processor["outputs"].as_object() {
            for (path, hash) in outputs {
                let path = PathBuf::from(resolve_processor(path, &values, stage)?);
                ensure!(
                    path.starts_with(stage),
                    "Official processor output escapes staging"
                );
                let hash = resolve_processor(
                    hash.as_str().context("Invalid processor checksum")?,
                    &values,
                    stage,
                )?;
                verify(&path, &BTreeMap::from([("sha1".into(), hash)]))?;
            }
        }
    }
    Ok(())
}
pub async fn install_official(
    app: &Launcher,
    mc: &str,
    family: &Loader,
    version: &str,
    base: &Value,
    server: bool,
) -> Result<Stage> {
    version_name(mc)?;
    version_name(version)?;
    let stage = Stage::new(&app.store.root, "loader")?;
    let jar = installer(app, mc, family, version).await?;
    let profile = jar_json(&jar, "install_profile.json")?;
    ensure!(
        profile["minecraft"].as_str() == Some(mc),
        "The official loader installer targets a different Minecraft version"
    );
    let version_json = jar_json(&jar, "version.json")?;
    let kind = if server { "server" } else { "client" };
    let artifact = &base["downloads"][kind];
    let path = stage.0.join("versions").join(mc).join(format!("{mc}.jar"));
    app.downloads
        .to(
            artifact["url"]
                .as_str()
                .context("Minecraft download missing")?,
            &BTreeMap::from([(
                "sha1".into(),
                artifact["sha1"]
                    .as_str()
                    .context("Minecraft checksum missing")?
                    .into(),
            )]),
            &path,
            "Minecraft for the official loader installer",
        )
        .await?;
    atomic_write(&path.with_extension("json"), &serde_json::to_vec(base)?)?;
    atomic_write(
        &stage.0.join("launcher_profiles.json"),
        b"{\"profiles\":{}}",
    )?;
    // New server installers look for the Mojang server in this exact path.
    if server {
        fs::copy(&path, stage.0.join("server.jar"))?;
    }
    prefetch(app, &jar, &stage.0, &profile, &version_json).await?;
    process_official(app, &jar, &stage.0, &profile, base, mc, server).await?;
    if !server {
        let id = version_json["id"]
            .as_str()
            .context("Official launch profile ID is missing")?;
        version_name(id)?;
        atomic_write(
            &stage.0.join("versions").join(id).join(format!("{id}.json")),
            &serde_json::to_vec(&version_json)?,
        )?;
    }
    Ok(stage)
}
pub async fn client_profile(
    app: &Launcher,
    mc: &str,
    family: &Loader,
    version: &str,
    base: &Value,
) -> Result<Value> {
    if matches!(family, Loader::Fabric | Loader::Quilt) {
        let (base, api) = if *family == Loader::Fabric {
            ("https://meta.fabricmc.net", "v2")
        } else {
            ("https://meta.quiltmc.org", "v3")
        };
        let mut profile: Value = app
            .downloads
            .json(&format!(
                "{base}/{api}/versions/loader/{mc}/{version}/profile/json"
            ))
            .await?;
        let libraries = profile["libraries"]
            .as_array_mut()
            .context("Official loader libraries are missing")?;
        let total = libraries.len();
        for (number, library) in libraries.iter_mut().enumerate() {
            tasks::progress(
                "Verifying official loader library metadata",
                number as u64,
                total as u64,
                "libraries",
            )?;
            let path = match library["downloads"]["artifact"]["path"].as_str() {
                Some(path) => path.to_string(),
                None => crate::minecraft::maven_path(
                    library["name"]
                        .as_str()
                        .context("Official library coordinate missing")?,
                )?,
            };
            safe_relative(&path)?;
            let url = library["downloads"]["artifact"]["url"]
                .as_str()
                .filter(|url| !url.is_empty())
                .map(str::to_string)
                .unwrap_or_else(|| {
                    format!(
                        "{}/{}",
                        library["url"]
                            .as_str()
                            .unwrap_or("https://libraries.minecraft.net/")
                            .trim_end_matches('/'),
                        path
                    )
                });
            allowed_url(&url)?;
            let hash = match library["downloads"]["artifact"]["sha1"].as_str() {
                Some(hash) => hash.to_string(),
                None => app
                    .downloads
                    .text(&format!("{url}.sha1"))
                    .await?
                    .trim()
                    .to_string(),
            };
            ensure!(
                hash.len() == 40 && hash.bytes().all(|b| b.is_ascii_hexdigit()),
                "Official loader library checksum is invalid"
            );
            if !library["downloads"].is_object() {
                library["downloads"] = json!({});
            }
            library["downloads"]["artifact"] = json!({"path":path,"url":url,"sha1":hash});
        }
        return Ok(profile);
    }
    let stage = install_official(app, mc, family, version, base, false).await?;
    let mut found = Vec::new();
    for entry in walkdir::WalkDir::new(stage.0.join("versions"))
        .max_depth(3)
        .follow_links(false)
    {
        let e = entry?;
        if e.file_type().is_file() && e.path().extension().and_then(|s| s.to_str()) == Some("json")
        {
            let value: Value = serde_json::from_slice(&read_metadata(e.path())?)?;
            if value["inheritsFrom"].as_str() == Some(mc) && value["mainClass"].is_string() {
                found.push(value);
            }
        }
    }
    ensure!(
        found.len() == 1,
        "Official loader installer did not produce a unique matching launch profile"
    );
    copy_libraries(
        &stage.0.join("libraries"),
        &app.store.root.join("downloads/libraries"),
    )?;
    Ok(found.remove(0))
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn neo_versions_map_to_minecraft_minor_and_patch() {
        assert_eq!(neo_prefix("1.21.1").as_deref(), Some("21.1."));
        assert_eq!(neo_prefix("1.21").as_deref(), Some("21.0."));
        assert_eq!(neo_prefix("1.20.6").as_deref(), Some("20.6."));
        assert_eq!(neo_prefix("26.1").as_deref(), Some("26.1."));
        assert_eq!(neo_prefix("snapshot"), None);
    }
    #[test]
    fn maven_parser_rejects_entities_and_unsafe_versions() {
        assert!(xml_versions("<!DOCTYPE x><version>1.2</version>").is_err());
        assert_eq!(
            xml_versions(
                "<metadata><version>../unsafe</version><version>21.1.200</version></metadata>"
            )
            .unwrap(),
            vec!["21.1.200"]
        );
        assert!(version_name("../file").is_err());
    }
    #[test]
    fn release_sort_is_numeric() {
        let mut v = vec!["47.2.9".into(), "47.2.10".into()];
        sort_versions(&mut v);
        assert_eq!(v[0], "47.2.10");
    }
}
