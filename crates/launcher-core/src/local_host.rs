//! Local Hosting metadata and control plane. No DNS, router, or public listeners.
use crate::{
    diagnostics::{Diagnostics, MutexExt},
    model::Event,
    security::*,
    spudzware_account::{self, ServiceApi},
    Launcher,
};
use anyhow::{ensure, Context, Result};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::{Arc, Mutex, Weak},
};
use tokio::sync::{broadcast, watch};

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ServerSettings {
    pub ram_mb: u64,
    pub view_distance: u32,
    pub simulation_distance: u32,
    pub max_players: u32,
    pub preferred_local_port: u16,
    pub minecraft_version: String,
    pub software: String,
    #[serde(default)]
    pub java_args: String,
}
impl ServerSettings {
    pub fn validate(&self) -> Result<()> {
        ensure!(
            (512..=131072).contains(&self.ram_mb),
            "Server RAM must be between 512 MB and 128 GB"
        );
        ensure!(
            (2..=64).contains(&self.view_distance) && (2..=64).contains(&self.simulation_distance),
            "View and simulation distances must be between 2 and 64"
        );
        ensure!(
            (1..=1000).contains(&self.max_players),
            "Maximum players must be between 1 and 1000"
        );
        ensure!(
            self.preferred_local_port >= 1024,
            "Invalid preferred loopback port"
        );
        ensure!(
            !self.minecraft_version.is_empty()
                && self.minecraft_version.len() <= 40
                && self.minecraft_version.trim() == self.minecraft_version
                && self
                    .minecraft_version
                    .bytes()
                    .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-' | b'_')
                        || (b == b' ' && self.software != "paper")),
            "Invalid Minecraft server version"
        );
        ensure!(
            ["paper", "vanilla", "fabric", "forge", "neoforge", "quilt"]
                .contains(&self.software.as_str()),
            "ServerPC returned unsupported server software"
        );
        ensure!(
            self.java_args.len() <= 800 && !self.java_args.chars().any(char::is_control),
            "Invalid server Java settings"
        );
        Ok(())
    }
    pub fn supported(&self) -> Result<()> {
        self.validate()?;
        ensure!(self.java_args.trim().is_empty(), "Remote custom Java arguments are not supported. Clear javaArgs in the server settings.");
        Ok(())
    }
    pub fn java_memory_args(&self) -> Vec<String> {
        let initial = (self.ram_mb / 4).clamp(256, 2048).min(self.ram_mb);
        vec![format!("-Xms{initial}M"), format!("-Xmx{}M", self.ram_mb)]
    }
}
pub fn ram_safety(ram: u64, physical: u64, already_reserved: u64) -> Result<Option<String>> {
    ensure!(
        physical >= 3072,
        "At least 3 GB of detected physical RAM is required for safe local hosting"
    );
    let reserve = (physical / 4).max(2048);
    let maximum = physical
        .saturating_sub(reserve)
        .saturating_sub(already_reserved);
    ensure!(ram >= 512 && ram <= maximum,
        "This PC can safely reserve up to {maximum} MB for this server while keeping {reserve} MB for the system and other hosted servers");
    Ok((ram > physical / 2).then(|| "This server uses more than half your physical RAM. Leave room for Minecraft and other applications.".into()))
}
/// Preserve the admission threshold while reporting the actual failed requirement.
pub fn available_ram_safety(ram: u64, available: u64) -> Result<()> {
    let required = ram.checked_add(1024).context("Invalid server memory requirement")?;
    ensure!(available >= required,
        "There is not enough available RAM to start this server safely. Server RAM: {ram} MB; available: {available} MB; required: {required} MB, including 1024 MB for system and Java overhead. Close other applications or reduce server RAM, then retry. Minecraft has not started.");
    Ok(())
}
pub fn server_directory(root: &Path, id: &str) -> Result<PathBuf> {
    let parsed = uuid::Uuid::parse_str(id).context("Invalid local server UUID")?;
    ensure!(
        parsed.to_string() == id,
        "Local server IDs must be canonical UUIDs"
    );
    let base = safe_join(root, "local-servers")?;
    safe_join(&base, id)
}
pub fn validate_hostname(host: &str) -> Result<()> {
    let subdomain = host
        .strip_suffix(".spudzware.net")
        .context("ServerPC returned an untrusted public hostname")?;
    ensure!(
        !subdomain.is_empty()
            && subdomain.len() <= 24
            && !subdomain.starts_with('-')
            && !subdomain.ends_with('-')
            && subdomain
                .bytes()
                .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-'),
        "ServerPC returned an invalid SPUDZWARE hostname"
    );
    Ok(())
}
#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ServerRecord {
    pub id: String,
    pub name: String,
    pub subdomain: String,
    pub hostname: String,
    pub settings: ServerSettings,
    pub status: String,
    #[serde(default)]
    pub tunnel_connected: bool,
    #[serde(default)]
    pub device_id: Option<String>,
}
impl ServerRecord {
    pub fn validate(&self) -> Result<()> {
        uuid::Uuid::parse_str(&self.id)?;
        ensure!(
            uuid::Uuid::parse_str(&self.id)?.to_string() == self.id,
            "Invalid server UUID"
        );
        ensure!(
            !self.name.trim().is_empty()
                && self.name.len() <= 192
                && !self.name.chars().any(char::is_control),
            "Invalid server name"
        );
        validate_hostname(&self.hostname)?;
        ensure!(
            self.hostname == format!("{}.spudzware.net", self.subdomain),
            "ServerPC hostname does not match the subdomain"
        );
        ensure!(
            self.status.len() <= 40 && !self.status.chars().any(char::is_control),
            "Invalid ServerPC status"
        );
        self.settings.validate()
    }
}
#[derive(Deserialize)]
pub struct ServerResponse {
    #[serde(default)]
    pub ok: Option<bool>,
    pub server: ServerRecord,
}
impl ServerResponse {
    pub(crate) fn validate(&self, expected_id: Option<&str>) -> Result<()> {
        ensure!(
            self.ok != Some(false),
            "ServerPC did not confirm the request"
        );
        self.server.validate()?;
        if let Some(id) = expected_id {
            ensure!(self.server.id == id, "ServerPC identity mismatch");
        }
        Ok(())
    }
}
#[derive(Deserialize)]
struct DeleteResponse {
    ok: bool,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ActionResponse {
    ok: bool,
    command_id: String,
    server: ServerRecord,
}
#[derive(Deserialize)]
pub struct ServerList {
    pub servers: Vec<ServerRecord>,
}
#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Capabilities {
    pub enabled: bool,
    pub protocol_version: u32,
    pub websocket_url: String,
    pub max_servers_per_account: u32,
}
impl Capabilities {
    pub fn validate(&self) -> Result<()> {
        ensure!(
            self.enabled,
            "SPUDZWARE Local Hosting is currently disabled"
        );
        spudzware_account::validate_tunnel_url(&self.websocket_url, self.protocol_version)?;
        ensure!(
            (1..=50).contains(&self.max_servers_per_account),
            "Invalid ServerPC account server limit"
        );
        Ok(())
    }
}
// This response must never be logged, serialized, returned to React, or saved.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentCredential {
    pub token: String,
    pub websocket_url: String,
    pub protocol_version: u32,
    pub server: ServerRecord,
}
#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Telemetry {
    pub local_port: Option<u16>,
    pub players: Option<u32>,
    pub ram_used_mb: Option<u64>,
    pub ram_limit_mb: u64,
    pub server_running: bool,
}
#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HostState {
    pub server: ServerRecord,
    pub server_status: String,
    pub tunnel_status: String,
    pub telemetry: Telemetry,
    pub restart_required: bool,
    pub eula_accepted: bool,
    pub message: Option<String>,
    pub account_id: String,
}
#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct DiskState {
    server: ServerRecord,
    account_id: String,
    #[serde(default)]
    deleted: bool,
    #[serde(default)]
    installed: Option<PaperInstall>,
}
#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaperInstall {
    pub minecraft_version: String,
    pub build: u64,
    pub sha256: String,
    pub java_major: u32,
}
pub struct LocalHost {
    pub root: PathBuf,
    pub api: Arc<ServiceApi>,
    pub diagnostics: Arc<Diagnostics>,
    pub events: broadcast::Sender<Event>,
    pub states: Mutex<HashMap<String, HostState>>,
    pub processes: Mutex<HashMap<String, crate::local_server::ProcessHandle>>,
    pub agents: Mutex<HashMap<String, watch::Sender<bool>>>,
    pub reservations: Mutex<HashMap<String, u64>>,
    pub admission: tokio::sync::Mutex<()>,
    device_gate: Mutex<()>,
    gates: Mutex<HashMap<String, Arc<tokio::sync::Mutex<()>>>>,
}
impl LocalHost {
    pub fn new(
        root: PathBuf,
        diagnostics: Arc<Diagnostics>,
        events: broadcast::Sender<Event>,
    ) -> Result<Arc<Self>> {
        let host = Arc::new(Self {
            root,
            api: ServiceApi::new()?,
            diagnostics,
            events,
            states: Mutex::new(HashMap::new()),
            processes: Mutex::new(HashMap::new()),
            agents: Mutex::new(HashMap::new()),
            reservations: Mutex::new(HashMap::new()),
            admission: tokio::sync::Mutex::new(()),
            device_gate: Mutex::new(()),
            gates: Mutex::new(HashMap::new()),
        });
        let base = match safe_join(&host.root, "local-servers") {
            Ok(base) => base,
            Err(e) => {
                host.diagnostics.error("local-host-path", &e.to_string());
                return Ok(host);
            }
        };
        if base.is_dir() {
            let entries = match fs::read_dir(base) {
                Ok(entries) => entries,
                Err(e) => {
                    host.diagnostics
                        .error("local-host-metadata", &e.to_string());
                    return Ok(host);
                }
            };
            for entry in entries.take(1000).flatten() {
                let id = entry.file_name().to_string_lossy().into_owned();
                let result = (|| -> Result<()> {
                    let directory = server_directory(&host.root, &id)?;
                    if !directory.is_dir() {
                        return Ok(());
                    }
                    let path = safe_join(&directory, "spudzware-local.json")?;
                    if !path.is_file() {
                        return Ok(());
                    }
                    let saved: DiskState = serde_json::from_slice(&read_metadata(&path)?)?;
                    saved.server.validate()?;
                    ensure!(
                        saved.server.id == id,
                        "Local server metadata identity mismatch"
                    );
                    if !saved.deleted {
                        host.insert(saved.server, &saved.account_id)?;
                        if let Err(e) = crate::local_server::recover_process(&host, &id) {
                            host.change(&id, |s| {
                                s.server_status = "needs recovery".into();
                                s.message = Some(redact(&e.to_string(), &[]));
                            });
                        }
                    }
                    Ok(())
                })();
                if let Err(e) = result {
                    host.diagnostics
                        .error("local-host-metadata", &format!("{e:#}"));
                }
            }
        }
        Ok(host)
    }
    pub fn change(&self, id: &str, edit: impl FnOnce(&mut HostState)) {
        let state = {
            let mut states = self.states.recover();
            if let Some(state) = states.get_mut(id) {
                edit(state);
                Some(state.clone())
            } else {
                None
            }
        };
        if let Some(state) = state {
            let _ = self.events.send(Event {
                topic: "local-host".into(),
                data: json!(state),
            });
        }
    }
    pub fn state(&self, id: &str) -> Result<HostState> {
        self.states
            .recover()
            .get(id)
            .cloned()
            .context("Local server is not registered on this PC")
    }
    pub fn active(&self) -> usize {
        let mut ids = std::collections::HashSet::new();
        ids.extend(self.processes.recover().keys().cloned());
        ids.extend(self.agents.recover().keys().cloned());
        ids.extend(
            self.states
                .recover()
                .values()
                .filter(|s| ["orphaned", "needs recovery"].contains(&s.server_status.as_str()))
                .map(|s| s.server.id.clone()),
        );
        ids.len()
    }
    pub async fn gate(&self, id: &str) -> tokio::sync::OwnedMutexGuard<()> {
        let gate = self
            .gates
            .recover()
            .entry(id.into())
            .or_insert_with(|| Arc::new(tokio::sync::Mutex::new(())))
            .clone();
        gate.lock_owned().await
    }
    pub fn device_id(&self) -> Result<String> {
        let _guard = self.device_gate.recover();
        let path = safe_join(&self.root, "settings/local-host-device.json")?;
        if path.exists() {
            let value: Value = serde_json::from_slice(&read_metadata(&path)?)?;
            let id = value["deviceId"]
                .as_str()
                .context("Invalid Local Hosting device identity")?;
            uuid::Uuid::parse_str(id)?;
            return Ok(id.into());
        }
        let id = uuid::Uuid::new_v4().to_string();
        atomic_write(&path, &serde_json::to_vec(&json!({"deviceId":id}))?)?;
        Ok(id)
    }
    fn insert(&self, record: ServerRecord, account_id: &str) -> Result<()> {
        record.validate()?;
        let directory = server_directory(&self.root, &record.id)?;
        let eula_path = safe_join(&directory, "eula.txt")?;
        let eula_accepted = read_metadata(&eula_path)
            .and_then(|bytes| Ok(String::from_utf8(bytes)?))
            .ok()
            .map(|s| s.lines().any(|line| line.trim() == "eula=true"))
            .unwrap_or(false);
        let id = record.id.clone();
        self.states
            .recover()
            .entry(id.clone())
            .or_insert_with(|| HostState {
                telemetry: Telemetry {
                    ram_limit_mb: record.settings.ram_mb,
                    ..Default::default()
                },
                server: record.clone(),
                server_status: "offline".into(),
                tunnel_status: "disconnected".into(),
                restart_required: false,
                eula_accepted,
                message: None,
                account_id: account_id.into(),
            });
        self.change(&id, |state| {
            if !state.telemetry.server_running {
                state.telemetry.ram_limit_mb = record.settings.ram_mb;
            }
            state.server = record;
            state.account_id = account_id.into();
        });
        Ok(())
    }
    pub fn persist(&self, id: &str, installed: Option<PaperInstall>, deleted: bool) -> Result<()> {
        let state = self.state(id)?;
        let directory = server_directory(&self.root, id)?;
        let path = safe_join(&directory, "spudzware-local.json")?;
        let previous = if path.is_file() {
            let bytes = read_metadata(&path)?;
            match serde_json::from_slice::<DiskState>(&bytes) {
                Ok(saved) => saved.installed,
                Err(_) => {
                    let backup = safe_join(
                        &self.root,
                        &format!(
                            "backups/damaged-local-server-{id}-{}.json",
                            uuid::Uuid::new_v4()
                        ),
                    )?;
                    atomic_write(&backup,&bytes).context("Damaged server metadata could not be backed up. The original was preserved.")?;
                    self.diagnostics.error("local-server-metadata","Damaged local metadata was backed up before applying the authenticated ServerPC configuration.");
                    None
                }
            }
        } else {
            None
        };
        atomic_write(
            &path,
            &serde_json::to_vec_pretty(&DiskState {
                server: state.server,
                account_id: state.account_id,
                deleted,
                installed: installed.or(previous),
            })?,
        )
    }
    pub fn installed(&self, id: &str) -> Result<Option<PaperInstall>> {
        let path = safe_join(&server_directory(&self.root, id)?, "spudzware-local.json")?;
        if !path.is_file() {
            return Ok(None);
        }
        Ok(serde_json::from_slice::<DiskState>(&read_metadata(&path)?)?.installed)
    }
    pub async fn apply_record(&self, record: ServerRecord, account_id: &str) -> Result<()> {
        record.validate()?;
        let id = record.id.clone();
        let _guard = self.gate(&id).await;
        self.apply_record_locked(record, account_id)
    }
    pub(crate) fn apply_record_locked(&self, record: ServerRecord, account_id: &str) -> Result<()> {
        record.validate()?;
        let id = record.id.clone();
        let previous = self
            .states
            .recover()
            .get(&id)
            .map(|s| s.server.settings.clone());
        let running = self.processes.recover().contains_key(&id);
        self.insert(record, account_id)?;
        self.persist(&id, None, false)?;
        if running && previous.as_ref() != Some(&self.state(&id)?.server.settings) {
            self.change(&id, |s| {
                s.restart_required = true;
                s.message = Some("Restart required to apply these settings.".into());
            });
        } else if !running {
            let state = self.state(&id)?;
            crate::local_server::write_properties(
                &self.root,
                &id,
                &state.server.settings,
                state
                    .telemetry
                    .local_port
                    .unwrap_or(state.server.settings.preferred_local_port),
            )?;
        }
        Ok(())
    }
    pub fn disconnect_agent(&self, id: &str) {
        if let Some(cancel) = self.agents.recover().get(id) {
            let _ = cancel.send(true);
        }
    }
    pub fn disconnect_agents(&self) {
        for cancel in self.agents.recover().values() {
            let _ = cancel.send(true);
        }
    }
    pub async fn refresh(&self) -> Result<Vec<HostState>> {
        let account = self.api.saved_status().await;
        let account_id = account
            .id
            .as_deref()
            .context("Connect your SPUDZWARE account to use Local Hosting")?;
        let response: ServerList = self
            .api
            .request(Method::GET, "/api/launcher/local-host/servers", None)
            .await?;
        ensure!(
            response.servers.len() <= 50,
            "ServerPC returned too many local servers"
        );
        for record in response.servers {
            self.apply_record(record, account_id).await?;
        }
        Ok(self
            .states
            .recover()
            .values()
            .filter(|s| s.account_id == account_id)
            .cloned()
            .collect())
    }
    pub async fn agent_credential(&self, id: &str) -> Result<AgentCredential> {
        server_directory(&self.root, id)?;
        let response: AgentCredential = self
            .api
            .request(
                Method::POST,
                &format!("/api/launcher/local-host/servers/{id}/agent-token"),
                Some(json!({"deviceId":self.device_id()?,"deviceName":"Gaming PC"})),
            )
            .await?;
        response.server.validate()?;
        ensure!(
            response.server.id == id,
            "ServerPC returned a different server identity"
        );
        spudzware_account::tunnel_url(
            &response.websocket_url,
            &response.token,
            response.protocol_version,
        )?;
        let account = self.api.saved_status().await;
        self.apply_record(
            response.server.clone(),
            account
                .id
                .as_deref()
                .context("SPUDZWARE account is disconnected")?,
        )
        .await?;
        Ok(response)
    }
    pub async fn connect(self: &Arc<Self>, app: Weak<Launcher>, id: &str) -> Result<()> {
        if self.agents.recover().contains_key(id) {
            return Ok(());
        }
        let credential = self.agent_credential(id).await?;
        let mut agents = self.agents.recover();
        if agents.contains_key(id) {
            return Ok(());
        }
        let (cancel, receiver) = watch::channel(false);
        agents.insert(id.into(), cancel);
        drop(agents);
        crate::local_host_agent::spawn(self.clone(), app, id.into(), credential, receiver);
        Ok(())
    }
}
impl Launcher {
    pub async fn local_host_dispatch(self: &Arc<Self>, action: &str, p: &Value) -> Result<Value> {
        let host = &self.local_host;
        let id = || p["id"].as_str().context("Missing local server ID");
        match action {
            "spudzware_account_link_start" => Ok(json!(
                host.api
                    .link_start(
                        p["attemptId"].as_str().context("Missing account attempt")?,
                        &host.device_id()?
                    )
                    .await?
            )),
            "spudzware_account_link_poll" => Ok(json!(
                host.api
                    .link_poll(p["attemptId"].as_str().context("Missing account attempt")?)
                    .await?
            )),
            "spudzware_account_link_cancel" => {
                host.api
                    .link_cancel(p["attemptId"].as_str().context("Missing account attempt")?)?;
                Ok(Value::Null)
            }
            "spudzware_account_reset_capabilities" => {
                Ok(json!(host.api.reset_capabilities().await?))
            }
            "spudzware_account_reset_start" => Ok(json!(
                host.api
                    .reset_start(
                        p["attemptId"].as_str().context("Missing account attempt")?,
                        p["email"].as_str().context("Missing email")?
                    )
                    .await?
            )),
            "spudzware_account_reset_verify" => Ok(json!(
                host.api
                    .reset_verify(
                        p["attemptId"].as_str().context("Missing account attempt")?,
                        p["code"].as_str().context("Missing code")?
                    )
                    .await?
            )),
            "spudzware_account_reset_password" => Ok(json!(
                host.api
                    .reset_password(
                        p["attemptId"].as_str().context("Missing account attempt")?,
                        p["newPassword"].as_str().context("Missing password")?,
                        p["confirmation"]
                            .as_str()
                            .context("Missing password confirmation")?
                    )
                    .await?
            )),
            "spudzware_account_reset_cancel" => {
                host.api
                    .reset_cancel(p["attemptId"].as_str().context("Missing account attempt")?)?;
                Ok(Value::Null)
            }
            "spudzware_account_status" => Ok(json!(host.api.status().await)),
            "spudzware_account_login" => Ok(json!(
                host.api
                    .login(
                        p["email"].as_str().context("Missing email")?,
                        p["password"].as_str().context("Missing password")?
                    )
                    .await?
            )),
            "spudzware_account_disconnect" => {
                host.api.disconnect().await?;
                host.disconnect_agents();
                Ok(Value::Null)
            }
            "local_host_pack_preview" => {
                let path =
                    std::path::PathBuf::from(p["path"].as_str().context("Missing modpack upload")?);
                crate::tasks::blocking(move || {
                    Ok::<_, anyhow::Error>(json!(
                        crate::pack_workflow::inspect_pack(&path, true)?.preview
                    ))
                })
                .await?
            }
            "local_host_pack_create" => self.server_pack_create(p).await,
            "local_host_pack_info" => self.server_pack_info(id()?),
            "local_host_capabilities" => {
                let c: Capabilities = host
                    .api
                    .public("/api/launcher/local-host/capabilities")
                    .await?
                    .context("Local Hosting capabilities are unavailable")?;
                c.validate()?;
                Ok(json!(c))
            }
            "local_host_connection_check" => crate::hosting_probe::check(self, id()?).await,
            "local_host_list" => {
                let ids: Vec<_> = host.states.recover().keys().cloned().collect();
                for id in ids {
                    if let Err(e) = crate::local_server::recover_process(host, &id) {
                        host.change(&id, |s| {
                            s.server_status = "needs recovery".into();
                            s.message = Some(redact(&e.to_string(), &[]));
                        });
                    }
                }
                let account = host.api.status().await;
                let refreshed = if account.connected {
                    host.refresh().await
                } else {
                    Ok(Vec::new())
                };
                let error = refreshed
                    .as_ref()
                    .err()
                    .map(|e| redact(&format!("{e:#}"), &[]));
                let servers: Vec<_> = host
                    .states
                    .recover()
                    .values()
                    .filter(|s| {
                        s.telemetry.server_running
                            || ["orphaned", "needs recovery"].contains(&s.server_status.as_str())
                            || account.id.as_deref() == Some(&s.account_id)
                    })
                    .cloned()
                    .collect();
                Ok(json!({"account":account,"servers":servers,"error":error}))
            }
            "local_host_create" | "local_host_update" => {
                let name = p["name"].as_str().context("Missing server name")?;
                let subdomain = p["subdomain"]
                    .as_str()
                    .context("Missing SPUDZWARE subdomain")?;
                ensure!(
                    !name.trim().is_empty()
                        && name.len() <= 192
                        && !name.chars().any(char::is_control),
                    "Enter a server name of up to 48 characters"
                );
                validate_hostname(&format!("{subdomain}.spudzware.net"))?;
                let settings: ServerSettings = serde_json::from_value(p["settings"].clone())?;
                settings.supported()?;
                let physical = self
                    .runtime_cache
                    .recover()
                    .as_ref()
                    .and_then(|v| v["system"]["ram_mb"].as_u64())
                    .unwrap_or(0);
                ram_safety(settings.ram_mb, physical, 0)?;
                let path = if action == "local_host_create" {
                    "/api/launcher/local-host/servers".into()
                } else {
                    server_directory(&host.root, id()?)?;
                    format!("/api/launcher/local-host/servers/{}", id()?)
                };
                let selected =
                    crate::server_loaders::choose(self, &settings, p["loaderVersion"].as_str())
                        .await?;
                crate::tasks::commit(
                    "Saving the requested server settings to ServerPC; no automatic retry",
                )?;
                let (response, account_id): (ServerResponse, String) = host
                    .api
                    .request_owned(
                        if action == "local_host_create" {
                            Method::POST
                        } else {
                            Method::PATCH
                        },
                        &path,
                        Some(json!({"name":name.trim(),"subdomain":subdomain,"settings":settings})),
                    )
                    .await?;
                response.validate(if action == "local_host_update" {
                    Some(id()?)
                } else {
                    None
                })?;
                ensure!(response.server.settings.software==settings.software&&response.server.settings.minecraft_version==settings.minecraft_version,"ServerPC returned different Minecraft or server software settings. Refresh Local Hosting before retrying");
                host.apply_record(response.server.clone(), &account_id)
                    .await?;
                let directory = server_directory(&host.root, &response.server.id)?;
                let previous = crate::server_loaders::selection(&directory, &settings)?
                    .and_then(|s| s.loader_version);
                crate::server_loaders::save_selection(&directory, &settings, selected.clone())?;
                if previous != selected
                    && host.processes.recover().contains_key(&response.server.id)
                {
                    host.change(&response.server.id, |s| s.restart_required = true);
                }
                Ok(json!(host.state(&response.server.id)?))
            }
            "local_host_whitelist" => {
                let id = id()?;
                server_directory(&host.root, id)?;
                let _guard = host.gate(id).await;
                let _state = host.state(id)?;
                if let Some(value) = p.get("enabled") {
                    let enabled = value.as_bool().context("Whitelist selection must be true or false")?;
                    crate::local_server::recover_process(host, id)?;
                    let state = host.state(id)?;
                    ensure!(!state.telemetry.server_running && !host.processes.recover().contains_key(id)
                        && !["installing", "starting", "stopping", "orphaned", "needs recovery"].contains(&state.server_status.as_str()),
                        "Stop and save this server before changing whitelist access");
                    crate::local_server::set_whitelist(&host.root, id, enabled)?;
                }
                Ok(json!({"enabled": crate::local_server::whitelist_enabled(&host.root, id)?}))
            }
            "local_host_delete" => {
                let id = id()?;
                server_directory(&host.root, id)?;
                let _guard = host.gate(id).await;
                ensure!(
                    !host.processes.recover().contains_key(id)
                        && !["orphaned", "needs recovery"]
                            .contains(&host.state(id)?.server_status.as_str()),
                    "Stop this hosted server before deleting its public route"
                );
                let response: DeleteResponse = host
                    .api
                    .request(
                        Method::DELETE,
                        &format!("/api/launcher/local-host/servers/{id}"),
                        None,
                    )
                    .await?;
                ensure!(response.ok, "ServerPC did not confirm route deletion");
                host.disconnect_agent(id);
                host.persist(id, None, true)?;
                host.states.recover().remove(id);
                Ok(json!({"filesRetained":true}))
            }
            "local_host_status" => {
                let id = id()?;
                server_directory(&host.root, id)?;
                let response: ServerResponse = host
                    .api
                    .request(
                        Method::GET,
                        &format!("/api/launcher/local-host/servers/{id}/status"),
                        None,
                    )
                    .await?;
                response.validate(Some(id))?;
                Ok(json!(response.server))
            }
            "local_host_action" => {
                let id = id()?;
                server_directory(&host.root, id)?;
                let action = p["action"].as_str().context("Missing server action")?;
                ensure!(
                    ["start", "stop", "restart", "apply_settings", "status"].contains(&action),
                    "Unsupported server action"
                );
                let value: ActionResponse = host
                    .api
                    .request(
                        Method::POST,
                        &format!("/api/launcher/local-host/servers/{id}/action"),
                        Some(json!({"action":action})),
                    )
                    .await?;
                ensure!(value.ok, "ServerPC did not confirm the hosting command");
                ensure!(value.server.id == id, "ServerPC identity mismatch");
                value.server.validate()?;
                let command_id = uuid::Uuid::parse_str(&value.command_id)
                    .context("Invalid ServerPC command identity")?;
                ensure!(
                    command_id.to_string() == value.command_id,
                    "Invalid ServerPC command identity"
                );
                Ok(json!({"ok":true,"commandId":value.command_id}))
            }
            "local_host_start" | "local_host_restart" => {
                let id = id()?;
                if p["acceptEula"].as_bool() == Some(true) {
                    crate::local_server::accept_eula(&host.root, id)?;
                    host.change(id, |s| s.eula_accepted = true);
                }
                ensure!(
                    host.state(id)?.eula_accepted,
                    "Accept the Minecraft EULA before the first server start"
                );
                if let Some(t)=crate::tasks::current(){t.installation(crate::install_state::Installation::server(id.into()),id);}
                crate::tasks::component_begin("prepare")?;
                ensure!(host.api.status().await.connected,"SPUDZWARE SIGN-IN REQUIRED. Sign in to connect your public address.");
                drop(host.agent_credential(id).await?);
                crate::tasks::component_complete("prepare",false)?;crate::tasks::component_begin("server")?;
                if action == "local_host_restart" {
                    crate::local_server::stop(host, id).await?;
                }
                if let Err(e) = crate::local_server::start(self.clone(), id).await {
                    host.disconnect_agent(id);
                    return Err(e);
                }
                crate::tasks::component_complete("server",false)?;crate::tasks::component_begin("configure")?;crate::tasks::component_complete("configure",false)?;
                crate::tasks::component_begin("world")?;
                let deadline=tokio::time::Instant::now()+std::time::Duration::from_secs(185);
                loop {crate::tasks::check()?;let state=host.state(id)?;if state.server_status=="online"&&state.telemetry.server_running{break;}
                    ensure!(state.telemetry.server_running&&!matches!(state.server_status.as_str(),"error"|"offline"),"SERVER FAILED TO START. View the server log and retry.");
                    ensure!(tokio::time::Instant::now()<deadline,"SERVER FAILED TO START. Minecraft did not become ready; view the server log.");tokio::time::sleep(std::time::Duration::from_millis(250)).await;
                }
                crate::tasks::component_complete("world",false)?;crate::tasks::component_begin("address")?;
                host.connect(Arc::downgrade(self),id).await?;
                let deadline=tokio::time::Instant::now()+std::time::Duration::from_secs(30);
                loop {crate::tasks::check()?;let state=host.state(id)?;if state.tunnel_status=="connected"{break;}
                    ensure!(!matches!(state.tunnel_status.as_str(),"error"|"unauthorized")&&tokio::time::Instant::now()<deadline,"SPUDZWARE CONNECTION FAILED. Minecraft is running locally. Retry the public address connection.");tokio::time::sleep(std::time::Duration::from_millis(250)).await;
                }
                crate::tasks::component_complete("address",false)?;
                Ok(json!(host.state(id)?))
            }
            "local_host_retry_connection" => {
                let id=id()?;let state=host.state(id)?;ensure!(state.server_status=="online"&&state.telemetry.server_running,"Start Minecraft before reconnecting its address");
                ensure!(host.api.status().await.connected,"SPUDZWARE SIGN-IN REQUIRED");drop(host.agent_credential(id).await?);
                host.disconnect_agent(id);let deadline=tokio::time::Instant::now()+std::time::Duration::from_secs(5);
                while host.agents.recover().contains_key(id){ensure!(tokio::time::Instant::now()<deadline,"The previous connection is closing; retry shortly");tokio::time::sleep(std::time::Duration::from_millis(100)).await;}
                host.connect(Arc::downgrade(self),id).await?;Ok(json!(host.state(id)?))
            }
            "local_host_stop" => {
                let id = id()?;
                crate::local_server::stop(host, id).await?;
                host.disconnect_agent(id);
                Ok(json!(host.state(id)?))
            }
            "local_host_stop_all" => {
                ensure!(!host.states.recover().values().any(|s|["orphaned","needs recovery"].contains(&s.server_status.as_str())),"A previous server process needs recovery. Review it in Local Hosting before exiting.");
                let ids: Vec<_> = host.processes.recover().keys().cloned().collect();
                for id in ids {
                    crate::local_server::stop(host, &id).await?;
                }
                host.disconnect_agents();
                Ok(Value::Null)
            }
            "local_host_force_stop" => {
                ensure!(
                    p["confirmForce"].as_bool() == Some(true),
                    "An explicit force-stop confirmation is required"
                );
                let id = id()?;
                let _guard = host.gate(id).await;
                crate::local_server::force_stop_recovered(host, id)?;
                host.diagnostics.log("launcher.log","WARN","local-server-recovery","User explicitly stopped the verified process from an interrupted hosting session; unsaved progress may be lost.");
                Ok(Value::Null)
            }
            "local_host_files" | "local_host_logs" => {
                let directory = server_directory(&host.root, id()?)?;
                let path = if action == "local_host_logs" {
                    safe_join(&directory, "logs")?
                } else {
                    directory
                };
                fs::create_dir_all(&path)?;
                crate::open_recovery_path(&path)?;
                Ok(Value::Null)
            }
            "local_host_log_tail" => {
                let path = safe_join(
                    &server_directory(&host.root, id()?)?,
                    "logs/spudzware-console.log",
                )?;
                let mut file =
                    fs::File::open(path).context("This server has no console log yet")?;
                use std::io::{Read, Seek, SeekFrom};
                let length = file.metadata()?.len();
                file.seek(SeekFrom::Start(length.saturating_sub(256 * 1024)))?;
                let mut text = String::new();
                file.take(256 * 1024).read_to_string(&mut text)?;
                Ok(json!(redact(&text, &[])))
            }
            "local_host_paper_versions" => crate::local_server::paper_versions(self).await,
            _ => anyhow::bail!("Unknown Local Hosting action"),
        }
    }
}
