use crate::{artwork::skin_head, auth::{auth_client, auth_response}, microsoft_config::MINECRAFT_PROFILE, Launcher};
use anyhow::{ensure, Context, Result};
use base64::{engine::general_purpose::STANDARD, Engine};
use image::{ImageFormat, ImageReader};
use serde_json::{json, Value};
use std::{fs, io::{Cursor, Read}};
use zeroize::Zeroizing;

const MAX_PNG: usize = 64 * 1024;
const DEFAULTS: [&str; 9] = ["Steve", "Alex", "Noor", "Sunny", "Ari", "Zuri", "Makena", "Kai", "Efe"];

fn validate_png(bytes: &[u8]) -> Result<()> {
    ensure!(bytes.len() <= MAX_PNG && image::guess_format(bytes)? == ImageFormat::Png,
        "Choose a Minecraft skin PNG under 64 KB");
    let reader = ImageReader::with_format(Cursor::new(bytes), ImageFormat::Png);
    ensure!(reader.into_dimensions()? == (64, 64), "Choose a 64 × 64 skin PNG");
    image::load_from_memory_with_format(bytes, ImageFormat::Png)?;
    Ok(())
}

impl Launcher {
    pub fn default_skins(&self) -> Result<Vec<Value>> {
        let path = self.store.root.join("downloads/versions");
        if !path.is_dir() { return Ok(Vec::new()); }
        let mut versions: Vec<_> = fs::read_dir(path)?.filter_map(Result::ok).collect();
        versions.sort_by_key(|v| std::cmp::Reverse(v.file_name()));
        for version in versions {
            let Ok(file) = fs::File::open(version.path().join("client.jar")) else { continue };
            let Ok(mut archive) = zip::ZipArchive::new(file) else { continue };
            let mut skins = Vec::new();
            for name in DEFAULTS {
                let slim = name == "Alex";
                let model = if slim { "slim" } else { "wide" };
                let asset = format!("assets/minecraft/textures/entity/player/{model}/{}.png", name.to_lowercase());
                let Ok(entry) = archive.by_name(&asset) else { continue };
                let mut bytes = Vec::new();
                if entry.take((MAX_PNG + 1) as u64).read_to_end(&mut bytes).is_ok() && validate_png(&bytes).is_ok() {
                    skins.push(json!({"name":name,"model":if slim {"slim"}else{"classic"},"png":STANDARD.encode(bytes)}));
                }
            }
            if skins.len() == DEFAULTS.len() { return Ok(skins); }
        }
        Ok(Vec::new())
    }

    pub async fn apply_skin(&self, id: &str, encoded: &str, model: &str) -> Result<()> {
        ensure!(matches!(model, "classic" | "slim"), "Choose Classic or Slim");
        ensure!(encoded.len() <= MAX_PNG.div_ceil(3) * 4, "Skin PNG is too large");
        let bytes = STANDARD.decode(encoded).context("Invalid skin PNG encoding")?;
        validate_png(&bytes)?;
        let head = skin_head(&bytes)?;
        let (account, token) = self.account_token(id).await?;
        let token = Zeroizing::new(token);
        let boundary = uuid::Uuid::new_v4().simple().to_string();
        let mut body = format!("--{boundary}\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n{model}\r\n--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").into_bytes();
        body.extend(bytes);
        body.extend(format!("\r\n--{boundary}--\r\n").bytes());
        let response = auth_client()?.post(format!("{MINECRAFT_PROFILE}/skins"))
            .bearer_auth(token.as_str())
            .header(reqwest::header::CONTENT_TYPE, format!("multipart/form-data; boundary={boundary}"))
            .body(body).send().await.context("Could not reach Minecraft's skin service")?;
        ensure!(response.status().is_success(), "Minecraft rejected the skin change (HTTP {})", response.status().as_u16());
        let profile: Value = auth_response(response).await?;
        ensure!(profile["id"].as_str() == account.minecraft_profile_id.as_deref(), "Minecraft returned an unexpected profile");
        if let Some(mut current) = self.store.accounts()?.into_iter().find(|a| a.id == id && a.minecraft_profile_id == account.minecraft_profile_id) {
            current.avatar = Some(format!("data:image/png;base64,{}", STANDARD.encode(head)));
            self.store.put_account(&current)?;
            self.changed();
        }
        Ok(())
    }
}
