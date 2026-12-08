//! Read-only official downloads and isolated installer verification. Never starts hosting or accepts an EULA.
use anyhow::{Context, Result};
use launcher_core::{loaders, local_host::ServerSettings, model::Loader, server_loaders, Launcher};
use serde_json::json;
#[tokio::main]
async fn main() -> Result<()> {
    let root = std::env::var_os("SPUDZWARE_PROBE_ROOT")
        .context("Set SPUDZWARE_PROBE_ROOT to a new isolated probe directory")?;
    let app = Launcher::new(root.into())?;
    let args: Vec<_> = std::env::args().skip(1).collect();
    let mode = args.first().map(String::as_str).unwrap_or("registry");
    let mc = args.get(1).map(String::as_str).unwrap_or("1.20.1");
    let family: Loader =
        serde_json::from_value(json!(args.get(2).map(String::as_str).unwrap_or("forge")))?;
    let start = std::time::Instant::now();
    let result:Result<serde_json::Value>=async{let version=loaders::choose(&app,mc,&family,args.get(3).map(String::as_str)).await?;let output=match mode{"registry"=>loaders::options(&app,mc).await?,"client"=>{let metadata=app.downloads.json::<serde_json::Value>(app.versions().await?["versions"].as_array().context("Missing versions")?.iter().find(|v|v["id"].as_str()==Some(mc)).and_then(|v|v["url"].as_str()).context("Unknown Minecraft version")?).await?;let profile=loaders::client_profile(&app,mc,&family,version.as_deref().context("Client probe requires a loader")?,&metadata).await?;json!({"main_class":profile["mainClass"],"profile_id":profile["id"],"libraries":profile["libraries"].as_array().map(Vec::len),"minecraft_launch_tested":false})},"server-pack"=>server_pack(&app,mc,&family,version.as_deref()).await?,"server"=>{let prepared=server_loaders::prepare_directory(&app,&ServerSettings{ram_mb:2048,view_distance:12,simulation_distance:10,max_players:20,preferred_local_port:25565,minecraft_version:mc.into(),software:family.key().into(),java_args:String::new()},version.as_deref()).await?;json!({"entry":prepared.install.entry,"java_major":prepared.install.java_major,"verified_files":prepared.install.files.len(),"eula_accepted":false,"server_started":false,"serverpc_contacted":false})},_=>anyhow::bail!("Use registry, client, server, or server-pack")};Ok(json!({"mode":mode,"minecraft":mc,"loader":family,"loader_version":version,"result":output}))}.await;
    match result {
        Ok(mut result) => {
            result["status"] = json!("passed");
            result["duration_seconds"] = json!(start.elapsed().as_secs());
            println!("{}", serde_json::to_string_pretty(&result)?);
            Ok(())
        }
        Err(e) => {
            println!(
                "{}",
                serde_json::to_string_pretty(
                    &json!({"status":"failed","mode":mode,"minecraft":mc,"loader":family,"duration_seconds":start.elapsed().as_secs(),"error":launcher_core::security::redact(&format!("{e:#}"),&[])})
                )?
            );
            Err(anyhow::anyhow!(
                "Official loader probe failed; see its JSON result and isolated installation log"
            ))
        }
    }
}

async fn server_pack(
    app: &Launcher,
    mc: &str,
    family: &Loader,
    version: Option<&str>,
) -> Result<serde_json::Value> {
    use launcher_core::{
        model::Instance,
        pack_workflow::{self, ImportOptions},
    };
    let path = std::path::PathBuf::from(
        std::env::var_os("SPUDZWARE_PROBE_PACK")
            .context("Set SPUDZWARE_PROBE_PACK to the isolated fixture")?,
    );
    let preview = pack_workflow::inspect_pack(&path, true)?.preview;
    let hash = preview.sha256.clone();
    let pack = pack_workflow::stage_pack(
        app,
        &path,
        &ImportOptions {
            minecraft: Some(mc.into()),
            loader: Some(family.clone()),
            loader_version: version.map(str::to_string),
            sha256: Some(hash.clone()),
            confirmed: true,
        },
        true,
    )
    .await?;
    let settings = ServerSettings {
        ram_mb: 2048,
        view_distance: 12,
        simulation_distance: 10,
        max_players: 20,
        preferred_local_port: 25565,
        minecraft_version: mc.into(),
        software: family.key().into(),
        java_args: String::new(),
    };
    let prepared =
        server_loaders::prepare_directory(app, &settings, pack.loader_version.as_deref()).await?;
    server_loaders::copy_prepared(&prepared, &pack.game)?;
    server_loaders::save_selection(&pack.game, &settings, pack.loader_version.clone())?;
    let record = pack_workflow::write_record(&pack)?;
    let instance = Instance {
        id: uuid::Uuid::new_v4().to_string(),
        name: preview.name.clone(),
        minecraft: mc.into(),
        loader: family.clone(),
        loader_version: pack.loader_version.clone(),
        status: "ready".into(),
        java_major: prepared.install.java_major,
        ram_mb: 2048,
        custom_java: None,
        jvm_args: Vec::new(),
        favorite: false,
        vr: false,
        created_at: 1,
        last_played: None,
        playtime_seconds: 0,
        sessions: 0,
        mods: Vec::new(),
        background: None,
    };
    let checks = launcher_core::mods::scan_for(&pack.game, &instance, true)?;
    anyhow::ensure!(
        !checks.iter().any(|c| c.level == "error"),
        "Server pack dependency check failed"
    );
    anyhow::ensure!(
        launcher_core::safe_archive::sha256(&path)? == hash,
        "Original upload changed"
    );
    Ok(
        json!({"entry":prepared.install.entry,"owned_pack_files":record.files,"warnings":preview.warnings,"dependency_checks":checks,"original_upload_preserved":true,"eula_accepted":false,"server_started":false,"serverpc_contacted":false}),
    )
}
