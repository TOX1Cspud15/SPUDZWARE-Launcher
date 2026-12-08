use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::BTreeMap;

pub fn now() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Loader {
    Vanilla,
    Fabric,
    Quilt,
    Forge,
    Neoforge,
}
impl Loader {
    pub fn key(&self) -> &'static str {
        match self {
            Self::Vanilla => "vanilla",
            Self::Fabric => "fabric",
            Self::Quilt => "quilt",
            Self::Forge => "forge",
            Self::Neoforge => "neoforge",
        }
    }
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InstalledMod {
    pub project_id: String,
    pub version_id: String,
    pub name: String,
    pub version: String,
    pub filename: String,
    pub enabled: bool,
    pub kind: String,
    pub hashes: BTreeMap<String, String>,
    pub url: String,
    #[serde(default)]
    pub published: String,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Instance {
    pub id: String,
    pub name: String,
    pub minecraft: String,
    pub loader: Loader,
    pub loader_version: Option<String>,
    pub status: String,
    pub java_major: u32,
    pub ram_mb: u64,
    pub custom_java: Option<String>,
    pub jvm_args: Vec<String>,
    pub favorite: bool,
    pub vr: bool,
    pub created_at: u64,
    pub last_played: Option<u64>,
    pub playtime_seconds: u64,
    pub sessions: u64,
    pub mods: Vec<InstalledMod>,
    pub background: Option<String>,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    pub schema: u32,
    pub microsoft_client_id: String,
    pub microsoft_authority: String,
    pub microsoft_development_override_enabled: bool,
    pub selected_instance: Option<String>,
    pub selected_account: Option<String>,
    pub default_ram_mb: u64,
    pub concurrent_downloads: usize,
    pub backup_on_launch: bool,
    pub backup_on_shutdown: bool,
    pub backup_retention: usize,
    pub notifications: bool,
    pub discord_presence: bool,
    pub minimize_on_launch: bool,
    pub experimental_game_optimization: bool,
    pub automatic_game_memory: bool,
    pub developer_mode: bool,
    pub update_channel: String,
    pub window: Option<Value>,
}
impl Default for Settings {
    fn default() -> Self {
        Self {
            schema: 1,
            microsoft_client_id: String::new(),
            microsoft_authority: "consumers".into(),
            microsoft_development_override_enabled: false,
            selected_instance: None,
            selected_account: None,
            default_ram_mb: 4096,
            concurrent_downloads: 6,
            backup_on_launch: true,
            backup_on_shutdown: false,
            backup_retention: 10,
            notifications: true,
            discord_presence: true,
            minimize_on_launch: false,
            experimental_game_optimization: false,
            automatic_game_memory: false,
            developer_mode: false,
            update_channel: "stable".into(),
            window: None,
        }
    }
}
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum MicrosoftAuthMethod {
    Browser,
    DeviceCode,
}
fn legacy_java_owned()->bool{true}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Account {
    #[serde(default="legacy_java_owned")] pub java_owned: bool,
    #[serde(default)] pub minecraft_profile_id: Option<String>,
    #[serde(default)] pub microsoft_id: Option<String>,
    #[serde(default)] pub avatar: Option<String>,
    pub id: String,
    pub username: String,
    pub expires_at: u64,
    pub last_used: u64,
    #[serde(default)]
    pub reauthentication_required: bool,
    #[serde(default)]
    pub authentication_method: Option<MicrosoftAuthMethod>,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Server {
    pub id: String,
    pub name: String,
    pub address: String,
    pub instance_id: String,
    pub notes: String,
    pub favorite: bool,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CreateInstance {
    pub name: String,
    pub minecraft: String,
    pub loader: Loader,
    pub loader_version: Option<String>,
    pub ram_mb: u64,
    #[serde(default)]
    pub vr: bool,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DownloadTask {
    pub id: String,
    pub label: String,
    pub status: String,
    pub received: u64,
    pub total: Option<u64>,
    pub speed: u64,
    pub error: Option<String>,
    pub source: String,
    pub attempt: u32,
    pub operation_id: Option<String>,
}
#[derive(Debug, Clone, Serialize)]
pub struct Event {
    pub topic: String,
    pub data: Value,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Check {
    pub level: String,
    pub title: String,
    pub detail: String,
}
impl Check {
    pub fn new(level: &str, title: impl Into<String>, detail: impl Into<String>) -> Self {
        Self {
            level: level.into(),
            title: title.into(),
            detail: detail.into(),
        }
    }
}

#[cfg(test)]
pub fn test_instance() -> Instance {
    Instance {
        id: uuid::Uuid::new_v4().to_string(),
        name: "Recovery test".into(),
        minecraft: "1.21.1".into(),
        loader: Loader::Fabric,
        loader_version: Some("0.16.0".into()),
        status: "ready".into(),
        java_major: 21,
        ram_mb: 2048,
        custom_java: None,
        jvm_args: vec![],
        favorite: false,
        vr: false,
        created_at: now(),
        last_played: None,
        playtime_seconds: 0,
        sessions: 0,
        mods: vec![],
        background: None,
    }
}
