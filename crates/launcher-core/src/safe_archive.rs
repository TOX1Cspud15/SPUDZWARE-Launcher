//! Bounded inspection and extraction of uploaded archives. Uploaded code is never executed here.
use crate::{security::*, tasks};
use anyhow::{ensure, Context, Result};
use std::{
    collections::BTreeMap,
    fs,
    io::{Read, Write},
    path::{Path, PathBuf},
};
pub const MAX_FILES: usize = 50_000;
pub const MAX_TOTAL: u64 = 4 * 1024 * 1024 * 1024;
pub const MAX_FILE: u64 = 512 * 1024 * 1024;
#[derive(Clone)]
pub struct Entry {
    pub index: usize,
    pub path: String,
    pub size: u64,
    pub directory: bool,
}
pub struct Stage(pub PathBuf);
impl Stage {
    /// Transfer ownership to a durable install journal. Its explicit controls clean it up.
    pub fn persist(mut self) -> PathBuf { std::mem::take(&mut self.0) }
    pub fn new(root: &Path, label: &str) -> Result<Self> {
        let p = root
            .join("downloads")
            .join(format!("{label}-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&p)?;
        Ok(Self(p))
    }
}
impl Drop for Stage {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}
pub fn inspect(path: &Path) -> Result<Vec<Entry>> {
    ensure!(
        fs::symlink_metadata(path)?.is_file()
            && !fs::symlink_metadata(path)?.file_type().is_symlink(),
        "Choose a regular archive file"
    );
    ensure!(
        fs::metadata(path)?.len() <= MAX_TOTAL,
        "Archive exceeds the 4 GB limit"
    );
    let mut archive =
        zip::ZipArchive::new(fs::File::open(path)?).context("Choose a readable ZIP/JAR archive")?;
    ensure!(archive.len() <= MAX_FILES, "Archive has too many entries");
    let mut entries = Vec::new();
    let mut names: BTreeMap<String, bool> = BTreeMap::new();
    let mut total = 0u64;
    for index in 0..archive.len() {
        tasks::check()?;
        if index % 256 == 0 {
            tasks::progress(
                "Scanning uploaded archive entries",
                index as u64,
                archive.len() as u64,
                "files",
            )?;
        }
        let f = archive.by_index(index)?;
        let name = f.name().trim_end_matches('/');
        ensure!(
            !name.is_empty() && name.len() <= 1024,
            "Archive filename is empty or too long"
        );
        safe_relative(name)?;
        let directory = f.is_dir();
        let mode = f.unix_mode().unwrap_or(0) & 0o170000;
        ensure!(
            mode == 0 || mode == 0o100000 || (directory && mode == 0o040000),
            "Archive contains a link or special file: {name}"
        );
        ensure!(f.size() <= MAX_FILE, "Archive entry exceeds 512 MB: {name}");
        total = total
            .checked_add(f.size())
            .context("Archive size overflow")?;
        ensure!(total <= MAX_TOTAL, "Archive expands beyond 4 GB");
        ensure!(
            f.size() <= 1024 * 1024 || f.size() / f.compressed_size().max(1) <= 1000,
            "Archive compression ratio is unsafe: {name}"
        );
        let key = name.to_lowercase();
        ensure!(
            !names.contains_key(&key),
            "Archive contains duplicate filenames: {name}"
        );
        for (at, _) in key.match_indices('/') {
            ensure!(
                names.get(&key[..at]) != Some(&false),
                "Archive contains a file/directory conflict: {name}"
            );
        }
        if !directory {
            let prefix=format!("{key}/");
            ensure!(
                !names.range(prefix.clone()..).next().is_some_and(|(n,_)| n.starts_with(&prefix)),
                "Archive contains a file/directory conflict: {name}"
            );
        }
        names.insert(key, directory);
        entries.push(Entry {
            index,
            path: name.into(),
            size: f.size(),
            directory,
        });
    }
    Ok(entries)
}
pub fn metadata(path: &Path, index: usize, limit: u64) -> Result<Vec<u8>> {
    let mut zip = zip::ZipArchive::new(fs::File::open(path)?)?;
    let file = zip.by_index(index)?;
    ensure!(
        file.size() <= limit,
        "Archive metadata exceeds its size limit"
    );
    let mut data = Vec::new();
    file.take(limit + 1).read_to_end(&mut data)?;
    ensure!(
        data.len() as u64 <= limit,
        "Archive metadata exceeds its size limit"
    );
    Ok(data)
}
pub fn executable(path: &str) -> bool {
    let ext = Path::new(path)
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    [
        "exe", "com", "bat", "cmd", "ps1", "sh", "bash", "dll", "so", "dylib", "lnk", "url", "vbs",
        "msi", "scr", "class",
    ]
    .contains(&ext.as_str())
}
pub fn extract_selected(
    path: &Path,
    destination: &Path,
    selected: &BTreeMap<usize, String>,
) -> Result<()> {
    let entries = inspect(path)?;
    let mut zip = zip::ZipArchive::new(fs::File::open(path)?)?;
    let mut outputs = std::collections::HashSet::new();
    let mut total = 0u64;
    let mut progress = std::time::Instant::now();
    tasks::progress(
        "Extracting reviewed pack files",
        0,
        selected.len() as u64,
        "files",
    )?;
    for (number, (index, relative)) in selected.iter().enumerate() {
        tasks::check()?;
        let entry = entries
            .get(*index)
            .context("Archive selection is invalid")?;
        ensure!(
            !entry.directory && outputs.insert(relative.to_lowercase()),
            "Duplicate extraction target"
        );
        let target = safe_join(destination, relative)?;
        fs::create_dir_all(target.parent().context("Missing archive destination")?)?;
        let mut out = fs::OpenOptions::new()
            .create_new(true)
            .write(true)
            .open(&target)?;
        let mut input = zip.by_index(*index)?;
        let mut copied = 0u64;
        loop {
            tasks::check()?;
            let mut buffer = [0; 64 * 1024];
            let n = input.read(&mut buffer)?;
            if n == 0 {
                break;
            }
            copied += n as u64;
            total += n as u64;
            ensure!(
                copied <= entry.size && copied <= MAX_FILE && total <= MAX_TOTAL,
                "Archive expanded beyond its declared size"
            );
            out.write_all(&buffer[..n])?;
        }
        ensure!(copied == entry.size, "Archive entry is truncated");
        out.sync_all()?;
        if progress.elapsed() >= std::time::Duration::from_millis(100)
            || number + 1 == selected.len()
        {
            tasks::progress(
                "Extracting reviewed pack files",
                (number + 1) as u64,
                selected.len() as u64,
                "files",
            )?;
            progress = std::time::Instant::now();
        }
    }
    Ok(())
}
pub fn sha256(path: &Path) -> Result<String> {
    use sha2::{Digest, Sha256};
    let mut f = fs::File::open(path)?;
    let mut h = Sha256::new();
    let mut buf = [0; 64 * 1024];
    loop {
        tasks::check()?;
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
    }
    Ok(hex::encode(h.finalize()))
}
#[cfg(test)]
mod tests {
    use super::*;
    fn archive(files: &[(&str, &[u8])]) -> (tempfile::TempDir, PathBuf) {
        let d = tempfile::tempdir().unwrap();
        let p = d.path().join("fixture.zip");
        let mut z = zip::ZipWriter::new(fs::File::create(&p).unwrap());
        for (name, bytes) in files {
            z.start_file(*name, zip::write::SimpleFileOptions::default())
                .unwrap();
            z.write_all(bytes).unwrap();
        }
        z.finish().unwrap();
        (d, p)
    }
    #[test]
    fn rejects_traversal_windows_names_case_collisions_and_conflicting_paths() {
        for files in [
            vec![("../evil", b"x".as_slice())],
            vec![("/evil", b"x".as_slice())],
            vec![("CON.txt", b"x".as_slice())],
            vec![("config/a", b"x".as_slice()), ("Config/A", b"x".as_slice())],
            vec![("config", b"x".as_slice()), ("config/a", b"x".as_slice())],
            vec![("config/a", b"x".as_slice()), ("config", b"x".as_slice())],
        ] {
            let (_d, p) = archive(&files);
            assert!(inspect(&p).is_err());
        }
    }
    #[test]
    fn extraction_is_selected_bounded_and_never_overwrites() {
        let (d, p) = archive(&[("config/a.txt", b"one"), ("other.txt", b"ignored")]);
        let target = d.path().join("stage");
        extract_selected(&p, &target, &BTreeMap::from([(0, "config/a.txt".into())])).unwrap();
        assert!(!target.join("other.txt").exists());
        assert!(
            extract_selected(&p, &target, &BTreeMap::from([(0, "config/a.txt".into())])).is_err()
        );
        assert_eq!(fs::read(target.join("config/a.txt")).unwrap(), b"one");
    }
    #[test]
    fn compression_bombs_are_rejected() {
        let data = vec![0; 4 * 1024 * 1024];
        let (_d, p) = archive(&[("large.bin", &data)]);
        assert!(inspect(&p).is_err());
    }
    #[test]
    fn stage_cleans_up_only_owned_directory() {
        let d = tempfile::tempdir().unwrap();
        let original = d.path().join("upload.zip");
        fs::write(&original, b"fixture").unwrap();
        let p;
        {
            let stage = Stage::new(d.path(), "pack").unwrap();
            p = stage.0.clone();
            fs::write(p.join("partial"), b"partial").unwrap();
        }
        assert!(!p.exists());
        assert!(original.exists());
    }
}
