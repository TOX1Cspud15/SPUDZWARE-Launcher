use crate::{
    download::Downloads,
    model::{Instance, Loader},
    security::provider_id,
};
use anyhow::{ensure, Context, Result};
use async_trait::async_trait;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{collections::BTreeMap, sync::Arc};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VersionFile {
    pub url: String,
    pub filename: String,
    pub primary: bool,
    pub size: u64,
    pub hashes: BTreeMap<String, String>,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Dependency {
    pub project_id: Option<String>,
    pub version_id: Option<String>,
    pub dependency_type: String,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModVersion {
    pub id: String,
    pub project_id: String,
    pub name: String,
    pub version_number: String,
    pub game_versions: Vec<String>,
    pub loaders: Vec<String>,
    pub files: Vec<VersionFile>,
    pub dependencies: Vec<Dependency>,
    pub version_type: String,
    pub date_published: String,
}
impl ModVersion {
    pub fn primary(&self) -> Result<&VersionFile> {
        self.files
            .iter()
            .find(|f| f.primary)
            .or_else(|| self.files.first())
            .context("This release has no downloadable file")
    }
    pub fn compatible(&self, i: &Instance, kind: &str) -> bool {
        self.game_versions.contains(&i.minecraft)
            && (kind == "resourcepack"
                || kind == "shader"
                || self
                    .loaders
                    .iter()
                    .any(|l| l == i.loader.key() || (i.loader == Loader::Quilt && l == "fabric")))
    }
}
#[async_trait]
pub trait ModProvider: Send + Sync {
    fn name(&self) -> &str;
    async fn search(
        &self,
        query: &str,
        kind: &str,
        minecraft: Option<&str>,
        loader: Option<&str>,
        offset: u64,
        sort: &str,
    ) -> Result<Value>;
    async fn project(&self, id: &str) -> Result<Value>;
    async fn versions(
        &self,
        id: &str,
        minecraft: Option<&str>,
        loader: Option<&str>,
    ) -> Result<Vec<ModVersion>>;
    async fn version(&self, id: &str) -> Result<ModVersion>;
    /// Optional exact-file recognition. Providers without a hash index keep
    /// supporting ordinary local imports without any network dependency.
    async fn version_by_file(&self, _sha512: &str) -> Result<Option<ModVersion>> { Ok(None) }
}
pub struct Modrinth {
    pub downloads: Arc<Downloads>,
}
#[async_trait]
impl ModProvider for Modrinth {
    fn name(&self) -> &str {
        "Modrinth"
    }
    async fn search(
        &self,
        query: &str,
        kind: &str,
        minecraft: Option<&str>,
        loader: Option<&str>,
        offset: u64,
        sort: &str,
    ) -> Result<Value> {
        ensure!(
            ["mod", "modpack", "resourcepack", "shader"].contains(&kind),
            "Unsupported project type"
        );
        ensure!(
            ["relevance", "downloads", "follows", "newest", "updated"].contains(&sort),
            "Invalid search order"
        );
        ensure!(query.len() <= 512, "Search is too long");
        let mut facets = vec![vec![format!("project_type:{kind}")]];
        if let Some(mc) = minecraft {
            facets.push(vec![format!("versions:{mc}")]);
        }
        if kind == "mod" || kind == "modpack" {
            if let Some(loader) = loader {
                if loader == "quilt" {
                    facets.push(vec!["categories:quilt".into(), "categories:fabric".into()]);
                } else if loader != "vanilla" {
                    facets.push(vec![format!("categories:{loader}")]);
                }
            }
        }
        let mut url = reqwest::Url::parse("https://api.modrinth.com/v2/search")?;
        url.query_pairs_mut()
            .append_pair("query", query)
            .append_pair("facets", &serde_json::to_string(&facets)?)
            .append_pair("offset", &offset.to_string())
            .append_pair("limit", "24")
            .append_pair("index", sort);
        self.downloads.json(url.as_str()).await
    }
    async fn project(&self, id: &str) -> Result<Value> {
        provider_id(id)?;
        self.downloads
            .json(&format!("https://api.modrinth.com/v2/project/{id}"))
            .await
    }
    async fn versions(
        &self,
        id: &str,
        minecraft: Option<&str>,
        loader: Option<&str>,
    ) -> Result<Vec<ModVersion>> {
        provider_id(id)?;
        let mut url =
            reqwest::Url::parse(&format!("https://api.modrinth.com/v2/project/{id}/version"))?;
        if let Some(mc) = minecraft {
            url.query_pairs_mut()
                .append_pair("game_versions", &json!([mc]).to_string());
        }
        if let Some(l) = loader {
            if l == "quilt" {
                url.query_pairs_mut()
                    .append_pair("loaders", &json!(["quilt", "fabric"]).to_string());
            } else {
                url.query_pairs_mut()
                    .append_pair("loaders", &json!([l]).to_string());
            }
        }
        self.downloads.json(url.as_str()).await
    }
    async fn version(&self, id: &str) -> Result<ModVersion> {
        provider_id(id)?;
        self.downloads
            .json(&format!("https://api.modrinth.com/v2/version/{id}"))
            .await
    }
    async fn version_by_file(&self, sha512: &str) -> Result<Option<ModVersion>> {
        ensure!(sha512.len()==128 && sha512.chars().all(|c|c.is_ascii_hexdigit()), "Invalid uploaded file checksum");
        match self.downloads.json(&format!("https://api.modrinth.com/v2/version_file/{sha512}?algorithm=sha512")).await {
            Ok(version) => Ok(Some(version)),
            Err(error) if error.downcast_ref::<reqwest::Error>().and_then(|e|e.status()).is_some_and(|s|s.as_u16()==404) => Ok(None),
            Err(error) => Err(error),
        }
    }
}

pub fn select_version(mut versions: Vec<ModVersion>) -> Result<ModVersion> {
    versions.sort_by(|a, b| b.date_published.cmp(&a.date_published));
    versions
        .iter()
        .find(|v| v.version_type == "release")
        .cloned()
        .or_else(|| versions.into_iter().next())
        .context("No compatible release is available")
}
