//! Public release metadata only. Artifact verification and installation use Tauri's updater.
use crate::spudzware_account::{validate_api_url, ServiceApi};
use anyhow::{ensure, Context, Result};
use base64::{engine::general_purpose::STANDARD, Engine};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

const APPROVED_PATH: &str = "/api/launcher/releases";
const SIGNATURE_LINE: &str = "SPUDZWARE-TAURI-SIGNATURE-V1 ";
#[derive(Clone, Serialize, Deserialize)]
pub struct UpdateArtifact {
    pub signature: String,
    pub url: String,
    pub sha256: String,
    pub size: u64,
}
#[derive(Clone, Serialize, Deserialize)]
pub struct UpdateManifest {
    pub version: String,
    #[serde(default)]
    pub notes: String,
    pub pub_date: String,
    pub platforms: BTreeMap<String, UpdateArtifact>,
    #[serde(default = "stable_channel")]
    pub channel: String,
    #[serde(default)]
    pub required: bool,
    #[serde(default, rename = "minimumVersion")]
    pub minimum_version: Option<String>,
}
fn stable_channel() -> String { "stable".into() }
pub fn validate_channel(channel: &str) -> Result<()> {
    ensure!(["stable", "beta"].contains(&channel), "Choose Stable or opt in to Beta updates");
    Ok(())
}
impl UpdateManifest {
    pub fn required_for(&self, current: &str) -> bool {
        self.channel == "stable" || self.required || self.minimum_version.as_ref().is_some_and(|minimum| {
            matches!((semver::Version::parse(current), semver::Version::parse(minimum)), (Ok(current), Ok(minimum)) if current < minimum)
        })
    }
    pub fn validate(&self) -> Result<()> {
        self.validate_for("stable")
    }
    pub fn validate_for(&self, channel: &str) -> Result<()> {
        validate_channel(channel)?;
        ensure!(self.channel == channel, "Update belongs to a different channel");
        ensure!(
            self.version.len() <= 128 && self.platforms.len() <= 8,
            "Launcher release metadata exceeds the size limit"
        );
        let version = semver::Version::parse(&self.version)
            .context("SPUDZWARE published an invalid launcher version")?;
        ensure!(
            channel != "stable" || version.pre.is_empty(),
            "The Stable channel returned a prerelease"
        );
        ensure!(
            self.notes.len() <= 48000 && self.pub_date.len() <= 128,
            "Launcher release metadata exceeds the size limit"
        );
        time::OffsetDateTime::parse(
            &self.pub_date,
            &time::format_description::well_known::Rfc3339,
        )
        .context("SPUDZWARE published an invalid release date")?;
        let artifact = self
            .platforms
            .get("windows-x86_64")
            .context("No Windows x64 update was published")?;
        validate_artifact_url(&artifact.url)?;
        ensure!(artifact.sha256.len() == 64 && artifact.sha256.bytes().all(|b| b.is_ascii_hexdigit()), "Invalid update SHA-256");
        ensure!(artifact.size > 0 && artifact.size <= 256 * 1024 * 1024, "Invalid update package size");
        if let Some(minimum) = &self.minimum_version {
            ensure!(semver::Version::parse(minimum)? <= version, "Minimum version exceeds the published version");
        }
        ensure!(
            !artifact.signature.trim().is_empty() && artifact.signature.len() <= 8192,
            "The launcher update has no valid signature metadata"
        );
        signature(&artifact.signature)?;
        Ok(())
    }
}
pub fn validate_artifact_url(value: &str) -> Result<()> {
    let url = validate_api_url(value)?;
    ensure!(
        url.query().is_none(),
        "Unexpected update download parameters"
    );
    if let Some(build) = url.path().strip_prefix("/api/launcher/releases/windows/")
        .and_then(|path| path.strip_suffix("/download"))
    {
        ensure!(safe_build_id(build), "Invalid update build ID");
        return Ok(());
    }
    let name = url
        .path()
        .strip_prefix("/api/launcher/update/files/")
        .context("Unexpected update artifact path")?;
    ensure!(
        !name.is_empty()
            && name.len() <= 180
            && name != "."
            && name != ".."
            && name
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'_' || b == b'-'),
        "Invalid update artifact filename"
    );
    Ok(())
}
fn safe_build_id(build: &str) -> bool {
    build.len() <= 96
        && build.as_bytes().first().is_some_and(u8::is_ascii_alphanumeric)
        && !build.contains("..")
        && build.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-'))
}

#[derive(Deserialize)]
struct ReleaseCatalog {
    ok: bool,
    schema_version: u32,
    releases: Vec<CatalogRelease>,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CatalogRelease {
    platform: String,
    build_id: String,
    version: String,
    channel: String,
    filename: String,
    size_bytes: u64,
    sha256: String,
    release_notes: String,
    published_at: String,
    download_url: String,
}

fn catalog_update(catalog: ReleaseCatalog, current: &str, channel: &str) -> Result<Option<UpdateManifest>> {
    ensure!(catalog.ok && catalog.schema_version == 1, "Unsupported release catalog");
    let current = semver::Version::parse(current)?;
    let mut best: Option<(bool, semver::Version, CatalogRelease)> = None;
    for entry in catalog.releases {
        let stable = entry.channel == "stable";
        if entry.platform != "windows" || entry.version == "Pre-release"
            || !(stable || channel == "beta" && matches!(entry.channel.as_str(), "beta" | "prerelease"))
        {
            continue;
        }
        let version = semver::Version::parse(&entry.version)?;
        if version > current && best.as_ref().is_none_or(|(previous_stable, previous_version, _)| {
            (stable, &version) > (*previous_stable, previous_version)
        }) {
            best = Some((stable, version, entry));
        }
    }
    let Some((stable, _, entry)) = best else { return Ok(None); };
    let path = format!("{APPROVED_PATH}/windows/{}/download", entry.build_id);
    ensure!(safe_build_id(&entry.build_id) && path == entry.download_url
        && (entry.filename.ends_with(".exe") || entry.filename.ends_with(".msi")), "Invalid Windows release artifact");
    let (notes, signature) = entry.release_notes.rsplit_once('\n')
        .map(|(notes, signed)| (notes, signed.strip_prefix(SIGNATURE_LINE)))
        .unwrap_or(("", entry.release_notes.strip_prefix(SIGNATURE_LINE)));
    let signature = signature.context("The published Windows update has no Tauri signature")?;
    let manifest = UpdateManifest {
        version: entry.version, notes: notes.to_owned(), pub_date: entry.published_at,
        channel: if stable { "stable" } else { "beta" }.into(), required: stable, minimum_version: None,
        platforms: BTreeMap::from([("windows-x86_64".into(), UpdateArtifact {
            signature: signature.to_owned(),
            url: crate::spudzware_account::api_url(&path)?.into(),
            sha256: entry.sha256, size: entry.size_bytes,
        })]),
    };
    manifest.validate_for(&manifest.channel)?;
    Ok(Some(manifest))
}
pub fn update_path() -> String {
    update_path_for("stable").expect("Stable is a valid channel")
}
pub fn update_path_for(channel: &str) -> Result<String> {
    validate_channel(channel)?;
    Ok(format!(
        "/api/launcher/update/latest?channel={channel}&platform=windows-x86_64&currentVersion={}",
        env!("CARGO_PKG_VERSION")
    ))
}
#[derive(Clone)]
pub enum ReleaseStatus {
    Available(UpdateManifest),
    UpToDate,
    NoRelease,
}
pub async fn check_release(api: &ServiceApi) -> Result<ReleaseStatus> {
    check_release_for(api, "stable").await
}
/// Stable is the required baseline even when a user opts in to Beta.
/// A client already newer than Stable is never downgraded.
pub async fn check_selected_release(api: &ServiceApi, channel: &str) -> Result<ReleaseStatus> {
    validate_channel(channel)?;
    let (catalog, _): (Option<ReleaseCatalog>, _) = api.public_release(APPROVED_PATH).await?;
    if let Some(catalog) = catalog {
        if let Some(manifest) = catalog_update(catalog, env!("CARGO_PKG_VERSION"), channel)? {
            return Ok(ReleaseStatus::Available(manifest));
        }
    }
    let stable = check_release_for(api, "stable").await?;
    if channel == "stable" || matches!(stable, ReleaseStatus::Available(_)) { return Ok(stable); }
    check_release_for(api, "beta").await
}
pub async fn check_release_for(api: &ServiceApi, channel: &str) -> Result<ReleaseStatus> {
    let (manifest, missing): (Option<UpdateManifest>, bool) =
        api.public_release(&update_path_for(channel)?).await?;
    if missing {
        return Ok(ReleaseStatus::NoRelease);
    }
    let Some(manifest) = manifest else {
        return Ok(ReleaseStatus::UpToDate);
    };
    manifest.validate_for(channel)?;
    if semver::Version::parse(&manifest.version)?
        <= semver::Version::parse(env!("CARGO_PKG_VERSION"))?
    {
        return Ok(ReleaseStatus::UpToDate);
    }
    Ok(ReleaseStatus::Available(manifest))
}
pub async fn check(api: &ServiceApi) -> Result<Option<UpdateManifest>> {
    match check_release(api).await? {
        ReleaseStatus::Available(v) => Ok(Some(v)),
        _ => Ok(None),
    }
}
pub fn public_key(encoded: &str) -> Result<minisign_verify::PublicKey> {
    let bytes = STANDARD
        .decode(encoded.trim())
        .context("A valid publisher public signing key is required")?;
    let text =
        std::str::from_utf8(&bytes).context("A valid publisher public signing key is required")?;
    minisign_verify::PublicKey::decode(text)
        .context("A valid publisher public signing key is required")
}
fn signature(encoded: &str) -> Result<minisign_verify::Signature> {
    let bytes = STANDARD
        .decode(encoded.trim())
        .map_err(|_| verification_error())?;
    let text = std::str::from_utf8(&bytes).map_err(|_| verification_error())?;
    minisign_verify::Signature::decode(text).map_err(|_| verification_error())
}
fn verification_error() -> anyhow::Error {
    anyhow::anyhow!("Update verification failed. The update was not installed.")
}
pub fn verify_artifact(bytes: &[u8], encoded_signature: &str, encoded_key: &str) -> Result<()> {
    let key = public_key(encoded_key).map_err(|_| verification_error())?;
    let signature = signature(encoded_signature)?;
    key.verify(bytes, &signature, false)
        .map_err(|_| verification_error())
}
pub fn verify_download(bytes: &[u8], manifest: &UpdateManifest, key: &str) -> Result<()> {
    use sha2::{Digest, Sha256};
    let artifact = &manifest.platforms["windows-x86_64"];
    ensure!(bytes.len() as u64 == artifact.size && format!("{:x}", Sha256::digest(bytes)).eq_ignore_ascii_case(&artifact.sha256), "Update verification failed. SHA-256 or size does not match.");
    verify_artifact(bytes, &artifact.signature, key)?;
    if artifact.url.contains("/api/launcher/releases/windows/") {
        let signed = signature(&artifact.signature)?;
        let mut versions = signed.trusted_comment().split('\t').filter_map(|field| field.strip_prefix("version:"));
        ensure!(versions.next() == Some(manifest.version.as_str()) && versions.next().is_none(),
            "Update signature does not match the published version");
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use futures_util::StreamExt;
    use tokio::{
        io::{AsyncReadExt, AsyncWriteExt},
        net::TcpListener,
    };
    // Public, prehashed fixture from minisign-verify 0.2.5. No private test or publisher key.
    const KEY: &str = "untrusted comment: minisign public key E7620F1842B4E81F\nRWQf6LRCGA9i53mlYecO4IzT51TGPpvWucNSCh1CBM0QTaLn73Y7GFO3";
    const SIG: &str = "untrusted comment: signature from minisign secret key\nRUQf6LRCGA9i559r3g7V1qNyJDApGip8MfqcadIgT9CuhV3EMhHoN1mGTkUidF/z7SrlQgXdy8ofjb7bNJJylDOocrCo8KLzZwo=\ntrusted comment: timestamp:1556193335\tfile:test\ny/rUw2y8/hOUYjZU71eHp/Wo1KZ40fGy2VJEDl34XMJM+TX48Ss/17u3IvIfbVR1FkZZSNCisQbuQY+bHwhEBg==";
    fn manifest(version: &str) -> UpdateManifest {
        UpdateManifest {
            version: version.into(),
            channel: "stable".into(),
            required: false,
            minimum_version: None,
            notes: "Fixture release".into(),
            pub_date: "2026-10-09T00:00:00Z".into(),
            platforms: BTreeMap::from([(
                "windows-x86_64".into(),
                UpdateArtifact {
                    sha256: "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08".into(),
                    size: 4,
                    url: "https://api.spudzware.net/api/launcher/update/files/fixture.exe".into(),
                    signature: STANDARD.encode(SIG),
                },
            )]),
        }
    }
    #[test]
    fn channels_hashes_and_minimum_versions_are_validated() {
        let mut m=manifest("0.9.0-beta.2");m.channel="beta".into();
        m.validate_for("beta").unwrap();assert!(m.validate_for("stable").is_err());
        assert!(update_path_for("beta&platform=android").is_err());
        assert!(update_path_for("dev").is_err());
        m.minimum_version=Some("1.0.0".into());assert!(m.validate_for("beta").is_err());
        let m=manifest("0.9.0");verify_download(b"test",&m,&STANDARD.encode(KEY)).unwrap();
        assert!(verify_download(b"Test",&m,&STANDARD.encode(KEY)).is_err());
        let mut m=m;m.platforms.get_mut("windows-x86_64").unwrap().size=5;
        assert!(verify_download(b"test",&m,&STANDARD.encode(KEY)).is_err());
    }
    #[test]
    fn stable_is_required_and_beta_is_opt_in_with_optional_or_required_policy() {
        let mut m=manifest("0.9.0");
        assert!(m.required_for("0.4.12"));
        m.channel="beta".into();assert!(!m.required_for("0.4.12"));
        m.required=true;assert!(m.required_for("0.4.12"));
        m.required=false;m.minimum_version=Some("0.5.0".into());
        assert!(m.required_for("0.4.12"));assert!(!m.required_for("0.6.0"));
    }
    #[test]
    fn updater_config_contains_the_real_public_key_and_https_stable_endpoint() {
        let config: serde_json::Value =
            serde_json::from_str(include_str!("../../../src-tauri/tauri.conf.json")).unwrap();
        public_key(config["plugins"]["updater"]["pubkey"].as_str().unwrap()).unwrap();
        assert_eq!(config["bundle"]["createUpdaterArtifacts"], true);
        assert_eq!(config["plugins"]["updater"]["requireSignedVersion"], true);
        let endpoint = config["plugins"]["updater"]["endpoints"][0]
            .as_str()
            .unwrap();
        assert!(
            endpoint.starts_with("https://api.spudzware.net/api/launcher/update/latest?")
                && endpoint.contains("channel=stable")
        );
    }
    #[test]
    fn real_signature_accepts_its_message_and_rejects_tampering_unsigned_and_wrong_publisher() {
        let key = STANDARD.encode(KEY);
        let signature = STANDARD.encode(SIG);
        verify_artifact(b"test", &signature, &key).unwrap();
        for (bytes, sig, k) in [
            (b"Test".as_slice(), signature.as_str(), key.as_str()),
            (b"test".as_slice(), "", key.as_str()),
        ] {
            assert!(verify_artifact(bytes, sig, k).is_err());
        }
        let config: serde_json::Value =
            serde_json::from_str(include_str!("../../../src-tauri/tauri.conf.json")).unwrap();
        assert!(verify_artifact(
            b"test",
            &signature,
            config["plugins"]["updater"]["pubkey"].as_str().unwrap()
        )
        .is_err());
    }
    #[test]
    fn malformed_versions_dates_signatures_and_untrusted_artifact_hosts_are_rejected() {
        manifest("0.4.1").validate().unwrap();
        for version in ["bad", "0.4.1-beta.1"] {
            assert!(manifest(version).validate().is_err());
        }
        let mut m = manifest("0.4.1");
        m.pub_date = "not-a-date".into();
        assert!(m.validate().is_err());
        for url in [
            "http://api.spudzware.net/api/launcher/update/files/a.exe",
            "https://elsewhere.example/api/launcher/update/files/a.exe",
            "https://api.spudzware.net/api/launcher/update/files/../a.exe",
            "https://api.spudzware.net/api/launcher/update/files/a.exe?bypass=1",
        ] {
            assert!(validate_artifact_url(url).is_err());
        }
        let mut m = manifest("0.4.1");
        m.platforms.get_mut("windows-x86_64").unwrap().signature = "not-a-signature".into();
        assert!(m.validate().is_err());
    }
    async fn release_response(status: &str, body: String) -> Result<ReleaseStatus> {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let address = listener.local_addr().unwrap();
        let status = status.to_owned();
        let server = tokio::spawn(async move {
            let (mut socket, _) = listener.accept().await.unwrap();
            let mut bytes = [0u8; 8192];
            let n = socket.read(&mut bytes).await.unwrap();
            assert!(std::str::from_utf8(&bytes[..n])
                .unwrap()
                .starts_with("GET /api/launcher/update/latest?channel=stable"));
            let reply=format!("HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",body.len());
            socket.write_all(reply.as_bytes()).await.unwrap();
        });
        let api = ServiceApi::release_fixture(
            reqwest::Url::parse(&format!("http://{address}/")).unwrap(),
        );
        let result = check_release(&api).await;
        server.await.unwrap();
        result
    }
    #[tokio::test]
    async fn missing_current_and_no_content_releases_are_nonfatal_states() {
        assert!(matches!(
            release_response(
                "404 Not Found",
                "No launcher release is published on this channel.".into()
            )
            .await
            .unwrap(),
            ReleaseStatus::NoRelease
        ));
        assert!(matches!(
            release_response("204 No Content", "".into()).await.unwrap(),
            ReleaseStatus::UpToDate
        ));
        assert!(matches!(
            release_response("200 OK", serde_json::to_string(&manifest("0.4.0")).unwrap())
                .await
                .unwrap(),
            ReleaseStatus::UpToDate
        ));
    }
    #[tokio::test]
    async fn available_malformed_and_offline_metadata_are_bounded() {
        let mut newer=semver::Version::parse(env!("CARGO_PKG_VERSION")).unwrap();
        newer.patch+=1;
        assert!(matches!(
            release_response("200 OK", serde_json::to_string(&manifest(&newer.to_string())).unwrap())
                .await
                .unwrap(),
            ReleaseStatus::Available(_)
        ));
        assert!(release_response("200 OK", "{broken-json".into())
            .await
            .is_err());
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let address = listener.local_addr().unwrap();
        drop(listener);
        let api = ServiceApi::release_fixture(
            reqwest::Url::parse(&format!("http://{address}/")).unwrap(),
        );
        assert!(
            tokio::time::timeout(std::time::Duration::from_secs(1), check_release(&api))
                .await
                .unwrap()
                .is_err()
        );
        let root = tempfile::tempdir().unwrap();
        assert!(crate::Launcher::new(root.path().into())
            .unwrap()
            .store
            .settings()
            .is_ok());
    }
    #[tokio::test]
    async fn beta_subscription_cannot_bypass_newer_stable_and_does_not_downgrade() {
        for stable_available in [true,false] {
            let listener=TcpListener::bind("127.0.0.1:0").await.unwrap();let address=listener.local_addr().unwrap();
            let server=tokio::spawn(async move {
                let (mut catalog,_)=listener.accept().await.unwrap();
                let mut bytes=[0u8;8192];let n=catalog.read(&mut bytes).await.unwrap();
                assert!(std::str::from_utf8(&bytes[..n]).unwrap().starts_with("GET /api/launcher/releases "));
                catalog.write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await.unwrap();
                for index in 0..if stable_available {1}else{2} {
                    let (mut socket,_)=listener.accept().await.unwrap();let mut bytes=[0u8;8192];let n=socket.read(&mut bytes).await.unwrap();
                    let request=std::str::from_utf8(&bytes[..n]).unwrap();
                    let channel=if index==0 {"stable"}else{"beta"};assert!(request.contains(&format!("channel={channel}&platform=windows-x86_64")));
                    let body=if index==0 && !stable_available {String::new()}else {
                        let mut next=semver::Version::parse(env!("CARGO_PKG_VERSION")).unwrap();next.patch+=1;
                        let mut m=manifest(&next.to_string());m.channel=channel.into();serde_json::to_string(&m).unwrap()
                    };
                    let status=if body.is_empty(){"204 No Content"}else{"200 OK"};
                    socket.write_all(format!("HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",body.len()).as_bytes()).await.unwrap();
                }
            });
            let api=ServiceApi::release_fixture(reqwest::Url::parse(&format!("http://{address}/")).unwrap());
            let ReleaseStatus::Available(m)=check_selected_release(&api,"beta").await.unwrap()else{panic!("newer release missing")};
            assert_eq!(m.channel,if stable_available{"stable"}else{"beta"});
            assert_eq!(m.required_for(env!("CARGO_PKG_VERSION")),stable_available);
            server.await.unwrap();
        }
    }
    #[test]
    fn approved_windows_catalog_selects_stable_and_keeps_signature_out_of_notes() {
        let manifest=manifest("9.0.0");
        let artifact=&manifest.platforms["windows-x86_64"];
        let build=serde_json::json!({
            "platform":"windows","buildId":"20261108-123456789abc",
            "version":"9.0.0","channel":"stable","filename":"spudzware.exe",
            "sizeBytes":artifact.size,"sha256":artifact.sha256,
            "releaseNotes":format!("Hello\n{SIGNATURE_LINE}{}",artifact.signature),
            "publishedAt":manifest.pub_date,"downloadUrl":"/api/launcher/releases/windows/20261108-123456789abc/download"
        });
        let catalog=|row| serde_json::from_value(serde_json::json!({"ok":true,"schema_version":1,"releases":[row]})).unwrap();
        let release=catalog_update(catalog(build.clone()),"8.0.0","beta").unwrap().unwrap();
        assert_eq!(release.notes,"Hello");
        assert!(release.required);
        assert!(catalog_update(catalog(build.clone()),"9.0.0","stable").unwrap().is_none());
        let mut invalid=build;
        invalid["downloadUrl"]=serde_json::json!("https://wrong.example/update");
        assert!(catalog_update(catalog(invalid),"8.0.0","stable").is_err());
    }
    #[tokio::test]
    async fn cancelled_http_download_drops_the_partial_stream_and_releases_the_socket() {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let address = listener.local_addr().unwrap();
        let (started, ready) = tokio::sync::oneshot::channel();
        let (closed, disconnected) = tokio::sync::oneshot::channel();
        let server = tokio::spawn(async move {
            let (mut socket, _) = listener.accept().await.unwrap();
            let mut buffer = [0u8; 8192];
            socket.read(&mut buffer).await.unwrap();
            socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 1000000\r\nConnection: close\r\n\r\npartial-fixture").await.unwrap();
            let _ = started.send(());
            let result =
                tokio::time::timeout(std::time::Duration::from_secs(2), socket.read(&mut buffer))
                    .await;
            let _ = closed.send(matches!(result, Ok(Ok(0)) | Ok(Err(_))));
        });
        let flow = crate::service_flow::Flow::<()>::default();
        let id = uuid::Uuid::new_v4().to_string();
        let attempt = flow.begin(&id).unwrap();
        attempt.set(()).unwrap();
        let work = tokio::spawn(async move {
            attempt
                .run(async {
                    let response = reqwest::Client::builder()
                        .no_proxy()
                        .build()
                        .unwrap()
                        .get(format!("http://{address}/fixture.exe"))
                        .send()
                        .await?;
                    let mut stream = response.bytes_stream();
                    while let Some(chunk) = stream.next().await {
                        let _ = chunk?;
                    }
                    Ok(())
                })
                .await
        });
        ready.await.unwrap();
        flow.cancel(&id).unwrap();
        assert!(work.await.unwrap().is_err());
        assert!(disconnected.await.unwrap());
        server.await.unwrap();
    }
}
