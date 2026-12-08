//! Read-only provider checks and a verified Paper download; never starts Java or accepts EULA.
use anyhow::{ensure, Context, Result};
use launcher_core::{
    local_host::Capabilities, local_server, spudzware_account::ServiceApi, Launcher,
};
use serde_json::{json, Value};
use std::collections::BTreeMap;
#[tokio::main]
async fn main() -> Result<()> {
    let root = std::env::var_os("SPUDZWARE_PROBE_DIR")
        .map(std::path::PathBuf::from)
        .context("Set SPUDZWARE_PROBE_DIR to an isolated test directory")?;
    let app = Launcher::new(root)?;
    let versions = local_server::paper_versions(&app).await?;
    let builds: Vec<Value> = app
        .downloads
        .json("https://fill.papermc.io/v3/projects/paper/versions/1.21.8/builds")
        .await?;
    let build = builds
        .iter()
        .filter(|b| b["channel"] == "STABLE")
        .max_by_key(|b| b["id"].as_u64().unwrap_or(0))
        .context("No stable Paper build was published")?;
    let artifact = &build["downloads"]["server:default"];
    let url = artifact["url"].as_str().context("Paper URL missing")?;
    let hash = artifact["checksums"]["sha256"]
        .as_str()
        .context("Paper SHA-256 missing")?;
    let file = app
        .downloads
        .fetch(
            url,
            &BTreeMap::from([("sha256".into(), hash.into())]),
            "Paper verification only",
        )
        .await?;
    let jar = zip::ZipArchive::new(std::fs::File::open(&file)?)?;
    ensure!(!jar.is_empty(), "Paper artifact is empty");
    let service = ServiceApi::new()?;
    let capabilities = service
        .public::<Capabilities>("/api/launcher/local-host/capabilities")
        .await?
        .context("Capabilities missing")?;
    capabilities.validate()?;
    println!(
        "{}",
        serde_json::to_string_pretty(
            &json!({"status":"passed","checks":[{"check":"Official Paper versions and stable-build metadata through the Rust bounded downloader","status":"passed","versions":versions},{"check":"Actual Paper artifact SHA-256 and JAR validation through Rust download/cache path","status":"passed","minecraftVersion":"1.21.8","build":build["id"],"sha256":hash,"bytes":std::fs::metadata(&file)?.len(),"jarEntries":jar.len()},{"check":"Live capabilities response through the Rust service client and typed validation","status":"passed","capabilities":capabilities}],"eulaAccepted":false,"javaStarted":false,"productionAuthenticationAndPlayerRoutingTested":false})
        )?
    );
    Ok(())
}
