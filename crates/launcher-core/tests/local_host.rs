use launcher_core::{
    diagnostics::Diagnostics,
    launcher_update::{UpdateArtifact, UpdateManifest},
    local_host::{
        available_ram_safety, ram_safety, server_directory, HostState, LocalHost, ServerRecord, ServerSettings, Telemetry,
    },
    local_server::{choose_port, write_properties, whitelist_enabled, set_whitelist},
    security::redact,
    spudzware_account::{api_url, tunnel_url, validate_api_url},
    tasks, Launcher,
};
use serde_json::json;
use std::collections::BTreeMap;

fn settings() -> ServerSettings {
    ServerSettings {
        ram_mb: 8192,
        view_distance: 16,
        simulation_distance: 10,
        max_players: 30,
        preferred_local_port: 25565,
        minecraft_version: "1.21.8".into(),
        software: "paper".into(),
        java_args: String::new(),
    }
}
fn record() -> ServerRecord {
    ServerRecord {
        id: uuid::Uuid::new_v4().to_string(),
        name: "Potato SMP".into(),
        subdomain: "potato-smp".into(),
        hostname: "potato-smp.spudzware.net".into(),
        settings: settings(),
        status: "offline".into(),
        tunnel_connected: false,
        device_id: None,
    }
}
#[test]
fn serverpc_v1228_settings_are_validated_without_cloud_plan_limits() {
    let mut value = settings();
    value.validate().unwrap();
    value.ram_mb = 65536;
    value.max_players = 1000;
    value.view_distance = 64;
    value.validate().unwrap();
    value.simulation_distance = 0;
    assert!(value.validate().is_err());
    value.simulation_distance = 10;
    value.max_players = 0;
    assert!(value.validate().is_err());
    value.max_players = 20;
    value.minecraft_version = "../world".into();
    assert!(value.validate().is_err());
    value.minecraft_version = "1.21.8".into();
    value.java_args = "-javaagent:untrusted.jar".into();
    assert!(value.supported().is_err());
    value.java_args.clear();
    value.software = "fabric".into();
    assert!(value.validate().is_ok());
    assert!(value.supported().is_ok());
}
#[test]
fn ram_reserves_the_system_and_other_hosted_servers() {
    assert!(ram_safety(8192, 16384, 0).is_ok());
    assert!(ram_safety(15360, 16384, 0).is_err());
    assert!(ram_safety(8192, 16384, 8192).is_err());
    assert!(ram_safety(2048, 0, 0).is_err());
    assert!(ram_safety(10240, 16384, 0).unwrap().is_some());
    assert_eq!(
        settings().java_memory_args(),
        vec!["-Xms2048M", "-Xmx8192M"]
    );
}
#[test]
fn available_memory_refusal_reports_the_real_prestart_requirement() {
    let message = available_ram_safety(1024, 600).unwrap_err().to_string();
    for fact in ["1024 MB", "available: 600 MB", "required: 2048 MB", "Minecraft has not started"] {
        assert!(message.contains(fact), "Missing actionable admission fact: {fact}");
    }
    assert!(available_ram_safety(1024, 2047).is_err());
    assert!(available_ram_safety(1024, 2048).is_ok());
    assert!(available_ram_safety(1024, 4096).is_ok());
    assert!(available_ram_safety(u64::MAX, u64::MAX).is_err());
}
#[test]
fn local_host_paths_cannot_escape_the_isolated_uuid_directory() {
    let root = tempfile::tempdir().unwrap();
    let id = uuid::Uuid::new_v4().to_string();
    assert_eq!(
        server_directory(root.path(), &id).unwrap(),
        root.path().join("local-servers").join(&id)
    );
    for invalid in [
        "../instances",
        "../../world",
        "C:/servers",
        "..",
        "potato-smp",
        "/tmp/server",
    ] {
        assert!(server_directory(root.path(), invalid).is_err());
    }
    #[cfg(unix)]
    {
        let outside = tempfile::tempdir().unwrap();
        std::fs::create_dir_all(root.path().join("local-servers")).unwrap();
        std::os::unix::fs::symlink(outside.path(), root.path().join("local-servers").join(&id))
            .unwrap();
        assert!(server_directory(root.path(), &id).is_err());
    }
}
#[test]
fn properties_bind_only_loopback_and_do_not_accept_the_eula() {
    let root = tempfile::tempdir().unwrap();
    let id = uuid::Uuid::new_v4().to_string();
    write_properties(root.path(), &id, &settings(), 25570).unwrap();
    let folder = server_directory(root.path(), &id).unwrap();
    let text = std::fs::read_to_string(folder.join("server.properties")).unwrap();
    for line in [
        "server-ip=127.0.0.1",
        "server-port=25570",
        "view-distance=16",
        "simulation-distance=10",
        "max-players=30",
        "online-mode=true",
        "enable-rcon=false",
    ] {
        assert!(text.contains(line), "{line}");
    }
    assert!(!folder.join("eula.txt").exists());
    assert!(!root.path().join("instances").exists());
}
#[test]
fn an_occupied_preferred_port_falls_back_to_another_loopback_port() {
    let occupied = std::net::TcpListener::bind(("127.0.0.1", 0)).unwrap();
    let selected = choose_port(occupied.local_addr().unwrap().port()).unwrap();
    assert_ne!(selected, occupied.local_addr().unwrap().port());
    assert!(selected >= 1024);
    assert!(choose_port(80).is_err());
}
#[test]
fn new_servers_have_optional_whitelist_off_and_existing_opt_in_survives_preparation() {
    let root = tempfile::tempdir().unwrap();
    let id = uuid::Uuid::new_v4().to_string();
    assert!(!whitelist_enabled(root.path(), &id).unwrap());
    write_properties(root.path(), &id, &settings(), 25570).unwrap();
    let directory = server_directory(root.path(), &id).unwrap();
    let text = std::fs::read_to_string(directory.join("server.properties")).unwrap();
    assert!(text.contains("white-list=false\n"));
    assert!(text.contains("enforce-whitelist=false\n"));
    std::fs::write(directory.join("server.properties"), "white-list : true\nenforce-whitelist true\n").unwrap();
    write_properties(root.path(), &id, &settings(), 25570).unwrap();
    assert!(whitelist_enabled(root.path(), &id).unwrap());
    set_whitelist(root.path(), &id, true).unwrap();
    write_properties(root.path(), &id, &settings(), 25571).unwrap();
    assert!(whitelist_enabled(root.path(), &id).unwrap());
}
#[test]
fn whitelist_changes_keep_worlds_player_entries_and_unrelated_property_text() {
    let root = tempfile::tempdir().unwrap();
    let id = uuid::Uuid::new_v4().to_string();
    let directory = server_directory(root.path(), &id).unwrap();
    std::fs::create_dir_all(directory.join("world")).unwrap();
    let original = "# owner settings\r\nonline-mode=true\r\nmotd=Private world\r\nwhite-list : true\r\nenforce-whitelist=true\r\nwhite-list=true\r\n";
    std::fs::write(directory.join("server.properties"), original).unwrap();
    std::fs::write(directory.join("whitelist.json"), b"[{\"name\":\"KeptPlayer\"}]").unwrap();
    std::fs::write(directory.join("world/level.dat"), b"unchanged-world").unwrap();
    assert!(whitelist_enabled(root.path(), &id).unwrap());
    set_whitelist(root.path(), &id, false).unwrap();
    assert!(!whitelist_enabled(root.path(), &id).unwrap());
    let text = std::fs::read_to_string(directory.join("server.properties")).unwrap();
    assert_eq!(text, "# owner settings\r\nonline-mode=true\r\nmotd=Private world\r\nwhite-list=false\r\nenforce-whitelist=false\r\n");
    assert_eq!(std::fs::read(directory.join("whitelist.json")).unwrap(), b"[{\"name\":\"KeptPlayer\"}]");
    assert_eq!(std::fs::read(directory.join("world/level.dat")).unwrap(), b"unchanged-world");
}
#[tokio::test]
async fn whitelist_dispatch_refuses_changes_while_a_server_is_reported_running() {
    let root = tempfile::tempdir().unwrap();
    let app = Launcher::new(root.path().into()).unwrap();
    let record = record();
    app.local_host.apply_record(record.clone(), "fixture-account").await.unwrap();
    let directory = server_directory(root.path(), &record.id).unwrap();
    let before = std::fs::read(directory.join("server.properties")).unwrap();
    app.local_host.change(&record.id, |s| {s.server_status="online".into();s.telemetry.server_running=true;});
    let error = app.local_host_dispatch("local_host_whitelist", &json!({"id":record.id,"enabled":false})).await.unwrap_err();
    assert!(error.to_string().contains("Stop and save"));
    assert_eq!(std::fs::read(directory.join("server.properties")).unwrap(), before);
}
#[test]
fn session_agent_and_minecraft_secrets_are_redacted() {
    let text = r#"{"token":"session-secret-value","agentToken":"agent-secret-value","minecraftToken":"minecraft-secret-value","password":"password-secret-value"} wss://api.spudzware.net/api/launcher/local-host/tunnel?token=query-secret-value&x=1 Authorization: Bearer header-secret-value"#;
    let safe = redact(text, &[]);
    for secret in [
        "session-secret-value",
        "agent-secret-value",
        "minecraft-secret-value",
        "password-secret-value",
        "query-secret-value",
        "header-secret-value",
    ] {
        assert!(!safe.contains(secret), "{safe}");
    }
}
#[test]
fn only_the_exact_https_api_and_wss_tunnel_origins_are_accepted() {
    assert!(api_url("/api/launcher/local-host/servers").is_ok());
    assert!(validate_api_url("https://api.spudzware.net.evil.example/api/auth/login").is_err());
    assert!(validate_api_url("http://api.spudzware.net/api/auth/login").is_err());
    assert!(validate_api_url("https://user:pass@api.spudzware.net/api/auth/login").is_err());
    let token = "a-valid-structural-test-token";
    assert!(tunnel_url(
        "wss://api.spudzware.net/api/launcher/local-host/tunnel",
        token,
        1
    )
    .is_ok());
    for url in [
        "ws://api.spudzware.net/api/launcher/local-host/tunnel",
        "wss://evil.example/api/launcher/local-host/tunnel",
        "wss://api.spudzware.net:444/api/launcher/local-host/tunnel",
        "wss://api.spudzware.net/arbitrary/tunnel",
        "wss://api.spudzware.net/api/launcher/local-host/tunnel?target=192.168.1.1",
    ] {
        assert!(tunnel_url(url, token, 1).is_err());
    }
    assert!(tunnel_url(
        "wss://api.spudzware.net/api/launcher/local-host/tunnel",
        token,
        2
    )
    .is_err());
}
#[test]
fn unknown_telemetry_serializes_as_unknown_rather_than_fabricated_numbers() {
    let record = record();
    let state = HostState {
        server: record,
        server_status: "offline".into(),
        tunnel_status: "disconnected".into(),
        telemetry: Telemetry {
            ram_limit_mb: 8192,
            ..Default::default()
        },
        restart_required: false,
        eula_accepted: false,
        message: None,
        account_id: "fixture-account".into(),
    };
    let value = serde_json::to_value(state).unwrap();
    assert!(value["telemetry"]["players"].is_null());
    assert!(value["telemetry"]["ramUsedMb"].is_null());
    assert_eq!(value["telemetry"]["serverRunning"], false);
    assert!(!value.to_string().contains("token"));
}
#[tokio::test]
async fn authoritative_metadata_persists_and_a_damaged_cache_is_backed_up() {
    let root = tempfile::tempdir().unwrap();
    let (events, _) = tokio::sync::broadcast::channel(32);
    let host = LocalHost::new(
        root.path().into(),
        Diagnostics::new(root.path().into()),
        events,
    )
    .unwrap();
    let record = record();
    host.apply_record(record.clone(), "fixture-account")
        .await
        .unwrap();
    let path = server_directory(root.path(), &record.id)
        .unwrap()
        .join("spudzware-local.json");
    let original = b"{damaged local metadata";
    std::fs::write(&path, original).unwrap();
    let mut updated = record.clone();
    updated.settings.max_players = 200;
    host.apply_record(updated, "fixture-account").await.unwrap();
    let backups = std::fs::read_dir(root.path().join("backups"))
        .unwrap()
        .collect::<Vec<_>>();
    assert_eq!(backups.len(), 1);
    assert_eq!(
        std::fs::read(backups[0].as_ref().unwrap().path()).unwrap(),
        original
    );
    let saved: serde_json::Value = serde_json::from_slice(&std::fs::read(path).unwrap()).unwrap();
    assert_eq!(saved["server"]["settings"]["maxPlayers"], 200);
    assert!(!saved.to_string().contains("token"));
    let before = host.device_id().unwrap();
    assert_eq!(before, host.device_id().unwrap());
}
#[tokio::test]
async fn aborting_a_tunnel_command_does_not_leave_the_task_registry_busy() {
    let root = tempfile::tempdir().unwrap();
    let app = Launcher::new(root.path().into()).unwrap();
    let task = app
        .tasks
        .begin(
            "remote-host-start",
            &json!({"id":uuid::Uuid::new_v4().to_string()}),
        )
        .unwrap();
    let completion = tasks::CompletionGuard::new(task.clone());
    let worker = tokio::spawn(async move {
        let _completion = completion;
        tasks::scope(task, std::future::pending::<()>()).await;
    });
    tokio::task::yield_now().await;
    worker.abort();
    let _ = worker.await;
    assert!(!app.tasks.busy());
    assert_eq!(app.tasks.list()[0].status, "cancelled");
}
#[test]
fn update_metadata_rejects_unsigned_foreign_and_traversing_artifacts() {
    let mut manifest = UpdateManifest {
        version: "0.3.0".into(),
        channel: "stable".into(),
        required: false,
        minimum_version: None,
        notes: "Local hosting improvements".into(),
        pub_date: "2026-10-08T00:00:00Z".into(),
        platforms: BTreeMap::from([(
            "windows-x86_64".into(),
            UpdateArtifact {
                signature: String::new(),
                sha256: "0".repeat(64),
                size: 100,
                url: "https://api.spudzware.net/api/launcher/update/files/launcher.exe".into(),
            },
        )]),
    };
    assert!(manifest.validate().is_err());
    for url in [
        "https://evil.example/launcher.exe",
        "http://api.spudzware.net/api/launcher/update/files/launcher.exe",
        "https://api.spudzware.net/api/launcher/update/files/a%2fb.exe",
        "https://api.spudzware.net/api/launcher/update/files/../private.key",
        "https://api.spudzware.net/api/launcher/update/files/launcher.exe?redirect=evil",
    ] {
        assert!(
            launcher_core::launcher_update::validate_artifact_url(url).is_err(),
            "{url}"
        );
    }
    manifest.version = "0.3.0-beta.1".into();
    assert!(manifest.validate().is_err());
}
