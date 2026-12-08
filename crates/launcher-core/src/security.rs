use anyhow::{bail, ensure, Context, Result};
use sha1::Sha1;
use sha2::{Digest, Sha256, Sha512};
use std::{
    collections::BTreeMap,
    fs,
    io::{Read, Write},
    path::{Path, PathBuf},
};

pub fn safe_relative(value: &str) -> Result<PathBuf> {
    ensure!(
        !value.is_empty() && !value.contains(['\\', ':', '\0', '<', '>', '"', '|', '?', '*']),
        "Unsafe filename"
    );
    for part in value.split('/') {
        ensure!(
            !part.is_empty()
                && part != "."
                && part != ".."
                && !part.ends_with(['.', ' '])
                && !part.chars().any(char::is_control),
            "Unsafe filename"
        );
        let stem = part.split('.').next().unwrap().to_uppercase();
        ensure!(
            ![
                "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7",
                "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8",
                "LPT9"
            ]
            .contains(&stem.as_str()),
            "Reserved filename"
        );
    }
    Ok(PathBuf::from(value))
}
pub fn safe_join(root: &Path, relative: &str) -> Result<PathBuf> {
    let rel = safe_relative(relative)?;
    let mut current = root.to_path_buf();
    ensure!(
        !fs::symlink_metadata(&current)
            .map(|m| linked_metadata(&m))
            .unwrap_or(false),
        "Symbolic link root is not allowed"
    );
    for part in rel.components() {
        current.push(part);
        ensure!(
            !fs::symlink_metadata(&current)
                .map(|m| linked_metadata(&m))
                .unwrap_or(false),
            "Symbolic links are not allowed"
        );
    }
    Ok(current)
}
fn linked_metadata(metadata: &fs::Metadata) -> bool {
    #[cfg(windows)]
    {
        use std::os::windows::fs::MetadataExt;
        // Includes directory junctions and other reparse points, not just symlinks.
        if metadata.file_attributes() & 0x400 != 0 {
            return true;
        }
    }
    metadata.file_type().is_symlink()
}
pub fn valid_id(id: &str) -> Result<()> {
    uuid::Uuid::parse_str(id).context("Invalid instance ID")?;
    Ok(())
}
pub fn provider_id(id: &str) -> Result<()> {
    ensure!(
        !id.is_empty()
            && id.len() <= 128
            && id
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_'),
        "Invalid provider ID"
    );
    Ok(())
}
pub fn allowed_url(value: &str) -> Result<reqwest::Url> {
    let url = reqwest::Url::parse(value)?;
    ensure!(
        url.scheme() == "https"
            && url.username().is_empty()
            && url.password().is_none()
            && url.port_or_known_default() == Some(443),
        "Only trusted HTTPS download URLs are allowed"
    );
    if url.host_str() == Some("api.spudzware.net") && url.path().starts_with("/api/launcher/releases/windows/") {
        crate::launcher_update::validate_artifact_url(value)?;
        return Ok(url);
    }
    let hosts = [
        "piston-meta.mojang.com",
        "piston-data.mojang.com",
        "launchermeta.mojang.com",
        "launcher.mojang.com",
        "libraries.minecraft.net",
        "resources.download.minecraft.net",
        "api.modrinth.com",
        "cdn.modrinth.com",
        "meta.fabricmc.net",
        "maven.fabricmc.net",
        "files.minecraftforge.net",
        "maven.minecraftforge.net",
        "maven.neoforged.net",
        "repo.maven.apache.org",
        "repo1.maven.org",
        "meta.quiltmc.org",
        "maven.quiltmc.org",
        "api.adoptium.net",
        "api.azul.com",
        "cdn.azul.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "releases.githubusercontent.com",
        "fill.papermc.io",
        "fill-data.papermc.io",
    ];
    ensure!(
        hosts.contains(&url.host_str().unwrap_or("")),
        "Download host is not permitted: {}",
        url.host_str().unwrap_or("unknown")
    );
    Ok(url)
}
pub fn atomic_write(path: &Path, bytes: &[u8]) -> Result<()> {
    let parent = path.parent().context("Missing parent directory")?;
    fs::create_dir_all(parent)?;
    let tmp = parent.join(format!(".{}.tmp", uuid::Uuid::new_v4()));
    let mut file = fs::OpenOptions::new()
        .create_new(true)
        .write(true)
        .open(&tmp)?;
    let result = (|| {
        file.write_all(bytes)?;
        file.sync_all()?;
        drop(file);
        replace_file(&tmp, path)?;
        Ok::<_, anyhow::Error>(())
    })();
    if result.is_err() {
        let _ = fs::remove_file(tmp);
    }
    result
}
pub fn read_metadata(path: &Path) -> Result<Vec<u8>> {
    let file = fs::File::open(path)?;
    ensure!(
        file.metadata()?.len() <= 8 * 1024 * 1024,
        "Metadata file exceeds the 8 MB limit: {}",
        path.display()
    );
    let mut bytes = Vec::new();
    file.take(8 * 1024 * 1024 + 1).read_to_end(&mut bytes)?;
    ensure!(
        bytes.len() <= 8 * 1024 * 1024,
        "Metadata file grew beyond the size limit"
    );
    Ok(bytes)
}
/// Copy in bounded chunks and publish with one atomic replacement. Cancellation
/// or an I/O error preserves the existing destination and removes only our temp.
pub fn atomic_copy(from: &Path, to: &Path) -> Result<()> {
    let parent = to.parent().context("Missing copy destination directory")?;
    fs::create_dir_all(parent)?;
    let temporary = parent.join(format!(".{}.tmp", uuid::Uuid::new_v4()));
    let result = (|| -> Result<()> {
        let mut source = fs::File::open(from)?;
        let size = source.metadata()?.len();
        ensure!(
            size <= 4 * 1024 * 1024 * 1024,
            "Copy exceeds the file size limit"
        );
        let mut target = fs::OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&temporary)?;
        let mut buffer = vec![0u8; 1024 * 1024];
        let mut copied = 0u64;
        loop {
            crate::tasks::check()?;
            let count = source.read(&mut buffer)?;
            if count == 0 {
                break;
            }
            copied += count as u64;
            ensure!(copied <= size, "Source changed during copy");
            target.write_all(&buffer[..count])?;
        }
        ensure!(copied == size, "Source changed during copy");
        target.sync_all()?;
        drop(target);
        crate::tasks::check()?;
        replace_file(&temporary, to)
    })();
    if result.is_err() {
        let _ = fs::remove_file(&temporary);
    }
    result
}
/// Replace in one filesystem operation; never remove the valid destination first.
pub fn replace_file(from: &Path, to: &Path) -> Result<()> {
    #[cfg(windows)]
    {
        use std::os::windows::ffi::OsStrExt;
        #[link(name = "kernel32")]
        unsafe extern "system" {
            fn MoveFileExW(from: *const u16, to: *const u16, flags: u32) -> i32;
        }
        let from: Vec<u16> = from.as_os_str().encode_wide().chain(Some(0)).collect();
        let to: Vec<u16> = to.as_os_str().encode_wide().chain(Some(0)).collect();
        // MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH; same-volume temporary files.
        if unsafe { MoveFileExW(from.as_ptr(), to.as_ptr(), 0x1 | 0x8) } == 0 {
            return Err(std::io::Error::last_os_error().into());
        }
    }
    #[cfg(not(windows))]
    {
        fs::rename(from, to)?;
        if let Some(parent) = to.parent() {
            if let Ok(directory) = fs::File::open(parent) {
                let _ = directory.sync_all();
            }
        }
    }
    Ok(())
}
pub fn verify(path: &Path, hashes: &BTreeMap<String, String>) -> Result<()> {
    for kind in hashes.keys() { ensure!(matches!(kind.as_str(),"sha1"|"sha256"|"sha512"),"Unsupported checksum"); }
    let mut a = hashes.contains_key("sha1").then(Sha1::new);
    let mut b = hashes.contains_key("sha256").then(Sha256::new);
    let mut c = hashes.contains_key("sha512").then(Sha512::new);
    let mut f = fs::File::open(path)?;
    if hashes.is_empty() { return Ok(()); }
    let mut buf = [0u8; 65536];
    loop {
        crate::tasks::check()?;
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        if let Some(h)=&mut a { h.update(&buf[..n]); }
        if let Some(h)=&mut b { h.update(&buf[..n]); }
        if let Some(h)=&mut c { h.update(&buf[..n]); }
    }
    let mut actual=BTreeMap::new();
    if let Some(h)=a { actual.insert("sha1",hex::encode(h.finalize())); }
    if let Some(h)=b { actual.insert("sha256",hex::encode(h.finalize())); }
    if let Some(h)=c { actual.insert("sha512",hex::encode(h.finalize())); }
    for (kind, expected) in hashes {
        let found = actual.get(kind.as_str()).context("Unsupported checksum")?;
        ensure!(
            found.eq_ignore_ascii_case(expected),
            "Checksum verification failed ({kind})"
        );
    }
    Ok(())
}
pub fn extract_zip(path: &Path, destination: &Path) -> Result<()> {
    fs::create_dir_all(destination)?;
    let mut archive = zip::ZipArchive::new(fs::File::open(path)?)?;
    ensure!(archive.len() <= 100_000, "Archive has too many entries");
    let mut expanded = 0u64;
    for index in 0..archive.len() {
        let mut item = archive.by_index(index)?;
        let raw = item.name().trim_end_matches('/');
        if raw.is_empty() {
            continue;
        }
        ensure!(
            item.unix_mode()
                .map(|m| m & 0o170000 != 0o120000)
                .unwrap_or(true),
            "Archive contains a symbolic link"
        );
        expanded = expanded
            .checked_add(item.size())
            .context("Archive size overflow")?;
        ensure!(
            expanded <= 20 * 1024 * 1024 * 1024,
            "Archive expansion limit exceeded"
        );
        let output = safe_join(destination, raw)?;
        if item.is_dir() {
            fs::create_dir_all(output)?;
        } else {
            fs::create_dir_all(output.parent().context("Missing destination directory")?)?;
            let mut f = fs::File::create(&output)?;
            std::io::copy(&mut item, &mut f)?;
            #[cfg(unix)]
            if let Some(mode) = item.unix_mode() {
                use std::os::unix::fs::PermissionsExt;
                fs::set_permissions(output, fs::Permissions::from_mode(mode & 0o777))?;
            }
        }
    }
    Ok(())
}
pub fn copy_tree(from: &Path, to: &Path) -> Result<()> {
    if !from.exists() {
        return Ok(());
    }
    for entry in walkdir::WalkDir::new(from).follow_links(false) {
        crate::tasks::check()?;
        let entry = entry?;
        ensure!(
            !entry.file_type().is_symlink(),
            "Cannot copy symbolic links"
        );
        let rel = entry.path().strip_prefix(from)?;
        if rel.as_os_str().is_empty() {
            fs::create_dir_all(to)?;
            continue;
        }
        let out = safe_join(to, &rel.to_string_lossy().replace('\\', "/"))?;
        if entry.file_type().is_dir() {
            fs::create_dir_all(out)?;
        } else if entry.file_type().is_file() {
            fs::create_dir_all(out.parent().context("Missing destination directory")?)?;
            let expected = entry.metadata()?.len();
            let copied = fs::copy(entry.path(), &out)?;
            ensure!(copied==expected && fs::metadata(&out)?.len()==expected,"A copied file changed or is incomplete. Retry after closing programs that modify the instance.");
        } else {
            bail!("Unsupported special file");
        }
    }
    Ok(())
}
pub fn redact(text: &str, secrets: &[String]) -> String {
    let mut result = text.to_string();
    for s in secrets {
        if !s.is_empty() {
            result = result.replace(s, "[REDACTED]");
        }
    }
    static PATTERNS: std::sync::OnceLock<Vec<regex::Regex>> = std::sync::OnceLock::new();
    let patterns=PATTERNS.get_or_init(||[
        r#"(?i)("(?:access[_-]?token|refresh[_-]?token|session[_-]?token|agent[_-]?token|token|client[_-]?secret|api[_-]?key|password|identityToken|(?:minecraft|xbox|xsts)[_-]?token|id_token|code_verifier|device_code|authorization_code|RpsTicket|link[_-]?id|pending[_-]?link[_-]?secret|reset[_-]?token|reset[_-]?code|verification[_-]?code|new[_-]?password|confirmation|code)"\s*:\s*")(?:\\.|[^"\\])*"#,
        r#"(?i)((?:access[_-]?token|refresh[_-]?token|session[_-]?token|agent[_-]?token|token|client[_-]?secret|api[_-]?key|password|identityToken|(?:minecraft|xbox|xsts)[_-]?token|id_token|code_verifier|device_code|authorization_code|RpsTicket|link[_-]?id|pending[_-]?link[_-]?secret|reset[_-]?token|reset[_-]?code|verification[_-]?code|new[_-]?password|confirmation|code)\s*["\']?\s*[:=]\s*["\']?)[^\s",}&]+"#,
        r#"(?i)([?&](?:code|state)=)[^\s",}&]+"#,
        r#"(?i)(XBL3\.0\s+x=)[^\s",}]+"#,
        r#"(?i)((?:authorization)[\s"=:]+)(?:Bearer\s+|Basic\s+)?[^\r\n",}]+"#,
        r#"(?i)((?:Bearer)\s+)[a-z0-9._~+/-]+"#,
        r#"\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+\b"#,
    ].into_iter().filter_map(|pattern|regex::Regex::new(pattern).ok()).collect());
    for re in patterns {
        result = re.replace_all(&result, "${1}[REDACTED]").into_owned();
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn paths_reject_traversal_and_windows_devices() {
        for x in [
            "../a",
            "/a",
            "a/./b",
            "a//b",
            "C:/x",
            "a\\b",
            "NUL.txt",
            "COM1",
            "trailing.",
        ] {
            assert!(safe_relative(x).is_err(), "{x}");
        }
        assert!(safe_relative("mods/fabric-api.jar").is_ok());
    }
    #[test]
    fn url_hosts_are_exact() {
        for x in [
            "http://cdn.modrinth.com/a",
            "https://cdn.modrinth.com.evil.org/a",
            "https://user@cdn.modrinth.com/a",
            "https://127.0.0.1/a",
        ] {
            assert!(allowed_url(x).is_err());
        }
        assert!(allowed_url("https://cdn.modrinth.com/data/x.jar").is_ok());
        assert!(allowed_url("https://api.spudzware.net/api/launcher/releases/windows/fixture-1/download").is_ok());
        assert!(allowed_url("https://api.spudzware.net/api/launcher/releases/windows/fixture-1/download?token=x").is_err());
        assert!(allowed_url("https://api.spudzware.net/api/launcher/releases/quest/fixture-1/download").is_err());
    }
    #[test]
    fn checksum_detects_corruption() {
        let d = tempfile::tempdir().unwrap();
        let p = d.path().join("a");
        fs::write(&p, b"abc").unwrap();
        let h = BTreeMap::from([("sha256".into(), hex::encode(Sha256::digest(b"abc")))]);
        verify(&p, &h).unwrap();
        fs::write(&p, b"abd").unwrap();
        assert!(verify(&p, &h).is_err());
    }
    #[test]
    fn secrets_are_not_logged() {
        let text = redact(
            "access_token=abc refresh_token:xyz Bearer supersecret",
            &["supersecret".into()],
        );
        assert!(!text.contains("abc") && !text.contains("xyz") && !text.contains("supersecret"));
    }
    #[test]
    fn oauth_and_spaced_xbox_credentials_are_redacted() {
        let text = r#"{"identityToken":"XBL3.0 x=user;secret-xsts-value","code_verifier":"secret-verifier-value","xbox_token":"secret-xbox-value","RpsTicket":"d=secret-ms-value"} http://localhost:1234/spudzware-auth?code=secret-code-value&state=secret-state-value"#;
        let safe = redact(text, &[]);
        for secret in [
            "secret-xsts-value",
            "secret-verifier-value",
            "secret-xbox-value",
            "secret-ms-value",
            "secret-code-value",
            "secret-state-value",
        ] {
            assert!(
                !safe.contains(secret),
                "Sensitive value remained in redacted text"
            );
        }
    }
    #[test]
    fn malicious_archive_cannot_escape() {
        let d = tempfile::tempdir().unwrap();
        let p = d.path().join("bad.zip");
        let mut z = zip::ZipWriter::new(fs::File::create(&p).unwrap());
        z.start_file("../escape", zip::write::SimpleFileOptions::default())
            .unwrap();
        z.write_all(b"x").unwrap();
        z.finish().unwrap();
        assert!(extract_zip(&p, &d.path().join("out")).is_err());
        assert!(!d.path().join("escape").exists());
    }
}

#[cfg(test)] mod launch_checksum_tests {
 use super::*;
 #[test] fn every_requested_checksum_is_still_enforced_including_mixed_and_uppercase() {
  let d=tempfile::tempdir().unwrap();let p=d.path().join("content");fs::write(&p,b"verified content").unwrap();
  let pins=BTreeMap::from([("sha1".into(),hex::encode(Sha1::digest(b"verified content"))),("sha256".into(),hex::encode(Sha256::digest(b"verified content"))),("sha512".into(),hex::encode(Sha512::digest(b"verified content")))]);
  verify(&p,&pins).unwrap();for (kind,hash) in &pins {verify(&p,&BTreeMap::from([(kind.clone(),hash.to_uppercase())])).unwrap();let mut wrong=pins.clone();wrong.insert(kind.clone(),"00".repeat(hash.len()/2));assert!(verify(&p,&wrong).is_err());}
  fs::write(&p,b"modified content").unwrap();assert!(verify(&p,&pins).is_err());assert!(verify(&p,&BTreeMap::from([("unsupported".into(),"00".into())])).is_err());
  verify(&p,&BTreeMap::new()).unwrap();assert!(verify(&d.path().join("missing"),&BTreeMap::new()).is_err());
 }
 #[test] fn full_file_check_honors_deadline_without_changing_content() {
  let d=tempfile::tempdir().unwrap();let p=d.path().join("content");fs::write(&p,b"keep").unwrap();let hash=hex::encode(Sha256::digest(b"keep"));
  {let _deadline=crate::readiness::Budget::start(std::time::Duration::ZERO);assert!(verify(&p,&BTreeMap::from([("sha256".into(),hash.clone())])).unwrap_err().downcast_ref::<crate::readiness::Problem>().is_some());}
  verify(&p,&BTreeMap::from([("sha256".into(),hash)])).unwrap();assert_eq!(fs::read(&p).unwrap(),b"keep");
 }
}
