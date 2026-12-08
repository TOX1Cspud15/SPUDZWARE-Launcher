use crate::{
    model::*,
    security::{atomic_write, read_metadata},
    Launcher,
};
use anyhow::{ensure, Result};
use serde_json::{json, Value};

pub const VIVECRAFT_PROJECT: &str = "wGoQDPN5";
impl Launcher {
    pub fn vr_runtime(&self) -> Value {
        let system = sysinfo::System::new_all();
        let steam = system.processes().values().any(|p| {
            p.name()
                .to_string_lossy()
                .to_lowercase()
                .contains("vrserver")
        });
        let meta = system.processes().values().any(|p| {
            p.name()
                .to_string_lossy()
                .to_lowercase()
                .contains("ovrserver")
        });
        json!({"steamvr_running":steam,"meta_runtime_running":meta,"headset":"Not queried","controllers":"Not queried","detail":"Runtime processes can be detected. A connected headset and controller tracking must be verified inside SteamVR."})
    }
    pub async fn vr_options(&self) -> Result<Value> {
        let versions = self
            .provider
            .versions(VIVECRAFT_PROJECT, None, Some("fabric"))
            .await?;
        let mut choices = Vec::new();
        for v in versions.into_iter().filter(|v| v.version_type == "release") {
            for minecraft in &v.game_versions {
                if !choices
                    .iter()
                    .any(|p: &Value| p["minecraft"].as_str() == Some(minecraft))
                {
                    choices.push(json!({"minecraft":minecraft,"version_id":v.id,"name":v.name,"version":v.version_number,"loader":"fabric","published":v.date_published}));
                }
            }
            if choices.len() >= 16 {
                break;
            }
        }
        Ok(json!(choices))
    }
    pub async fn vr_create(
        &self,
        name: &str,
        minecraft: &str,
        version: &str,
        ram: u64,
    ) -> Result<Instance> {
        let v = self.provider.version(version).await?;
        ensure!(
            v.project_id == VIVECRAFT_PROJECT
                && v.game_versions.iter().any(|mc| mc == minecraft)
                && v.loaders.iter().any(|l| l == "fabric"),
            "This Vivecraft release does not support the selected Minecraft version and loader"
        );
        let i = self
            .create_instance_draft(CreateInstance {
                name: name.into(),
                minecraft: minecraft.into(),
                loader: Loader::Fabric,
                loader_version: None,
                ram_mb: ram,
                vr: true,
            })
            .await?;
        crate::security::atomic_write(&self.store.instance_dir(&i.id)?.join("runtime-plan.json"),&serde_json::to_vec_pretty(&json!({"vivecraft":{"id":version,"version":v.version_number}}))?)?;
        self.instance_install(&i.id).await
    }
    pub fn configure_vr(&self, i: &Instance, enabled: bool) -> Result<()> {
        let path = self
            .store
            .game(&i.id)?
            .join("config/vivecraft-client-config.json");
        let mut config: Value = if path.is_file() {
            serde_json::from_slice(&read_metadata(&path)?)?
        } else {
            json!({})
        };
        ensure!(config.is_object(), "Vivecraft configuration is malformed");
        config["vrEnabled"] = json!(enabled.to_string());
        atomic_write(&path, &serde_json::to_vec_pretty(&config)?)?;
        Ok(())
    }
    pub async fn validate_vr(&self, i: &Instance) -> Result<()> {
        ensure!(i.vr, "This instance is not configured for VR");
        let m = i
            .mods
            .iter()
            .find(|m| m.enabled && m.project_id == VIVECRAFT_PROJECT)
            .ok_or_else(|| {
                anyhow::anyhow!(
                    "Vivecraft is missing or disabled. Install a compatible release in Mods."
                )
            })?;
        let v = self.provider.version(&m.version_id).await?;
        ensure!(
            v.compatible(i, "mod"),
            "Installed Vivecraft release is incompatible with this instance"
        );
        ensure!(self.vr_runtime()["steamvr_running"].as_bool()==Some(true),"SteamVR is not running. Open the VR page and start SteamVR, then check that your headset is ready.");
        Ok(())
    }
    pub fn start_steamvr(&self) -> Result<()> {
        open::that("steam://run/250820")?;
        Ok(())
    }
}
