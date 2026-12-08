use crate::{diagnostics::MutexExt, security::*, Launcher};
use anyhow::{ensure, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::{
    collections::BTreeMap,
    fs,
    path::{Path, PathBuf},
    process::Command,
};

#[derive(Clone, Serialize, Deserialize)]
pub struct JavaRuntime {
    pub path: String,
    pub major: u32,
    pub vendor: String,
    pub managed: bool,
}
fn executable(root: &Path) -> PathBuf {
    root.join(if cfg!(windows) {
        "bin/java.exe"
    } else {
        "bin/java"
    })
}
pub fn inspect(path: &Path, managed: bool) -> Result<JavaRuntime> {
    use std::{
        io::Read,
        process::Stdio,
        time::{Duration, Instant},
    };
    let mut command = Command::new(path);
    command
        .arg("-version")
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        command.creation_flags(0x08000000);
    }
    let mut child = command
        .spawn()
        .context("Java could not be started. Choose a valid Java executable.")?;
    let (send, receive) = std::sync::mpsc::channel();
    let stdout = child.stdout.take();
    let stderr = child.stderr.take();
    for pipe in [
        stdout.map(|p| Box::new(p) as Box<dyn Read + Send>),
        stderr.map(|p| Box::new(p) as Box<dyn Read + Send>),
    ]
    .into_iter()
    .flatten()
    {
        let send = send.clone();
        std::thread::spawn(move || {
            let mut bytes = Vec::new();
            let _ = pipe.take(64 * 1024).read_to_end(&mut bytes);
            let _ = send.send(bytes);
        });
    }
    drop(send);
    let start = Instant::now();
    let status = loop {
        if let Some(status) = child.try_wait()? {
            break status;
        }
        if start.elapsed() > Duration::from_secs(3) {
            let _ = child.kill();
            let _ = child.wait();
            anyhow::bail!("Java did not respond within 3 seconds. Check the selected executable.");
        }
        std::thread::sleep(Duration::from_millis(15));
    };
    ensure!(status.success(), "Java returned an error");
    let mut text = String::new();
    for _ in 0..2 {
        if let Ok(bytes) = receive.recv_timeout(Duration::from_millis(150)) {
            text.push_str(&String::from_utf8_lossy(&bytes));
        }
    }
    let re = regex::Regex::new(r#"version\s+"(?:1\.)?(\d+)"#)?;
    let major = re.captures(&text).context("Unrecognized Java version")?[1].parse()?;
    Ok(JavaRuntime {
        path: path.to_string_lossy().into(),
        major,
        vendor: text.lines().next().unwrap_or("Java").into(),
        managed,
    })
}
pub fn detect(root: &Path) -> Vec<JavaRuntime> {
    let mut candidates = Vec::new();
    if let Ok(home) = std::env::var("JAVA_HOME") {
        candidates.push((executable(Path::new(&home)), false));
    }
    if let Some(path) = std::env::var_os("PATH") {
        for p in std::env::split_paths(&path) {
            candidates.push((
                p.join(if cfg!(windows) { "java.exe" } else { "java" }),
                false,
            ));
        }
    }
    let mut roots = vec![(root.join("java"), true)];
    if cfg!(windows) {
        for var in ["ProgramFiles", "ProgramFiles(x86)"] {
            if let Ok(p) = std::env::var(var) {
                for sub in ["Java", "Eclipse Adoptium", "Microsoft"] {
                    roots.push((PathBuf::from(&p).join(sub), false));
                }
            }
        }
    } else {
        roots.push((PathBuf::from("/usr/lib/jvm"), false));
        roots.push((PathBuf::from("/Library/Java/JavaVirtualMachines"), false));
    }
    for (base, managed) in roots {
        for entry in walkdir::WalkDir::new(base)
            .max_depth(6)
            .follow_links(false)
            .into_iter()
            .filter_map(|e| e.ok())
        {
            if entry.file_type().is_file()
                && (entry.file_name() == "java" || entry.file_name() == "java.exe")
            {
                candidates.push((entry.path().to_path_buf(), managed));
            }
        }
    }
    let mut seen = std::collections::HashSet::new();
    let mut runtimes = Vec::new();
    let deadline = std::time::Instant::now();
    for (path, managed) in candidates {
        if deadline.elapsed() > std::time::Duration::from_secs(8) {
            break;
        }
        if let Ok(real) = path.canonicalize() {
            if seen.insert(real.clone()) {
                if let Ok(java) = inspect(&real, managed) {
                    runtimes.push(java);
                }
            }
        }
    }
    runtimes.sort_by_key(|j| (std::cmp::Reverse(j.major), !j.managed));
    runtimes
}
impl Launcher {
    pub fn java_for(&self, i: &crate::model::Instance) -> Result<JavaRuntime> {
        if let Some(path) = &i.custom_java {
            let runtime = inspect(Path::new(path), false)?;
            ensure!(
                runtime.major == i.java_major,
                "This instance requires Java {}; the selected runtime is Java {}",
                i.java_major,
                runtime.major
            );
            return Ok(runtime);
        }
        let mut runtimes = self.cached_java();
        if runtimes.is_empty() {
            runtimes = detect(&self.store.root);
        }
        let runtime = runtimes
            .into_iter()
            .find(|j| j.major == i.java_major)
            .with_context(|| {
                format!(
                    "Java {} is required. Install it or run Detect Java Again in Settings → Java.",
                    i.java_major
                )
            })?;
        inspect(Path::new(&runtime.path), runtime.managed)
    }
    pub async fn install_java(&self, major: u32) -> Result<JavaRuntime> {
        crate::tasks::stage("Finding an official Java runtime for this platform")?;
        ensure!((8..=40).contains(&major), "Invalid Java version");
        let os = if cfg!(windows) {
            "windows"
        } else if cfg!(target_os = "macos") {
            "mac"
        } else {
            "linux"
        };
        let arch = if cfg!(target_arch = "aarch64") {
            "aarch64"
        } else {
            "x64"
        };
        let (file, is_zip, vendor) = match self.download_temurin(major, os, arch).await {
            Ok((file, is_zip)) => (file, is_zip, "temurin"),
            Err(primary)
                if os == "windows" && arch == "x64" && major == 25
                    && crate::download::transient_network_error(&primary) =>
            {
                crate::tasks::stage("Temurin is temporarily unavailable. Trying Azul Zulu Java 25")?;
                let file = self.download_zulu_java25().await.with_context(|| {
                    format!("Java 25 could not be downloaded from either provider. Retry when a provider is available. Temurin: {primary:#}")
                })?;
                (file, true, "zulu")
            }
            Err(error) => return Err(error),
        };
        let stage = self
            .store
            .root
            .join("java")
            .join(format!(".{}", uuid::Uuid::new_v4()));
        struct StageCleanup(PathBuf);
        impl Drop for StageCleanup {
            fn drop(&mut self) {
                let _ = fs::remove_dir_all(&self.0);
            }
        }
        let _cleanup = StageCleanup(stage.clone());
        let dest = self
            .store
            .root
            .join("java")
            .join(format!("{vendor}-{major}-{arch}"));
        crate::tasks::stage("Extracting the checksum-verified Java runtime")?;
        let stage_copy = stage.clone();
        crate::tasks::blocking(move || -> Result<()> {
            fs::create_dir_all(&stage_copy)?;
            if is_zip {
                extract_zip(&file, &stage_copy)?;
            } else {
                let gz = flate2::read::GzDecoder::new(fs::File::open(file)?);
                let mut tar = tar::Archive::new(gz);
                let mut count = 0;
                let mut total = 0u64;
                for entry in tar.entries()? {
                    crate::tasks::check()?;
                    let mut e = entry?;
                    count += 1;
                    total += e.size();
                    ensure!(
                        count < 100_000 && total < 2 * 1024 * 1024 * 1024,
                        "Java archive exceeds extraction limits"
                    );
                    let ty = e.header().entry_type();
                    if !ty.is_file() && !ty.is_dir() {
                        continue;
                    }
                    let name = e
                        .path()?
                        .to_string_lossy()
                        .trim_end_matches('/')
                        .to_string();
                    let output = safe_join(&stage_copy, &name)?;
                    fs::create_dir_all(output.parent().context("Missing destination directory")?)?;
                    e.unpack(output)?;
                }
            }
            Ok(())
        })
        .await??;
        crate::tasks::stage("Inspecting the extracted Java executable")?;
        let runtime = detect_in(&stage, major)
            .context("The downloaded Java runtime could not be validated")?;
        if dest.exists() {
            fs::remove_dir_all(&stage)?;
            return detect_in(&dest, major).context("Existing Java runtime is not valid");
        }
        let rel = PathBuf::from(runtime.path)
            .strip_prefix(&stage)?
            .to_path_buf();
        crate::tasks::commit("Installing the validated Java runtime")?;
        fs::rename(stage, &dest)?;
        let java = inspect(&dest.join(rel), true)?;
        if let Some(cache) = self.runtime_cache.recover().as_mut() {
            let mut runtimes: Vec<JavaRuntime> =
                serde_json::from_value(cache["java"].clone()).unwrap_or_default();
            runtimes.retain(|r| r.path != java.path);
            runtimes.push(java.clone());
            cache["java"] = serde_json::json!(runtimes);
        }
        self.changed();
        Ok(java)
    }

    async fn download_temurin(&self, major: u32, os: &str, arch: &str) -> Result<(PathBuf, bool)> {
        let assets: Value = self.downloads.json(&format!(
            "https://api.adoptium.net/v3/assets/latest/{major}/hotspot?architecture={arch}&image_type=jre&os={os}&vendor=eclipse"
        )).await?;
        let package = &assets.as_array().and_then(|a| a.first())
            .context("No supported Java runtime is available for this platform")?["binary"]["package"];
        let url = package["link"].as_str().context("Java download link missing")?;
        let hash = package["checksum"].as_str().context("Java checksum missing")?;
        let file = self.downloads.fetch(
            url, &BTreeMap::from([("sha256".into(), hash.into())]), &format!("Temurin Java {major}"),
        ).await?;
        Ok((file, package["name"].as_str().unwrap_or("").ends_with(".zip")))
    }

    async fn download_zulu_java25(&self) -> Result<PathBuf> {
        const PACKAGES: &str = "https://api.azul.com/metadata/v1/zulu/packages/";
        let releases: Vec<Value> = self.downloads.json(&format!(
            "{PACKAGES}?java_version=25&os=windows&arch=x86_64&archive_type=zip&java_package_type=jre&release_status=ga&availability_types=CA&javafx_bundled=false&latest=true"
        )).await?;
        let uuid = releases.iter().filter_map(|row| {
            Some((row["java_version"].as_array()?, uuid::Uuid::parse_str(row["package_uuid"].as_str()?).ok()?))
        }).max_by_key(|(version, _)| version.iter().map(|v| v.as_u64().unwrap_or(0)).collect::<Vec<_>>())
            .context("No Azul Zulu Java 25 runtime is available for Windows x64")?.1;
        let package: Value = self.downloads.json(&format!("{PACKAGES}{uuid}")).await?;
        let (url, hash) = zulu_java25_package(&package, uuid)?;
        self.downloads.fetch(url, &BTreeMap::from([("sha256".into(), hash.into())]), "Azul Zulu Java 25").await
    }
}

fn zulu_java25_package(package: &Value, uuid: uuid::Uuid) -> Result<(&str, &str)> {
    ensure!(
        package["package_uuid"].as_str().and_then(|id| uuid::Uuid::parse_str(id).ok()) == Some(uuid)
            && package["java_version"][0].as_u64() == Some(25)
            && package["product"] == "zulu"
            && package["os"] == "windows"
            && package["arch"] == "x86"
            && package["hw_bitness"].as_u64() == Some(64)
            && package["java_package_type"] == "jre"
            && package["archive_type"] == "zip"
            && package["release_status"] == "ga"
            && package["availability_type"] == "CA"
            && package["javafx_bundled"].as_bool() == Some(false),
        "Azul Java metadata did not match the requested Windows x64 Java 25 runtime"
    );
    let url = package["download_url"].as_str().context("Azul Java download link missing")?;
    let parsed = allowed_url(url)?;
    let name = package["name"].as_str().context("Azul Java filename missing")?;
    ensure!(parsed.host_str() == Some("cdn.azul.com") && name.ends_with("-win_x64.zip")
        && parsed.path() == format!("/zulu/bin/{name}"),
        "Azul Java download did not match its package metadata");
    let hash = package["sha256_hash"].as_str().context("Azul Java checksum missing")?;
    ensure!(hash.len() == 64 && hash.bytes().all(|byte| byte.is_ascii_hexdigit()), "Invalid Azul Java SHA-256 checksum");
    Ok((url, hash))
}
fn detect_in(root: &Path, major: u32) -> Option<JavaRuntime> {
    walkdir::WalkDir::new(root)
        .max_depth(6)
        .into_iter()
        .filter_map(|e| e.ok())
        .filter(|e| {
            e.file_type().is_file() && (e.file_name() == "java" || e.file_name() == "java.exe")
        })
        .filter_map(|e| inspect(e.path(), true).ok())
        .find(|j| j.major == major)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn windows_java25_fallback_requires_exact_official_package_and_checksum() {
        let uuid = uuid::Uuid::nil();
        let mut package = serde_json::json!({
            "package_uuid": uuid.to_string(),
            "java_version": [25, 0, 5],
            "product": "zulu", "os": "windows", "arch": "x86", "hw_bitness": 64,
            "java_package_type": "jre", "archive_type": "zip",
            "release_status": "ga", "availability_type": "CA", "javafx_bundled": false,
            "name": "zulu25-ca-jre25.0.5-win_x64.zip",
            "download_url": "https://cdn.azul.com/zulu/bin/zulu25-ca-jre25.0.5-win_x64.zip",
            "sha256_hash": "ab".repeat(32),
        });
        assert!(zulu_java25_package(&package, uuid).is_ok());
        assert!(zulu_java25_package(&package, uuid::Uuid::new_v4()).is_err());
        for (key, invalid) in [
            ("hw_bitness", serde_json::json!(32)),
            ("download_url", serde_json::json!("https://github.com/zulu25-ca-jre25.0.5-win_x64.zip")),
            ("sha256_hash", serde_json::json!("invalid")),
        ] {
            let original = std::mem::replace(&mut package[key], invalid);
            assert!(zulu_java25_package(&package, uuid).is_err(), "{key}");
            package[key] = original;
        }
    }
}
