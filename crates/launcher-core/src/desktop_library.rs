//! Desktop-only collection preferences and read-only save discovery.
//! These records never replace instance, world, account or game settings.
use crate::{model::Instance, security::*, storage::Store, text, Launcher};
use anyhow::{ensure, Context, Result};
use flate2::read::GzDecoder;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{collections::BTreeMap, fs, io::Read, path::{Path, PathBuf}, time::UNIX_EPOCH};

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct InstanceLabels {
    pub group: String,
    pub tags: Vec<String>,
}
#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct HomePreferences {
    pub background: String,
    pub compact: bool,
    pub pinned: Vec<String>,
    pub custom_background: Option<String>,
}
impl Default for HomePreferences {
    fn default() -> Self {
        Self { background: "instance".into(), compact: false, pinned: vec![], custom_background: None }
    }
}
#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct DesktopLibrary {
    pub schema: u32,
    pub home: HomePreferences,
    pub instances: BTreeMap<String, InstanceLabels>,
}
impl Default for DesktopLibrary {
    fn default() -> Self { Self { schema: 1, home: HomePreferences::default(), instances: BTreeMap::new() } }
}
fn clean_label(value: &str, max: usize) -> Result<String> {
    let value = value.trim();
    ensure!(value.chars().count() <= max && !value.chars().any(char::is_control), "Use a label of at most {max} characters without control characters");
    Ok(value.into())
}
pub fn labels(group: &str, tags: &[String]) -> Result<InstanceLabels> {
    ensure!(tags.len() <= 12, "Use at most 12 tags per instance");
    let mut result = InstanceLabels { group: clean_label(group, 32)?, tags: vec![] };
    for tag in tags {
        let tag = clean_label(tag, 24)?;
        if !tag.is_empty() && !result.tags.iter().any(|s| s.to_lowercase() == tag.to_lowercase()) { result.tags.push(tag); }
    }
    Ok(result)
}
impl DesktopLibrary {
    pub fn validate(&self) -> Result<()> {
        ensure!(self.schema == 1 && self.instances.len() <= 10000, "Unsupported collection preferences; the original record was preserved");
        ensure!(matches!(self.home.background.as_str(), "default" | "instance" | "custom" | "builtin:meadow" | "builtin:twilight" | "builtin:mesa" | "builtin:frost"), "Unknown Home background");
        ensure!(self.home.pinned.len() <= 24, "Pin at most 24 instances");
        for id in &self.home.pinned { valid_id(id)?; }
        if let Some(name) = &self.home.custom_background {
            ensure!(name.len() == 68 && name.ends_with(".png") && name.as_bytes()[..64].iter().all(|c| c.is_ascii_hexdigit()), "Invalid managed background");
        }
        for (id, row) in &self.instances { valid_id(id)?; labels(&row.group, &row.tags)?; }
        Ok(())
    }
}

#[derive(Debug, Default, Clone)]
struct LevelInfo {
    name: Option<String>, last_played: Option<u64>, version: Option<String>,
    game_type: Option<i32>, hardcore: bool, data_version: Option<i32>, found_data: bool,
}
// Skip unrelated NBT payloads without constructing an in-memory world tree.
struct Nbt<'a> { bytes: &'a [u8], position: usize, nodes: usize, info: LevelInfo }
impl<'a> Nbt<'a> {
    fn take(&mut self, count: usize) -> Result<&'a [u8]> {
        let end = self.position.checked_add(count).context("Invalid NBT length")?;
        ensure!(end <= self.bytes.len(), "Truncated world metadata");
        let result = &self.bytes[self.position..end]; self.position = end; Ok(result)
    }
    fn byte(&mut self) -> Result<u8> { Ok(self.take(1)?[0]) }
    fn string(&mut self) -> Result<String> {
        let count = u16::from_be_bytes(self.take(2)?.try_into()?) as usize;
        Ok(String::from_utf8_lossy(self.take(count)?).into_owned())
    }
    fn count(&mut self) -> Result<usize> {
        let value = i32::from_be_bytes(self.take(4)?.try_into()?);
        ensure!(value >= 0, "Invalid NBT array length"); Ok(value as usize)
    }
    fn payload(&mut self, tag: u8, depth: usize, scope: u8, name: &str) -> Result<()> {
        self.nodes += 1;
        ensure!(depth <= 64 && self.nodes <= 100000, "World metadata is too complex");
        match tag {
            1 => { let value = self.byte()?; if scope == 1 && name == "hardcore" { self.info.hardcore = value != 0; } }
            2 => { self.take(2)?; }
            3 => { let value = i32::from_be_bytes(self.take(4)?.try_into()?); if scope == 1 {
                match name { "GameType" => self.info.game_type = Some(value), "DataVersion" => self.info.data_version = Some(value), _ => {} }
            } }
            4 => { let value = i64::from_be_bytes(self.take(8)?.try_into()?); if scope == 1 && name == "LastPlayed" && value > 0 { self.info.last_played = Some(value as u64 / 1000); } }
            5 => { self.take(4)?; }
            6 => { self.take(8)?; }
            7 | 11 | 12 => { let width = match tag { 11 => 4, 12 => 8, _ => 1 }; let count = self.count()?.checked_mul(width).context("Invalid NBT array")?; self.take(count)?; }
            8 => { let value = self.string()?; if scope == 1 && name == "LevelName" { self.info.name = Some(display_name(&value)); } else if scope == 2 && name == "Name" { self.info.version = Some(display_name(&value)); } }
            9 => { let child = self.byte()?; let count = self.count()?; ensure!(count <= 100000 && (child != 0 || count == 0), "Invalid NBT list"); for _ in 0..count { self.payload(child, depth + 1, 3, "")?; } }
            10 => {
                let next_scope = if depth == 0 { 0 } else if scope == 0 && name == "Data" { self.info.found_data = true; 1 } else if scope == 1 && name == "Version" { 2 } else { 3 };
                loop { let child = self.byte()?; if child == 0 { break; } let key = self.string()?; self.payload(child, depth + 1, next_scope, &key)?; }
            }
            _ => anyhow::bail!("Unsupported world metadata tag"),
        }
        Ok(())
    }
}
fn display_name(value: &str) -> String {
    let mut skip = false;
    value.chars().filter(|c| { if skip { skip = false; return false; } if *c == '§' { skip = true; return false; } !c.is_control() }).take(180).collect()
}
fn level_info(path: &Path) -> Result<LevelInfo> {
    let file = fs::File::open(path)?;
    ensure!(file.metadata()?.len() <= 8 * 1024 * 1024, "World metadata is larger than 8 MB");
    let mut bytes = Vec::new(); file.take(8 * 1024 * 1024 + 1).read_to_end(&mut bytes)?;
    ensure!(bytes.len() <= 8 * 1024 * 1024, "World metadata is larger than 8 MB");
    if bytes.starts_with(&[0x1f, 0x8b]) {
        let mut decoded = Vec::new(); GzDecoder::new(&bytes[..]).take(8 * 1024 * 1024 + 1).read_to_end(&mut decoded)?;
        ensure!(decoded.len() <= 8 * 1024 * 1024, "Expanded world metadata is larger than 8 MB"); bytes = decoded;
    }
    let mut reader = Nbt { bytes: &bytes, position: 0, nodes: 0, info: LevelInfo::default() };
    ensure!(reader.byte()? == 10, "World metadata has no root compound"); reader.string()?;
    reader.payload(10, 0, 0, "")?;
    ensure!(reader.info.found_data, "World metadata has no Data compound");
    Ok(reader.info)
}
fn world_folder(app: &Launcher, id: &str, folder: &str) -> Result<PathBuf> {
    app.store.instance(id)?;
    ensure!(!folder.contains('/'), "Choose a world in this instance");
    let saves = safe_join(&app.store.game(id)?, "saves")?;
    let path = safe_join(&saves, folder)?;
    ensure!(path.is_dir(), "This world no longer exists in its instance");
    Ok(path)
}
pub fn supports_world_quick_play(metadata: &Value) -> bool {
    fn contains(value: &Value, needle: &str) -> bool {
        match value { Value::String(s) => s == needle, Value::Array(a) => a.iter().any(|v| contains(v, needle)), Value::Object(m) => m.values().any(|v| contains(v, needle)), _ => false }
    }
    contains(&metadata["arguments"]["game"], "--quickPlaySingleplayer")
}
impl Launcher {
    pub fn desktop_snapshot(&self) -> Value {
        match self.store.desktop_library() {
            Ok(config) => {
                let path = config.home.custom_background.as_ref().and_then(|name| safe_join(&self.store.root.join("settings/home-artwork"), name).ok()).filter(|p| p.is_file());
                json!({"preferences":config,"background_path":path,"error":null})
            }
            Err(error) => json!({"preferences":DesktopLibrary::default(),"background_path":null,"error":format!("Collection preferences could not be read: {error}. The saved record is preserved.")}),
        }
    }
    pub fn organize_instance(&self, id: &str, group: &str, tags: &[String]) -> Result<Value> {
        self.store.instance(id)?;
        let row = labels(group, tags)?;
        self.store.update_desktop_library(|config| { config.instances.insert(id.into(), row); Ok(()) })?;
        self.changed(); Ok(self.desktop_snapshot())
    }
    pub fn home_preferences(&self, payload: &Value) -> Result<Value> {
        let background = payload["background"].as_str().context("Choose a Home background")?.to_string();
        let compact = payload["compact"].as_bool().context("Choose a Home layout")?;
        let pinned: Vec<String> = serde_json::from_value(payload["pinned"].clone())?;
        ensure!(pinned.len() <= 24, "Pin at most 24 instances");
        let mut unique = std::collections::BTreeSet::new();
        for id in &pinned { self.store.instance(id)?; ensure!(unique.insert(id.clone()), "An instance was pinned twice"); }
        self.store.update_desktop_library(|config| {
            ensure!(background != "custom" || config.home.custom_background.is_some(), "Upload a background first");
            config.home.background = background; config.home.compact = compact; config.home.pinned = pinned; Ok(())
        })?;
        self.changed(); Ok(self.desktop_snapshot())
    }
    pub fn home_background_import(&self, path: &Path) -> Result<Value> {
        use sha2::{Digest, Sha256};
        let file = fs::File::open(path)?;
        ensure!(file.metadata()?.is_file() && file.metadata()?.len() <= 8 * 1024 * 1024, "Choose an image smaller than 8 MB");
        let mut input = Vec::new(); file.take(8 * 1024 * 1024 + 1).read_to_end(&mut input)?;
        let png = crate::artwork::home_background(&input)?;
        let name = format!("{}.png", hex::encode(Sha256::digest(&png)));
        let folder = safe_join(&self.store.root, "settings/home-artwork")?;
        let destination = safe_join(&folder, &name)?;
        atomic_write(&destination, &png)?;
        self.store.update_desktop_library(|config| { config.home.custom_background = Some(name); Ok(()) })?;
        self.changed(); Ok(self.desktop_snapshot())
    }
    pub fn desktop_worlds(&self, only: Option<&str>) -> Result<Value> {
        let instances = if let Some(id) = only { vec![self.store.instance(id)?] } else { self.store.instances()? };
        let mut rows = Vec::new(); let mut warnings = Vec::new();
        for instance in instances {
            crate::tasks::check()?;
            let saves = match safe_join(&self.store.game(&instance.id)?, "saves") { Ok(p) => p, Err(e) => { warnings.push(format!("{}: {e}", instance.name)); continue; } };
            if !saves.exists() { continue; }
            let directories = match fs::read_dir(&saves) { Ok(d) => d, Err(e) => { warnings.push(format!("{}: {e}", instance.name)); continue; } };
            let metadata = read_metadata(&self.store.game(&instance.id)?.join("launch.json")).ok().and_then(|b| serde_json::from_slice::<Value>(&b).ok()).unwrap_or(Value::Null);
            let quick_play = supports_world_quick_play(&metadata);
            for entry in directories {
                crate::tasks::check()?;
                ensure!(rows.len() < 10000, "This collection contains too many worlds to display at once");
                let entry = match entry { Ok(e) => e, Err(e) => { warnings.push(format!("{}: {e}", instance.name)); continue; } };
                let folder = entry.file_name().to_string_lossy().into_owned();
                let path = match world_folder(self, &instance.id, &folder) { Ok(path) => path, Err(_) => continue };
                let level = match safe_join(&path, "level.dat") { Ok(p) if p.is_file() => p, _ => continue };
                let info = level_info(&level);
                let warning = info.as_ref().err().map(|e| format!("World metadata could not be read: {e}. Open it manually in Minecraft."));
                let info = info.unwrap_or_default();
                let thumbnail = safe_join(&path, "icon.png").ok().filter(|p| fs::metadata(p).is_ok_and(|m| m.is_file() && m.len() <= 1024 * 1024));
                let modified = fs::metadata(&level).and_then(|m| m.modified()).ok().and_then(|t| t.duration_since(UNIX_EPOCH).ok()).map(|v| v.as_secs()).unwrap_or(0);
                let version_matches = info.version.as_ref().is_some_and(|v| v == &instance.minecraft);
                let warning = warning.or_else(|| if version_matches { None } else { Some(match info.version.as_deref() { Some(version) => format!("Last opened in {version}. Open Singleplayer to review Minecraft's version warning."), None => "Save version is unavailable. Open Singleplayer to review this world.".into() }) });
                rows.push(json!({"instance_id":instance.id,"instance_name":instance.name,"minecraft":instance.minecraft,"loader":instance.loader,"folder":folder,"name":info.name.filter(|s| !s.is_empty()).unwrap_or_else(|| folder.clone()),"last_played":info.last_played,"modified":modified,"version":info.version,"data_version":info.data_version,"mode":if info.hardcore {"Hardcore"} else {match info.game_type {Some(0)=>"Survival",Some(1)=>"Creative",Some(2)=>"Adventure",Some(3)=>"Spectator",_=>"Unknown"}},"thumbnail":thumbnail,"quick_play":quick_play && warning.is_none(),"warning":warning}));
            }
        }
        rows.sort_by_key(|r| std::cmp::Reverse(r["last_played"].as_u64().unwrap_or(r["modified"].as_u64().unwrap_or(0))));
        Ok(json!({"worlds":rows,"warnings":warnings}))
    }
    pub fn desktop_world_sizes(&self, targets: &[(String, String)]) -> Result<Value> {
        ensure!(targets.len() <= 100, "Measure at most 100 worlds at a time");
        let mut rows = Vec::new();
        for (id, folder) in targets {
            crate::tasks::check()?;
            let measured = (|| -> Result<u64> {
                let path = world_folder(self, id, folder)?;
                let mut size = 0u64;
                let mut visited = 0u64;
                for entry in walkdir::WalkDir::new(&path).follow_links(false) {
                    crate::tasks::check()?;
                    if visited % 128 == 0 { ensure!(!self.tasks.list().iter().any(|t| t.action == "launch" && t.status == "running"), "World size measurement paused for Minecraft launch"); }
                    visited += 1;
                    let entry = entry?;
                    let relative = entry.path().strip_prefix(&path)?.to_string_lossy().replace('\\', "/");
                    if !relative.is_empty() { safe_join(&path, &relative)?; }
                    if entry.file_type().is_file() { size = size.saturating_add(entry.metadata()?.len()); }
                }
                Ok(size)
            })();
            rows.push(json!({"instance_id":id,"folder":folder,"size":measured.as_ref().ok(),"error":measured.err().map(|e| e.to_string())}));
        }
        Ok(json!(rows))
    }
    pub(crate) fn validate_world_target(&self, instance: &Instance, folder: &str) -> Result<()> {
        let path = world_folder(self, &instance.id, folder)?;
        let info = level_info(&safe_join(&path, "level.dat")?).context("This world must be opened manually in Minecraft")?;
        ensure!(info.version.as_ref().is_some_and(|v| v == &instance.minecraft), "Open this world manually in Singleplayer to review Minecraft's version warning");
        let metadata: Value = serde_json::from_slice(&read_metadata(&self.store.game(&instance.id)?.join("launch.json"))?)?;
        ensure!(supports_world_quick_play(&metadata), "This version does not support direct world launch. Open Minecraft and select Singleplayer instead.");
        Ok(())
    }
    pub fn desktop_world_open(&self, id: &str, folder: &str) -> Result<()> { open::that(world_folder(self, id, folder)?)?; Ok(()) }
    pub async fn desktop_dispatch(self: &std::sync::Arc<Self>, action: &str, payload: &Value) -> Result<Value> {
        match action {
            "desktop_organize" => self.organize_instance(text(payload, "id")?, text(payload, "group")?, &serde_json::from_value::<Vec<String>>(payload["tags"].clone())?),
            "desktop_home_save" => self.home_preferences(payload),
            "desktop_home_background" => { let app = self.clone(); let path = PathBuf::from(text(payload, "path")?); crate::tasks::blocking(move || app.home_background_import(&path)).await? }
            "desktop_worlds" => { let app = self.clone(); let id = payload["id"].as_str().map(String::from); crate::tasks::blocking(move || app.desktop_worlds(id.as_deref())).await? }
            "desktop_recent_world" => { let app = self.clone(); crate::tasks::blocking(move || { let value = app.desktop_worlds(None)?; Ok(value["worlds"].as_array().and_then(|a| a.iter().find(|w| w["last_played"].as_u64().is_some())).cloned().unwrap_or(Value::Null)) }).await? }
            "desktop_world_sizes" => { let app = self.clone(); let targets: Vec<(String, String)> = serde_json::from_value(payload["targets"].clone())?; crate::tasks::blocking(move || app.desktop_world_sizes(&targets)).await? }
            "desktop_world_open" => { self.desktop_world_open(text(payload, "id")?, text(payload, "folder")?)?; Ok(Value::Null) }
            _ => anyhow::bail!("Unknown desktop collection action"),
        }
    }
}

impl Store {
    pub fn desktop_library(&self) -> Result<DesktopLibrary> { self.read_desktop_record() }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    pub(super) fn level(name: &str, last: i64) -> Vec<u8> {
        fn key(out: &mut Vec<u8>, tag: u8, name: &str) { out.push(tag); out.extend_from_slice(&(name.len() as u16).to_be_bytes()); out.extend_from_slice(name.as_bytes()); }
        let mut out = vec![]; key(&mut out, 10, ""); key(&mut out, 10, "Data"); key(&mut out, 8, "LevelName"); out.extend_from_slice(&(name.len() as u16).to_be_bytes()); out.extend_from_slice(name.as_bytes());
        key(&mut out, 4, "LastPlayed"); out.extend_from_slice(&last.to_be_bytes()); key(&mut out, 3, "GameType"); out.extend_from_slice(&1i32.to_be_bytes()); key(&mut out, 10, "Version"); key(&mut out, 8, "Name"); out.extend_from_slice(&6u16.to_be_bytes()); out.extend_from_slice(b"1.21.1"); out.extend_from_slice(&[0,0,0]); out
    }
    fn fixture(app: &Launcher, folder: &str) -> Instance {
        let instance = crate::model::test_instance(); app.store.put_instance(&instance).unwrap();
        let saves = app.store.game(&instance.id).unwrap().join("saves").join(folder); fs::create_dir_all(&saves).unwrap();
        let mut compressed = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::default()); compressed.write_all(&level("§aMy 世界", 1700000000123)).unwrap(); fs::write(saves.join("level.dat"), compressed.finish().unwrap()).unwrap();
        fs::write(app.store.game(&instance.id).unwrap().join("launch.json"), br#"{"arguments":{"game":[{"rules":[{"action":"allow","features":{"is_quick_play_singleplayer":true}}],"value":["--quickPlaySingleplayer","${quickPlaySingleplayer}"]}]}}"#).unwrap(); instance
    }
    #[test] fn discovers_real_nbt_across_instances_without_changing_worlds() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap(); let i = fixture(&app, "Folder name");
        let world = app.store.game(&i.id).unwrap().join("saves/Folder name/level.dat"); let before = fs::read(&world).unwrap();
        let rows = app.desktop_worlds(None).unwrap(); let row = &rows["worlds"][0]; assert_eq!(row["name"], "My 世界"); assert_eq!(row["folder"], "Folder name"); assert_eq!(row["version"], "1.21.1"); assert_eq!(row["last_played"], 1700000000u64); assert_eq!(row["mode"], "Creative"); assert_eq!(row["quick_play"], true);
        let sizes = app.desktop_world_sizes(&[(i.id.clone(), "Folder name".into())]).unwrap(); assert_eq!(sizes[0]["size"], before.len()); assert_eq!(fs::read(world).unwrap(), before); assert!(app.validate_world_target(&i, "Folder name").is_ok());
    }
    #[test] fn corrupt_world_is_visible_and_does_not_hide_healthy_worlds() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap(); let i = fixture(&app, "Healthy"); let broken = app.store.game(&i.id).unwrap().join("saves/Broken"); fs::create_dir_all(&broken).unwrap(); fs::write(broken.join("level.dat"), b"broken").unwrap();
        assert_eq!(app.desktop_worlds(None).unwrap()["worlds"].as_array().unwrap().len(), 2); assert!(app.validate_world_target(&i, "Broken").is_err()); assert_eq!(fs::read(broken.join("level.dat")).unwrap(), b"broken");
        for folder in ["../Healthy", "Healthy/../Healthy", "C:/outside", "", ".."] { assert!(app.validate_world_target(&i, folder).is_err()); }
    }
    #[test] fn corrupt_or_oversized_nbt_is_bounded() {
        let root = tempfile::tempdir().unwrap(); let p = root.path().join("level.dat");
        for bytes in [vec![10,0,0,7,0,1,b'x',255,255,255,255], vec![0], vec![10,0,20]] { fs::write(&p, bytes).unwrap(); assert!(level_info(&p).is_err()); }
        let mut compressed = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast()); compressed.write_all(&vec![0; 9*1024*1024]).unwrap(); fs::write(&p, compressed.finish().unwrap()).unwrap(); assert!(level_info(&p).is_err());
    }
    #[test] fn labels_and_home_survive_restart_without_touching_instance_settings() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap(); let i = fixture(&app, "World"); let before = serde_json::to_value(app.store.instance(&i.id).unwrap()).unwrap();
        app.organize_instance(&i.id, " Survival ", &[" Friends ".into(), "friends".into(), "Co-op".into()]).unwrap(); app.home_preferences(&json!({"background":"builtin:meadow","compact":true,"pinned":[i.id]})).unwrap(); drop(app);
        let app = Launcher::new(root.path().join("app")).unwrap(); let data = app.store.desktop_library().unwrap(); assert_eq!(data.instances[&i.id].group, "Survival"); assert_eq!(data.instances[&i.id].tags, vec!["Friends", "Co-op"]); assert!(data.home.compact); assert_eq!(data.home.pinned, vec![i.id.clone()]); assert_eq!(serde_json::to_value(app.store.instance(&i.id).unwrap()).unwrap(), before);
        assert!(app.organize_instance(&i.id, "bad\nlabel", &[]).is_err()); assert!(app.home_preferences(&json!({"background":"../../outside","compact":false,"pinned":[]})).is_err()); assert_eq!(app.store.desktop_library().unwrap().home.background, "builtin:meadow");
    }
    #[test] fn unsupported_metadata_never_offers_direct_launch() { assert!(!supports_world_quick_play(&json!({"minecraftArguments":"--username ${auth_player_name}"}))); }
    #[test] fn direct_world_uses_the_folder_as_one_argument_and_keeps_normal_launch_unchanged() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap(); let i = fixture(&app, "My 世界 with spaces");
        let game = app.store.game(&i.id).unwrap();
        let metadata = json!({"libraries":[],"mainClass":"fixture.Main","arguments":{"jvm":[],"game":["--username","${auth_player_name}",{"rules":[{"action":"allow","features":{"is_quick_play_singleplayer":true}}],"value":["--quickPlaySingleplayer","${quickPlaySingleplayer}"]},{"rules":[{"action":"allow","features":{"is_quick_play_multiplayer":true}}],"value":["--quickPlayMultiplayer","${quickPlayMultiplayer}"]}]}});
        fs::write(game.join("launch.json"), serde_json::to_vec(&metadata).unwrap()).unwrap();
        let client = app.store.root.join("downloads/versions").join(&i.minecraft).join("client.jar"); fs::create_dir_all(client.parent().unwrap()).unwrap(); fs::write(&client, b"fixture").unwrap();
        let account: crate::model::Account = serde_json::from_value(json!({"id":"fixture","username":"Player","expires_at":0,"last_used":0,"minecraft_profile_id":"0123456789abcdef0123456789abcdef"})).unwrap();
        let normal = app.launch_arguments(&i, &account, "fixture", None).unwrap();
        let normal_target = app.launch_arguments_target(&i, &account, "fixture", None, None).unwrap(); assert_eq!(normal, normal_target); assert!(!normal.1.iter().any(|s| s.starts_with("--quickPlay")));
        let (_, args) = app.launch_arguments_target(&i, &account, "fixture", None, Some("My 世界 with spaces")).unwrap(); assert!(args.windows(2).any(|p| p == ["--quickPlaySingleplayer", "My 世界 with spaces"]));
        let (_, server) = app.launch_arguments(&i, &account, "fixture", Some("play.example.com")).unwrap(); assert!(server.windows(2).any(|p| p == ["--quickPlayMultiplayer", "play.example.com"])); assert!(!server.iter().any(|s| s == "--quickPlaySingleplayer"));
        assert!(app.launch_arguments_target(&i, &account, "fixture", Some("play.example.com"), Some("My 世界 with spaces")).is_err());
    }
    #[test] fn mismatched_save_version_requires_minecraft_review() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap(); let mut i = fixture(&app, "World"); i.minecraft = "1.21.2".into(); app.store.put_instance(&i).unwrap();
        let rows = app.desktop_worlds(None).unwrap(); assert_eq!(rows["worlds"][0]["quick_play"], false); assert!(rows["worlds"][0]["warning"].as_str().unwrap().contains("1.21.1")); assert!(app.validate_world_target(&i, "World").is_err());
        let mut unversioned = level("World", 1700000000000); let offset = unversioned.windows(7).position(|s| s == b"Version").unwrap(); unversioned[offset..offset+7].copy_from_slice(b"Unknown");
        fs::write(app.store.game(&i.id).unwrap().join("saves/World/level.dat"), &unversioned).unwrap(); assert!(app.validate_world_target(&i, "World").is_err()); assert_eq!(app.desktop_worlds(None).unwrap()["worlds"][0]["quick_play"], false);
        assert_eq!(fs::read(app.store.game(&i.id).unwrap().join("saves/World/level.dat")).unwrap(), unversioned);
    }
    #[test] fn imported_background_is_a_managed_wide_copy_and_cancel_keeps_the_old_mode() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap();
        let image = root.path().join("original.png"); image::DynamicImage::new_rgb8(300,200).save(&image).unwrap();
        let result = app.home_background_import(&image).unwrap(); let copy = PathBuf::from(result["background_path"].as_str().unwrap());
        assert_ne!(image, copy); assert_eq!(image::image_dimensions(&copy).unwrap(), (1600,900)); assert_eq!(result["preferences"]["home"]["background"], "instance");
        app.home_preferences(&json!({"background":"custom","compact":false,"pinned":[]})).unwrap(); fs::remove_file(&image).unwrap(); drop(app);
        let app = Launcher::new(root.path().join("app")).unwrap(); assert_eq!(app.desktop_snapshot()["background_path"], copy.to_str().unwrap()); assert!(copy.is_file());
        let bad = root.path().join("bad.png"); fs::write(&bad, b"<svg>not a raster image</svg>").unwrap(); assert!(app.home_background_import(&bad).is_err()); assert_eq!(app.desktop_snapshot()["background_path"], copy.to_str().unwrap());
    }
    #[test] fn corrupt_collection_record_is_never_reset_by_a_save() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap();
        let db = rusqlite::Connection::open(app.store.root.join("launcher.sqlite")).unwrap(); db.execute("INSERT INTO settings(id,data) VALUES ('desktop-library','{broken')", []).unwrap();
        assert!(app.desktop_snapshot()["error"].is_string()); assert!(app.home_preferences(&json!({"background":"default","compact":false,"pinned":[]})).is_err());
        let saved: String = db.query_row("SELECT data FROM settings WHERE id='desktop-library'", [], |r| r.get(0)).unwrap(); assert_eq!(saved, "{broken"); assert_eq!(app.store.settings().unwrap().update_channel, "stable");
    }
    #[tokio::test] async fn size_scan_is_cancellable_and_yields_to_game_preparation() {
        let root = tempfile::tempdir().unwrap(); let app = Launcher::new(root.path().join("app")).unwrap(); let i = fixture(&app, "World");
        let scan = app.tasks.begin("desktop_world_sizes", &json!({"id":uuid::Uuid::new_v4().to_string()})).unwrap();
        assert!(app.tasks.list().iter().any(|t| t.id == scan.id && t.cancellable)); app.tasks.cancel(&scan.id).unwrap();
        let copy = app.clone(); let id = i.id.clone();
        let result = crate::tasks::scope(scan, async move { copy.desktop_world_sizes(&[(id, "World".into())]) }).await;
        assert!(result.is_err());
        let _launch = app.tasks.begin("launch", &json!({"id":i.id})).unwrap();
        let measured = app.desktop_world_sizes(&[(i.id.clone(), "World".into())]).unwrap();
        assert!(measured[0]["size"].is_null()); assert!(measured[0]["error"].as_str().unwrap().contains("Minecraft launch"));
    }
}
