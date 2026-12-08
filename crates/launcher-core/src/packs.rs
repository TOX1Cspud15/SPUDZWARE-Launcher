use crate::{provider::{select_version, ModVersion}, Launcher};
use anyhow::{ensure, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{collections::BTreeMap, path::Path};

#[derive(Clone, Serialize, Deserialize)]
pub struct PackFile {
    pub path: String,
    pub hashes: BTreeMap<String, String>,
    pub downloads: Vec<String>,
    #[serde(rename = "fileSize")]
    pub size: u64,
    #[serde(default)]
    pub env: BTreeMap<String, String>,
}
#[derive(Clone, Serialize, Deserialize)]
pub struct PackIndex {
    #[serde(rename = "formatVersion")]
    pub format: u32,
    pub game: String,
    #[serde(rename = "versionId")]
    pub version: String,
    pub name: String,
    pub files: Vec<PackFile>,
    pub dependencies: BTreeMap<String, String>,
}
impl Launcher {
    pub async fn pack_download(&self, project: &str, version: Option<&str>) -> Result<Value> {
        let info = self.provider.project(project).await?;
        ensure!(
            info["project_type"].as_str() == Some("modpack"),
            "This is not a modpack"
        );
        let v = if let Some(version) = version {
            self.provider.version(version).await?
        } else {
            select_pack_version(self.provider.versions(project, None, None).await?)?
        };
        ensure!(
            v.project_id == info["id"].as_str().unwrap_or(project),
            "This release belongs to another project"
        );
        let f = v.primary()?;
        ensure!(
            f.filename.to_ascii_lowercase().ends_with(".mrpack"),
            "This release does not provide a supported .mrpack"
        );
        let path = self.downloads.fetch(&f.url, &f.hashes, &f.filename).await?;
        let preview = self.pack_preview(&path)?;
        Ok(json!({"path":path,"preview":preview}))
    }
    pub fn pack_export(&self, id: &str, destination: &Path) -> Result<()> {
        self.pack_export_options(id, destination, false)?;
        Ok(())
    }
}

fn select_pack_version(versions: Vec<ModVersion>) -> Result<ModVersion> {
    select_version(versions.into_iter().filter(|v| {
        v.primary().is_ok_and(|f| f.filename.to_ascii_lowercase().ends_with(".mrpack"))
    }).collect())
}

#[cfg(test)]
mod tests {
    use super::*;
    fn release(id: &str, date: &str, kind: &str, file: &str) -> ModVersion {
        serde_json::from_value(json!({"id":id,"project_id":"pack","name":id,"version_number":id,
            "game_versions":["1.20.1"],"loaders":["fabric"],"dependencies":[],
            "files":[{"filename":file,"url":"https://example.invalid/pack","hashes":{},"size":1,"primary":true}],
            "date_published":date,"version_type":kind})).unwrap()
    }
    #[test] fn pack_default_uses_latest_supported_stable_without_instance_filter() {
        let versions=vec![release("old","2024-01-01","release","old.mrpack"),
            release("beta","2026-01-01","beta","beta.mrpack"),
            release("new","2025-01-01","release","new.MRPACK"),
            release("unsupported","2027-01-01","release","raw.zip")];
        assert_eq!(select_pack_version(versions).unwrap().id,"new");
    }
    #[test] fn pack_default_falls_back_to_latest_supported_prerelease() {
        assert_eq!(select_pack_version(vec![release("a","2024","beta","a.mrpack"),release("b","2025","alpha","b.mrpack")]).unwrap().id,"b");
        assert!(select_pack_version(vec![release("zip","2026","release","zip.zip")]).is_err());
    }
}
