//! Owns Paper installation and shell-free Java processes independently of React navigation.
use crate::{
    diagnostics::MutexExt,
    java,
    local_host::{LocalHost, PaperInstall, ServerSettings},
    security::*,
    tasks, Launcher,
};
use anyhow::{ensure, Context, Result};
use serde_json::{json, Value};
use std::{
    collections::BTreeMap,
    fs,
    path::{Path, PathBuf},
    process::Stdio,
    sync::Arc,
    time::Duration,
};
use tokio::{
    io::{AsyncBufReadExt, AsyncWriteExt, BufReader},
    sync::{mpsc, oneshot},
};
#[derive(serde::Serialize, serde::Deserialize)]
struct ProcessIdentity {
    pid: u32,
    started_at: u64,
    jar: PathBuf,
    executable: PathBuf,
    port: u16,
}
fn process_marker(root: &Path, id: &str) -> Result<PathBuf> {
    safe_join(
        &crate::local_host::server_directory(root, id)?,
        "spudzware-process.json",
    )
}
fn process_system(pid: u32) -> sysinfo::System {
    let mut system = sysinfo::System::new();
    system.refresh_processes_specifics(
        sysinfo::ProcessesToUpdate::Some(&[sysinfo::Pid::from_u32(pid)]),
        true,
        sysinfo::ProcessRefreshKind::nothing()
            .with_memory()
            .with_cmd(sysinfo::UpdateKind::Always)
            .with_exe(sysinfo::UpdateKind::Always),
    );
    system
}
fn identity_matches(process: &sysinfo::Process, identity: &ProcessIdentity) -> bool {
    identity.started_at > 0
        && process.start_time() == identity.started_at
        && process.cmd().iter().any(|arg| {
            PathBuf::from(
                arg.to_string_lossy()
                    .strip_prefix('@')
                    .unwrap_or(&arg.to_string_lossy()),
            ) == identity.jar
        })
        && matches!((process.exe().and_then(|p| p.canonicalize().ok()),identity.executable.canonicalize().ok()),(Some(actual),Some(expected)) if actual==expected)
}
pub fn recover_process(host: &LocalHost, id: &str) -> Result<()> {
    if host.processes.recover().contains_key(id) {
        return Ok(());
    }
    let path = process_marker(&host.root, id)?;
    if !path.is_file() {
        return Ok(());
    }
    let identity: ProcessIdentity = serde_json::from_slice(&read_metadata(&path)?)?;
    let directory = crate::local_host::server_directory(&host.root, id)?;
    crate::server_loaders::approved_entry(&directory, &identity.jar)?;
    let jar = identity.jar.clone();
    ensure!(
        identity.jar == jar && identity.pid > 0 && identity.port >= 1024,
        "Local server process identity is invalid"
    );
    let system = std::panic::catch_unwind(|| process_system(identity.pid))
        .map_err(|_| anyhow::anyhow!("Server process inspection failed"))?;
    if let Some(process) = system.process(sysinfo::Pid::from_u32(identity.pid)) {
        if identity_matches(process, &identity) {
            host.change(id,|s|{
                s.server_status="orphaned".into();s.telemetry.server_running=true;s.telemetry.local_port=Some(identity.port);
                s.telemetry.ram_used_mb=Some(process.memory()/1024/1024);
                s.message=Some(format!("A server process from the interrupted launcher session is still running (PID {}). Its old console cannot be recovered. Stop it before restarting this world.",identity.pid));
            });
            return Ok(());
        }
        // A reused PID must never be targeted. Preserve a damaged/uncertain record for review.
        if process.start_time() == identity.started_at || identity.started_at == 0 {
            host.change(id,|s|{s.server_status="needs recovery".into();s.message=Some("The previous server process could not be safely identified. Review its logs and close it in Task Manager before restarting.".into());});
            return Ok(());
        }
    }
    fs::remove_file(path)?;
    host.change(id, |s| {
        s.server_status = "offline".into();
        s.telemetry.server_running = false;
        s.telemetry.local_port = None;
        s.telemetry.ram_used_mb = None;
        s.message = None;
    });
    Ok(())
}
pub fn force_stop_recovered(host: &LocalHost, id: &str) -> Result<()> {
    let path = process_marker(&host.root, id)?;
    let identity: ProcessIdentity = serde_json::from_slice(&read_metadata(&path)?)?;
    let directory = crate::local_host::server_directory(&host.root, id)?;
    crate::server_loaders::approved_entry(&directory, &identity.jar)?;
    let jar = identity.jar.clone();
    ensure!(identity.jar == jar, "Invalid recovered server process");
    let system = process_system(identity.pid);
    let process = system
        .process(sysinfo::Pid::from_u32(identity.pid))
        .context("The previous server process is no longer running")?;
    ensure!(
        identity_matches(process, &identity),
        "The process identity changed. No process was terminated."
    );
    ensure!(
        process.kill(),
        "The operating system could not stop this identified server process"
    );
    Ok(())
}

#[derive(Clone)]
pub struct ProcessHandle {
    pub pid: u32,
    pub port: u16,
    control: mpsc::Sender<oneshot::Sender<Result<()>>>,
}
pub fn accept_eula(root: &Path, id: &str) -> Result<()> {
    let directory = crate::local_host::server_directory(root, id)?;
    atomic_write(
        &safe_join(&directory, "eula.txt")?,
        b"# Accepted explicitly in SPUDZWARE Launcher\neula=true\n",
    )
}
pub fn write_properties(root: &Path, id: &str, settings: &ServerSettings, port: u16) -> Result<()> {
    settings.validate()?;
    ensure!(port >= 1024, "Invalid local server port");
    let directory = crate::local_host::server_directory(root, id)?;
    let path = safe_join(&directory, "server.properties")?;
    let mut properties = BTreeMap::new();
    if path.is_file() {
        let text = String::from_utf8(read_metadata(&path)?)?;
        for line in text
            .lines()
            .filter(|s| !s.trim_start().starts_with(['#', '!']))
        {
            if let Some((key @ ("white-list" | "enforce-whitelist"), value)) = access_property(line) {
                properties.insert(key.to_string(), value.to_string());
                continue;
            }
            if let Some((key, value)) = line.split_once('=') {
                if !key.trim().is_empty() {
                    properties.insert(key.trim().to_string(), value.to_string());
                }
            }
        }
    }
    // New servers are open to authenticated Minecraft players unless the owner
    // explicitly enabled a whitelist. Preserve imported/existing access choices.
    properties.entry("white-list".into()).or_insert_with(|| "false".into());
    properties.entry("enforce-whitelist".into()).or_insert_with(|| "false".into());
    for (key, value) in [
        ("server-ip", "127.0.0.1".into()),
        ("server-port", port.to_string()),
        ("online-mode", "true".into()),
        ("enable-rcon", "false".into()),
        ("enable-query", "false".into()),
        ("view-distance", settings.view_distance.to_string()),
        (
            "simulation-distance",
            settings.simulation_distance.to_string(),
        ),
        ("max-players", settings.max_players.to_string()),
    ] {
        properties.insert(key.into(), value);
    }
    let text = properties
        .into_iter()
        .map(|(key, value)| format!("{key}={value}\n"))
        .collect::<String>();
    atomic_write(&path, text.as_bytes())?;
    for folder in ["plugins", "mods", "world", "logs", "backups"] {
        fs::create_dir_all(safe_join(&directory, folder)?)?;
    }
    Ok(())
}
fn access_property(line: &str) -> Option<(&str, &str)> {
    let line = line.trim_start();
    if line.starts_with(['#', '!']) { return None; }
    let separator = line.find(|c: char| c == '=' || c == ':' || c.is_ascii_whitespace())?;
    Some((&line[..separator], line[separator..].trim_start_matches(|c: char| c == '=' || c == ':' || c.is_ascii_whitespace()).trim_end()))
}

pub fn whitelist_enabled(root: &Path, id: &str) -> Result<bool> {
    let path = safe_join(&crate::local_host::server_directory(root, id)?, "server.properties")?;
    if !path.is_file() { return Ok(false); }
    let text = String::from_utf8(read_metadata(&path)?)?;
    Ok(text.lines().filter_map(access_property).filter(|(key, _)| *key == "white-list")
        .last().map(|(_, value)| value.eq_ignore_ascii_case("true")).unwrap_or(false))
}

/// Caller must hold the server gate and prove its Minecraft process is stopped.
pub fn set_whitelist(root: &Path, id: &str, enabled: bool) -> Result<()> {
    let path = safe_join(&crate::local_host::server_directory(root, id)?, "server.properties")?;
    let original = if path.is_file() { String::from_utf8(read_metadata(&path)?)? } else { String::new() };
    let newline = if original.contains("\r\n") { "\r\n" } else { "\n" };
    let mut updated = String::new();
    for line in original.split_inclusive('\n') {
        if !matches!(access_property(line), Some(("white-list" | "enforce-whitelist", _))) {
            updated.push_str(line);
        }
    }
    if !updated.is_empty() && !updated.ends_with('\n') { updated.push_str(newline); }
    updated.push_str(&format!("white-list={enabled}{newline}enforce-whitelist={enabled}{newline}"));
    atomic_write(&path, updated.as_bytes())
}

pub fn choose_port(preferred: u16) -> Result<u16> {
    use std::net::{Ipv4Addr, TcpListener};
    ensure!(preferred >= 1024, "Invalid preferred local port");
    let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, preferred))
        .or_else(|_| TcpListener::bind((Ipv4Addr::LOCALHOST, 0)))
        .context("No loopback port is available for this Minecraft server")?;
    Ok(listener.local_addr()?.port())
}
pub async fn paper_versions(app: &Launcher) -> Result<Value> {
    let response: Value = app
        .downloads
        .json("https://fill.papermc.io/v3/projects/paper")
        .await?;
    let mut versions = Vec::new();
    for list in response["versions"]
        .as_object()
        .context("PaperMC returned an invalid version list")?
        .values()
    {
        for version in list.as_array().context("Invalid PaperMC versions")? {
            let value = version.as_str().context("Invalid PaperMC version")?;
            ensure!(
                value.len() <= 40
                    && value
                        .bytes()
                        .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'-' || b == b'_'),
                "Invalid PaperMC version"
            );
            versions.push(value.to_owned());
        }
    }
    ensure!(versions.len() <= 2000, "PaperMC returned too many versions");
    versions.sort_by(|a, b| {
        let number = |s: &str| {
            s.split('.')
                .map(|p| p.parse::<u32>().unwrap_or(0))
                .collect::<Vec<_>>()
        };
        number(b).cmp(&number(a))
    });
    versions.dedup();
    Ok(json!(versions))
}
/// Paper's documented Java recommendations can exceed vanilla's requirement.
pub fn paper_java_major(version: &str, vanilla: u32) -> Result<u32> {
    let parts: Vec<u32> = version
        .split('.')
        .map(|p| p.parse())
        .collect::<std::result::Result<_, _>>()
        .context("Paper requires a stable numeric Minecraft release")?;
    let first = *parts.first().context("Missing Paper version")?;
    let minor = *parts.get(1).unwrap_or(&0);
    let patch = *parts.get(2).unwrap_or(&0);
    let recommended = if first >= 26 {
        25
    } else if first == 1 {
        if minor >= 20 {
            21
        } else if minor >= 17 {
            17
        } else if minor == 16 && patch >= 5 {
            16
        } else if minor >= 12 {
            11
        } else {
            8
        }
    } else {
        anyhow::bail!("Unsupported Paper Minecraft version");
    };
    let major = vanilla.max(recommended);
    ensure!((8..=40).contains(&major), "Unsupported server Java version");
    Ok(major)
}
async fn prepare(
    app: &Arc<Launcher>,
    id: &str,
    settings: &ServerSettings,
) -> Result<(PathBuf, java::JavaRuntime)> {
    settings.supported()?;
    if settings.software != "paper" {
        return crate::server_loaders::prepare(app, id, settings).await;
    }
    tasks::stage("Resolving the official Paper release")?;
    let version = if settings.minecraft_version == "latest" {
        paper_versions(app)
            .await?
            .as_array()
            .and_then(|a| a.first())
            .and_then(Value::as_str)
            .context("PaperMC did not return a Minecraft version")?
            .to_string()
    } else {
        settings.minecraft_version.clone()
    };
    let directory = crate::local_host::server_directory(&app.store.root, id)?;
    let jar = safe_join(&directory, "paper.jar")?;
    let installed = app.local_host.installed(id)?;
    let metadata = app.metadata(&version).await?;
    let vanilla = u32::try_from(
        metadata["javaVersion"]["majorVersion"]
            .as_u64()
            .context("Minecraft metadata did not declare a Java requirement")?,
    )
    .context("Invalid Minecraft Java requirement")?;
    let major = paper_java_major(&version, vanilla)?;
    ensure!((8..=40).contains(&major), "Unsupported server Java version");
    tasks::stage("Checking Java for this Paper server")?;
    let cached = app.cached_java();
    let existing = cached.into_iter().find(|runtime| runtime.major == major);
    let runtime = if let Some(runtime) = existing {
        tasks::blocking(move || java::inspect(Path::new(&runtime.path), runtime.managed)).await??
    } else {
        app.install_java(major).await?
    };
    tasks::allow_cancel()?;
    if let Some(ref installed) = installed {
        if installed.minecraft_version == version && installed.java_major == major && jar.is_file()
        {
            let path = jar.clone();
            let hashes = BTreeMap::from([("sha256".into(), installed.sha256.clone())]);
            if tasks::blocking(move || verify(&path, &hashes))
                .await?
                .is_ok()
            {
                return Ok((jar, runtime));
            }
        }
    }
    tasks::stage("Finding a stable, checksum-published Paper build")?;
    let builds: Value = app
        .downloads
        .json(&format!(
            "https://fill.papermc.io/v3/projects/paper/versions/{version}/builds"
        ))
        .await?;
    let build=builds.as_array().context("PaperMC returned invalid builds")?.iter()
        .filter(|b|b["channel"].as_str()==Some("STABLE")||b["channel"].as_str()==Some("RECOMMENDED"))
        .max_by_key(|b|b["id"].as_u64().unwrap_or(0))
        .context("There is no stable Paper build for this Minecraft version. Choose a version with a stable release.")?;
    let download = &build["downloads"]["server:default"];
    let url = download["url"]
        .as_str()
        .context("Paper download URL is missing")?;
    let parsed = allowed_url(url)?;
    ensure!(
        parsed.host_str() == Some("fill-data.papermc.io")
            || parsed.host_str() == Some("fill.papermc.io"),
        "PaperMC returned an untrusted download host"
    );
    let hash = download["checksums"]["sha256"]
        .as_str()
        .context("PaperMC did not publish a SHA-256 checksum")?;
    ensure!(
        hash.len() == 64 && hash.bytes().all(|b| b.is_ascii_hexdigit()),
        "PaperMC checksum is invalid"
    );
    let build_id = build["id"]
        .as_u64()
        .context("PaperMC build ID is missing")?;
    let file = app
        .downloads
        .fetch(
            url,
            &BTreeMap::from([("sha256".into(), hash.into())]),
            &format!("Paper {version} build {build_id}"),
        )
        .await?;
    tasks::stage("Validating the Paper server archive")?;
    let check = file.clone();
    tasks::blocking(move || -> Result<()> {
        let archive = zip::ZipArchive::new(fs::File::open(check)?)?;
        ensure!(!archive.is_empty(), "PaperMC server JAR is empty");
        Ok(())
    })
    .await??;
    tasks::check()?;
    fs::create_dir_all(&directory)?;
    app.downloads
        .to(
            url,
            &BTreeMap::from([("sha256".into(), hash.into())]),
            &jar,
            &format!("Paper {version}"),
        )
        .await?;
    app.local_host.persist(
        id,
        Some(PaperInstall {
            minecraft_version: version,
            build: build_id,
            sha256: hash.into(),
            java_major: major,
        }),
        false,
    )?;
    Ok((jar, runtime))
}
pub async fn start(app: Arc<Launcher>, id: &str) -> Result<()> {
    let host = app.local_host.clone();
    let _guard = host.gate(id).await;
    recover_process(&host, id)?;
    ensure!(
        !process_marker(&host.root, id)?.exists(),
        "The previous server process must stop before this world can restart"
    );
    ensure!(
        !host.processes.recover().contains_key(id),
        "This server is already running"
    );
    let state = host.state(id)?;
    state.server.settings.supported()?;
    ensure!(
        state.eula_accepted,
        "Accept the Minecraft EULA before starting this server"
    );
    let admission = host.admission.lock().await;
    let reserved = host
        .states
        .recover()
        .values()
        .filter(|s| s.telemetry.server_running)
        .map(|s| s.telemetry.ram_limit_mb)
        .sum::<u64>()
        + host.reservations.recover().values().sum::<u64>();
    let physical = app
        .runtime_cache
        .recover()
        .as_ref()
        .and_then(|v| v["system"]["ram_mb"].as_u64())
        .unwrap_or(0);
    let warning = crate::local_host::ram_safety(state.server.settings.ram_mb, physical, reserved)?;
    host.reservations
        .recover()
        .insert(id.into(), state.server.settings.ram_mb);
    struct Reservation(Arc<LocalHost>, String);
    impl Drop for Reservation {
        fn drop(&mut self) {
            self.0.reservations.recover().remove(&self.1);
            // Aborting preparation drops the future before its error branch
            // runs. Release the loading state as well as its RAM reservation,
            // while leaving a successfully handed-off Java process alone.
            if !self.0.processes.recover().contains_key(&self.1) {
                self.0.change(&self.1, |state| {
                    if matches!(state.server_status.as_str(), "installing" | "starting") {
                        state.server_status = "error".into();
                        state.message = Some(
                            "Server preparation was interrupted. Start again to reuse verified files."
                                .into(),
                        );
                    }
                });
            }
        }
    }
    let _reservation = Reservation(host.clone(), id.into());
    drop(admission);
    let ram = state.server.settings.ram_mb;
    // Only the isolated unit-test build can supply a synthetic memory probe.
    // Shipping builds always use the real system reading below.
    #[cfg(test)]
    let fixture_available_ram = app.runtime_cache.recover().as_ref()
        .and_then(|v| v["system"]["__test_available_ram_mb"].as_u64());
    tasks::blocking(move||->Result<()>{
        let system=sysinfo::System::new_all();let available=system.available_memory()/1024/1024;
        #[cfg(test)]
        let available = fixture_available_ram.unwrap_or(available);
        crate::local_host::available_ram_safety(ram,available)?;
        Ok(())
    }).await??;
    host.change(id, |s| {
        s.server_status = "installing".into();
        s.message = warning;
    });
    let result = async {
        let (jar, runtime) = prepare(&app, id, &state.server.settings).await?;
        let port = choose_port(state.server.settings.preferred_local_port)?;
        write_properties(&host.root, id, &state.server.settings, port)?;
        tasks::commit("Starting Paper on the local loopback interface")?;
        spawn_java(
            host.clone(),
            id.to_owned(),
            &runtime.path,
            &jar,
            &state.server.settings,
            port,
        )
        .await
    }
    .await;
    if let Err(e) = &result {
        host.change(id, |s| {
            s.server_status = "error".into();
            s.message = Some(redact(&format!("{e:#}"), &[]));
        });
    }
    result
}
async fn spawn_java(
    host: Arc<LocalHost>,
    id: String,
    executable: &str,
    jar: &Path,
    settings: &ServerSettings,
    port: u16,
) -> Result<()> {
    let directory = crate::local_host::server_directory(&host.root, &id)?;
    let mut command = tokio::process::Command::new(executable);
    crate::server_loaders::approved_entry(&directory, jar)?;
    command.args(settings.java_memory_args());
    if jar.file_name().and_then(|s| s.to_str()) == Some("spudzware-server-args.txt") {
        command.arg(format!("@{}", jar.display()));
    } else {
        command.arg("-jar").arg(jar);
    }
    command
        .arg("nogui")
        .current_dir(&directory)
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .kill_on_drop(true);
    #[cfg(windows)]
    command.creation_flags(0x08000000);
    let mut child = command
        .spawn()
        .context("Java could not start this Minecraft server")?;
    let pid = child.id().context("Server process ID is unavailable")?;
    let system = process_system(pid);
    let started_at = system
        .process(sysinfo::Pid::from_u32(pid))
        .map(|p| p.start_time())
        .unwrap_or(0);
    atomic_write(
        &process_marker(&host.root, &id)?,
        &serde_json::to_vec(&ProcessIdentity {
            pid,
            started_at,
            jar: jar.to_path_buf(),
            executable: PathBuf::from(executable),
            port,
        })?,
    )?;
    let mut input = child
        .stdin
        .take()
        .context("Server console input is unavailable")?;
    let (send, mut receive) = mpsc::channel::<oneshot::Sender<Result<()>>>(4);
    let log_lock = Arc::new(tokio::sync::Mutex::new(()));
    let mut readers = Vec::new();
    if let Some(pipe) = child.stdout.take() {
        readers.push(capture(host.clone(), id.clone(), pipe, log_lock.clone()));
    }
    if let Some(pipe) = child.stderr.take() {
        readers.push(capture(host.clone(), id.clone(), pipe, log_lock));
    }
    host.processes.recover().insert(
        id.clone(),
        ProcessHandle {
            pid,
            port,
            control: send,
        },
    );
    host.change(&id, |s| {
        s.server_status = "starting".into();
        s.restart_required = false;
        s.message = Some("Preparing the Minecraft server and its world.".into());
        s.telemetry.local_port = Some(port);
        s.telemetry.ram_limit_mb = settings.ram_mb;
        s.telemetry.server_running = true;
        s.telemetry.players = None;
        s.telemetry.ram_used_mb = None;
    });
    tokio::spawn(async move {
        let mut poll = tokio::time::interval(Duration::from_secs(15));
        poll.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
        let startup_deadline = tokio::time::Instant::now() + Duration::from_secs(180);
        let mut stopped = false;
        let outcome = loop {
            tokio::select! {
                status=child.wait()=>break status,
                request=receive.recv()=>{
                    if let Some(reply)=request {
                        stopped=true;host.change(&id,|s|{s.server_status="stopping".into();s.message=Some("Saving the world and stopping Paper.".into());});
                        let write=tokio::time::timeout(Duration::from_secs(5),input.write_all(b"save-all flush\nstop\n")).await;
                        let status=match tokio::time::timeout(Duration::from_secs(30),child.wait()).await {
                            Ok(status)=>status,
                            Err(_)=>{host.diagnostics.error("local-server-stop","Paper exceeded the graceful shutdown deadline; forcing this owned child process to stop.");let _=child.start_kill();child.wait().await}
                        };
                        let result=if status.as_ref().map(|s|s.success()).unwrap_or(false)&&matches!(write,Ok(Ok(()))){Ok(())}
                            else{Err(anyhow::anyhow!("Paper was stopped, but did not confirm a clean shutdown. Inspect its logs before restarting."))};
                        let _=reply.send(result);break status;
                    }
                },
                _=poll.tick()=>{
                    if host.state(&id).map(|s|s.server_status=="online").unwrap_or(false){
                        let _=tokio::time::timeout(Duration::from_secs(2),input.write_all(b"list\n")).await;
                    }else if tokio::time::Instant::now()>startup_deadline {
                        host.diagnostics.error("local-server-start","Paper did not become ready within three minutes. Stopping the owned process.");
                        let _=tokio::time::timeout(Duration::from_secs(2),input.write_all(b"stop\n")).await;
                        let _=child.start_kill();break child.wait().await;
                    }
                    if let Ok(memory)=tasks::blocking(move||{
                        let system=process_system(pid);system.process(sysinfo::Pid::from_u32(pid)).map(|p|p.memory()/1024/1024)
                    }).await {host.change(&id,|s|s.telemetry.ram_used_mb=memory);}
                }
            }
        };
        for mut reader in readers {
            if tokio::time::timeout(Duration::from_secs(2), &mut reader)
                .await
                .is_err()
            {
                reader.abort();
                host.diagnostics.error(
                    "local-server-console",
                    "A console reader exceeded the drain deadline",
                );
            }
        }
        host.processes.recover().remove(&id);
        if let Ok(path) = process_marker(&host.root, &id) {
            if let Err(e) = fs::remove_file(path) {
                host.diagnostics
                    .error("local-server-process-tracking", &e.to_string());
            }
        }
        host.change(&id, |s| {
            s.server_status =
                if stopped || outcome.as_ref().map(|s| s.success()).unwrap_or(false) {
                    "offline"
                } else {
                    "error"
                }
                .into();
            s.telemetry.server_running = false;
            s.telemetry.ram_used_mb = None;
            s.telemetry.players = None;
            s.telemetry.local_port = None;
            s.message = Some(
                if stopped {
                    "Server stopped."
                } else {
                    "Paper exited. Inspect its logs before restarting."
                }
                .into(),
            );
        });
        // ServerPC's disconnect handler supplies the offline room.
        if !stopped {
            host.disconnect_agent(&id);
        }
    });
    Ok(())
}
fn capture<R: tokio::io::AsyncRead + Unpin + Send + 'static>(
    host: Arc<LocalHost>,
    id: String,
    pipe: R,
    log_lock: Arc<tokio::sync::Mutex<()>>,
) -> tokio::task::JoinHandle<()> {
    tokio::spawn(async move {
        let result = async {
            let path = safe_join(
                &crate::local_host::server_directory(&host.root, &id)?,
                "logs/spudzware-console.log",
            )?;
            let mut reader = BufReader::new(pipe);
            let mut line = Vec::new();
            loop {
                let bytes = reader.fill_buf().await?;
                if bytes.is_empty() {
                    break;
                }
                let count = bytes
                    .iter()
                    .position(|b| *b == b'\n')
                    .map(|p| p + 1)
                    .unwrap_or(bytes.len())
                    .min(65536usize.saturating_sub(line.len()));
                line.extend_from_slice(&bytes[..count]);
                reader.consume(count);
                if line.last() == Some(&b'\n') || line.len() >= 65536 {
                    let text = redact(&String::from_utf8_lossy(&line), &[]);
                    line.clear();
                    let _lock = log_lock.lock().await;
                    if tokio::fs::metadata(&path)
                        .await
                        .map(|m| m.len() > 2 * 1024 * 1024)
                        .unwrap_or(false)
                    {
                        let backup = path.with_extension("log.1");
                        let _ = tokio::fs::remove_file(&backup).await;
                        tokio::fs::rename(&path, backup).await?;
                    }
                    let mut file = tokio::fs::OpenOptions::new()
                        .append(true)
                        .create(true)
                        .open(&path)
                        .await?;
                    file.write_all(text.as_bytes()).await?;
                    if text.contains("Done (") && text.contains("For help") {
                        host.change(&id, |s| {
                            if s.server_status == "starting" {
                                s.server_status = "online".into();
                                s.message = None;
                            }
                        });
                    }
                    static PLAYER_PATTERN: std::sync::OnceLock<Option<regex::Regex>> =
                        std::sync::OnceLock::new();
                    let regex = PLAYER_PATTERN.get_or_init(|| {
                        regex::Regex::new(r"There are (\d+) of a max of (\d+) players online").ok()
                    });
                    if let Some(count) = regex
                        .as_ref()
                        .and_then(|r| r.captures(&text))
                        .and_then(|c| c[1].parse::<u32>().ok())
                    {
                        host.change(&id, |s| s.telemetry.players = Some(count));
                    }
                }
            }
            Ok::<_, anyhow::Error>(())
        }
        .await;
        if let Err(e) = result {
            host.diagnostics
                .error("local-server-console", &format!("{e:#}"));
        }
    })
}
pub async fn stop(host: &Arc<LocalHost>, id: &str) -> Result<()> {
    crate::local_host::server_directory(&host.root, id)?;
    let _guard = host.gate(id).await;
    let handle = host.processes.recover().get(id).cloned();
    if handle.is_none() {
        recover_process(host, id)?;
        ensure!(!process_marker(&host.root,id)?.exists(),"The previous session's server has no recoverable console. Use the explicit recovered-process stop control or Task Manager.");
    }
    if let Some(handle) = handle {
        let (send, receive) = oneshot::channel();
        tokio::time::timeout(Duration::from_secs(5), handle.control.send(send))
            .await
            .context("Server shutdown request timed out")?
            .context("Server process is no longer running")?;
        tokio::time::timeout(Duration::from_secs(40), receive)
            .await
            .context("Server shutdown timed out. The launcher remains open to protect your world.")?
            .context("Server shutdown response was interrupted")??;
        // The watcher removes the handle immediately after draining its bounded logs.
        for _ in 0..40 {
            if !host.processes.recover().contains_key(id) {
                return Ok(());
            }
            tokio::time::sleep(Duration::from_millis(100)).await;
        }
        ensure!(
            !host.processes.recover().contains_key(id),
            "Server shutdown is still finishing"
        );
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[tokio::test]
    async fn regression_aborted_preparation_releases_capacity_and_allows_a_retry() {
        use tokio::io::AsyncReadExt;
        let root = tempfile::tempdir().unwrap();
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let proxy = format!("http://{}", listener.local_addr().unwrap());
        let mut app = Launcher::new(root.path().into()).unwrap();
        {
            let core = Arc::get_mut(&mut app).unwrap();
            *core.runtime_cache.recover() = Some(json!({"system":{"ram_mb":4096,"__test_available_ram_mb":4096}}));
            let mut downloads =
                crate::download::Downloads::new(root.path().join("cache"), 1, core.events.clone())
                    .unwrap();
            // Hold the first HTTPS CONNECT without replying. Production origin
            // validation and TLS verification remain in effect; no public call
            // or Paper/Java download can complete in this isolated fixture.
            downloads.client = reqwest::Client::builder()
                .proxy(reqwest::Proxy::all(proxy).unwrap())
                .timeout(Duration::from_secs(20))
                .build()
                .unwrap();
            core.downloads = Arc::new(downloads);
        }
        let id = uuid::Uuid::new_v4().to_string();
        let record = serde_json::from_value(json!({
            "id":id,"name":"Cancellation fixture","subdomain":"cancel-fixture",
            "hostname":"cancel-fixture.spudzware.net","status":"offline",
            "settings":{"ramMb":512,"viewDistance":8,"simulationDistance":8,
                "maxPlayers":20,"preferredLocalPort":25565,"minecraftVersion":"1.21.8",
                "software":"paper","javaArgs":""}
        }))
        .unwrap();
        app.local_host
            .apply_record(record, "fixture-account")
            .await
            .unwrap();
        accept_eula(root.path(), &id).unwrap();
        app.local_host
            .change(&id, |state| state.eula_accepted = true);
        for _ in 0..2 {
            let task = app
                .tasks
                .begin("local_host_start", &json!({"id":id}))
                .unwrap();
            let owned = app.clone();
            let server_id = id.clone();
            let mut running = tokio::spawn(async move {
                let _operation = owned.operation_guard().await;
                let _completion = tasks::CompletionGuard::new(task.clone());
                tasks::scope(task, start(owned.clone(), &server_id)).await
            });
            let (mut connection, _) = tokio::select! {
                result = &mut running => panic!("Preparation ended before the isolated download: {result:?}"),
                accepted = tokio::time::timeout(Duration::from_secs(5), listener.accept()) =>
                    accepted.expect("Isolated proxy connection did not arrive").unwrap(),
            };
            let mut request = [0u8; 2048];
            let bytes = tokio::time::timeout(Duration::from_secs(2), connection.read(&mut request))
                .await
                .unwrap()
                .unwrap();
            assert!(std::str::from_utf8(&request[..bytes])
                .unwrap()
                .starts_with("CONNECT "));
            assert_eq!(
                app.local_host.state(&id).unwrap().server_status,
                "installing"
            );
            assert_eq!(app.local_host.reservations.recover().get(&id), Some(&512));
            running.abort();
            assert!(running.await.unwrap_err().is_cancelled());
            assert!(app.local_host.reservations.recover().is_empty());
            assert!(!app.local_host.processes.recover().contains_key(&id));
            assert!(!app.tasks.busy());
            assert_eq!(
                app.local_host.state(&id).unwrap().server_status,
                "error",
                "Aborted preparation must not leave the server stuck on Installing"
            );
            assert!(app
                .local_host
                .state(&id)
                .unwrap()
                .message
                .unwrap()
                .contains("interrupted"));
            let maintenance = tokio::time::timeout(Duration::from_secs(1), app.maintenance_guard())
                .await
                .unwrap();
            drop(maintenance);
            drop(connection);
        }
        assert!(!root
            .path()
            .join("local-servers")
            .join(&id)
            .join("paper.jar")
            .exists());
        assert!(!process_marker(root.path(), &id).unwrap().exists());
    }
    #[test]
    fn paper_uses_its_documented_java_requirement_and_vanilla_minimum() {
        for (version, vanilla, expected) in [
            ("1.8.8", 8, 8),
            ("1.12.2", 8, 11),
            ("1.16.5", 8, 16),
            ("1.17.1", 16, 17),
            ("1.21.8", 21, 21),
            ("26.1", 25, 25),
            ("26.3", 30, 30),
        ] {
            assert_eq!(paper_java_major(version, vanilla).unwrap(), expected);
        }
        assert!(paper_java_major("../1.21", 21).is_err());
    }
    #[cfg(unix)]
    #[tokio::test]
    async fn owned_process_keeps_running_without_a_page_and_saves_before_stopping() {
        use std::os::unix::fs::PermissionsExt;
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let id = uuid::Uuid::new_v4().to_string();
        let settings = ServerSettings {
            ram_mb: 2048,
            view_distance: 8,
            simulation_distance: 8,
            max_players: 20,
            preferred_local_port: 25565,
            minecraft_version: "1.21.8".into(),
            software: "paper".into(),
            java_args: String::new(),
        };
        let record = crate::local_host::ServerRecord {
            id: id.clone(),
            name: "Owned process fixture".into(),
            subdomain: "fixture".into(),
            hostname: "fixture.spudzware.net".into(),
            settings: settings.clone(),
            status: "offline".into(),
            tunnel_connected: false,
            device_id: None,
        };
        app.local_host
            .apply_record(record, "fixture-account")
            .await
            .unwrap();
        let directory = crate::local_host::server_directory(root.path(), &id).unwrap();
        let jar = directory.join("paper.jar");
        fs::write(&jar, b"process fixture; not a Minecraft server").unwrap();
        let executable = root.path().join("Java path 雪 with spaces");
        fs::write(&executable,r#"#!/usr/bin/env python3
import sys,json,pathlib
pathlib.Path("fixture-arguments.json").write_text(json.dumps(sys.argv[1:]))
print('Done (0.1s)! For help, type "help"',flush=True)
for line in sys.stdin:
 if line.strip()=="save-all flush":pathlib.Path("world/fixture-save.txt").write_text("saved before stop")
 if line.strip()=="stop":break
"#).unwrap();
        fs::set_permissions(&executable, fs::Permissions::from_mode(0o700)).unwrap();
        spawn_java(
            app.local_host.clone(),
            id.clone(),
            executable.to_str().unwrap(),
            &jar,
            &settings,
            25570,
        )
        .await
        .unwrap();
        assert!(!app.can_close());
        for _ in 0..100 {
            if app.local_host.state(&id).unwrap().server_status == "online" {
                break;
            }
            tokio::time::sleep(Duration::from_millis(20)).await;
        }
        assert_eq!(app.local_host.state(&id).unwrap().server_status, "online");
        let arguments: Vec<String> =
            serde_json::from_slice(&fs::read(directory.join("fixture-arguments.json")).unwrap())
                .unwrap();
        assert_eq!(
            arguments,
            vec![
                "-Xms512M".to_owned(),
                "-Xmx2048M".into(),
                "-jar".into(),
                jar.to_string_lossy().into(),
                "nogui".into()
            ]
        );
        stop(&app.local_host, &id).await.unwrap();
        assert_eq!(
            fs::read_to_string(directory.join("world/fixture-save.txt")).unwrap(),
            "saved before stop"
        );
        assert!(!process_marker(root.path(), &id).unwrap().exists());
        assert!(app.can_close());
        assert!(!directory.join("eula.txt").exists());
    }
    #[cfg(unix)]
    #[test]
    fn recovered_process_control_does_not_kill_an_unverified_pid() {
        let root = tempfile::tempdir().unwrap();
        let (events, _) = tokio::sync::broadcast::channel(16);
        let host = LocalHost::new(
            root.path().into(),
            crate::diagnostics::Diagnostics::new(root.path().into()),
            events,
        )
        .unwrap();
        let id = uuid::Uuid::new_v4().to_string();
        let jar = crate::local_host::server_directory(root.path(), &id)
            .unwrap()
            .join("paper.jar");
        let mut child = std::process::Command::new("/bin/sleep")
            .arg("30")
            .spawn()
            .unwrap();
        let system = process_system(child.id());
        // Some isolated runners cannot inspect a child through /proc. Either an
        // actual mismatching command or an unverifiable PID must be refused.
        let started_at = system
            .process(sysinfo::Pid::from_u32(child.id()))
            .map(|process| process.start_time())
            .unwrap_or(1);
        let identity = ProcessIdentity {
            pid: child.id(),
            started_at,
            jar,
            executable: "/bin/sleep".into(),
            port: 25565,
        };
        atomic_write(
            &process_marker(root.path(), &id).unwrap(),
            &serde_json::to_vec(&identity).unwrap(),
        )
        .unwrap();
        assert!(force_stop_recovered(&host, &id).is_err());
        assert!(child.try_wait().unwrap().is_none());
        child.kill().unwrap();
        child.wait().unwrap();
    }
}
