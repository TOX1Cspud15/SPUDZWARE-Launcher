use anyhow::{Context, Result};
use launcher_core::{Launcher, Request};
use serde_json::json;
#[tokio::main]
async fn main() -> Result<()> {
    let default = directories::ProjectDirs::from("net", "spudzware", "launcher")
        .context("Application data directory is unavailable")?;
    let root = std::env::var_os("SPUDZWARE_DATA_DIR")
        .map(std::path::PathBuf::from)
        .unwrap_or_else(|| default.data_local_dir().into());
    let app = Launcher::new(root)?;
    let args: Vec<_> = std::env::args().skip(1).collect();
    let request = match args.first().map(String::as_str) {
        Some("inspect") | None => Request {
            action: "bootstrap".into(),
            payload: json!({}),
        },
        Some("versions") => Request {
            action: "versions".into(),
            payload: json!({}),
        },
        Some("search") => Request {
            action: "search".into(),
            payload: json!({"query":args.get(1).map(String::as_str).unwrap_or(""),"kind":"mod"}),
        },
        Some("request") => serde_json::from_str(args.get(1).context("Supply a JSON request")?)?,
        _ => anyhow::bail!("Use inspect, versions, search QUERY, or request JSON"),
    };
    let result = app.dispatch(request).await?;
    println!("{}", serde_json::to_string_pretty(&result)?);
    Ok(())
}
