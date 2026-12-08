//! SPUDZWARE service credentials are separate from Microsoft/Minecraft credentials.
use crate::{security::redact, tasks};
use anyhow::{bail, ensure, Context, Result};
use futures_util::StreamExt;
use reqwest::{Method, StatusCode, Url};
use serde::{de::DeserializeOwned, Deserialize, Serialize};
use serde_json::{json, Value};
use std::{sync::Arc, time::Duration};
use zeroize::{Zeroize, Zeroizing};

pub const API_ORIGIN: &str = "https://api.spudzware.net";
pub const TUNNEL_PATH: &str = "/api/launcher/local-host/tunnel";
pub const PROTOCOL_VERSION: u32 = 1;
const CREDENTIAL: &str = "spudzware-services-session";
const MAX_RESPONSE: usize = 2 * 1024 * 1024;
#[derive(Debug)]
pub struct ServiceError {
    pub status: u16,
    message: String,
}
impl std::fmt::Display for ServiceError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "SPUDZWARE (HTTP {}): {}", self.status, self.message)
    }
}
impl std::error::Error for ServiceError {}
impl ServiceError {
    pub(crate) fn relay_rejected(status:u16)->Self{Self{status,message:"SPUDZWARE address authorization failed. Sign in and retry the connection.".into()}}
}

#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountStatus {
    pub connected: bool,
    pub id: Option<String>,
    pub name: Option<String>,
    #[serde(default)]
    pub email: Option<String>,
    #[serde(default)]
    pub device_name: Option<String>,
    pub message: Option<String>,
}
// Deliberately not Debug or Serialize. The only serialization is into the OS keyring.
#[derive(Deserialize)]
struct SavedCredential {
    token: String,
    account: AccountStatus,
}
impl Drop for SavedCredential {
    fn drop(&mut self) {
        self.token.zeroize();
    }
}
trait CredentialStore: Send + Sync {
    fn get(&self) -> Result<Option<String>>;
    fn set(&self, text: &str) -> Result<()>;
    fn delete(&self) -> Result<()>;
}
struct NativeStore;
impl CredentialStore for NativeStore {
    fn get(&self) -> Result<Option<String>> {
        match entry()?.get_password() {
            Ok(t) => Ok(Some(t)),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(_) => bail!(
                "Unlock the operating-system credential store to connect your SPUDZWARE account"
            ),
        }
    }
    fn set(&self, text: &str) -> Result<()> {
        entry()?.set_password(text).map_err(|_|anyhow::anyhow!("The operating-system credential store could not save your session. No plaintext fallback is used."))
    }
    fn delete(&self) -> Result<()> {
        match entry()?.delete_credential() {
            Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
            Err(_) => bail!(
                "The operating-system credential store could not remove the SPUDZWARE session"
            ),
        }
    }
}
fn credential_timeout() -> Duration {
    if cfg!(test) {
        Duration::from_millis(100)
    } else {
        Duration::from_secs(10)
    }
}
pub struct ServiceApi {
    storage: Arc<dyn CredentialStore>,
    #[cfg(test)]
    test_origin: Option<Url>,
    client: reqwest::Client,
    pub(crate) links: crate::service_flow::Flow<crate::spudzware_link::Pending>,
    pub(crate) resets: crate::service_flow::Flow<crate::password_recovery::Pending>,
    credential_gate: Arc<tokio::sync::Mutex<()>>,
}
fn entry() -> Result<keyring::Entry> {
    keyring::Entry::new("net.spudzware.launcher", CREDENTIAL)
        .context("The operating-system credential store is unavailable")
}
pub fn api_url(path: &str) -> Result<Url> {
    ensure!(
        path.starts_with("/api/") && !path.contains(['\\', '#']),
        "Invalid SPUDZWARE API path"
    );
    let url = Url::parse(&format!("{API_ORIGIN}{path}"))?;
    validate_api_url(url.as_str())?;
    Ok(url)
}
pub fn validate_api_url(value: &str) -> Result<Url> {
    let url = Url::parse(value).context("Invalid SPUDZWARE URL")?;
    ensure!(
        url.scheme() == "https"
            && url.host_str() == Some("api.spudzware.net")
            && url.port_or_known_default() == Some(443)
            && url.username().is_empty()
            && url.password().is_none()
            && url.fragment().is_none()
            && url.path().starts_with("/api/"),
        "SPUDZWARE requires its trusted HTTPS API origin"
    );
    Ok(url)
}
pub fn tunnel_url(base: &str, token: &str, protocol: u32) -> Result<Url> {
    validate_token(token)?;
    let mut url = validate_tunnel_url(base, protocol)?;
    url.set_query(None);
    url.query_pairs_mut().append_pair("token", token);
    Ok(url)
}
pub fn validate_tunnel_url(base: &str, protocol: u32) -> Result<Url> {
    ensure!(
        protocol == PROTOCOL_VERSION,
        "Unsupported SPUDZWARE tunnel protocol version"
    );
    let url = Url::parse(base).context("ServerPC returned an invalid tunnel URL")?;
    ensure!(
        url.scheme() == "wss"
            && url.host_str() == Some("api.spudzware.net")
            && url.port_or_known_default() == Some(443)
            && url.username().is_empty()
            && url.password().is_none()
            && url.fragment().is_none()
            && url.path().starts_with("/api/launcher/local-host/")
            && !url.path().ends_with('/'),
        "ServerPC returned an untrusted tunnel URL"
    );
    ensure!(
        url.query_pairs().all(|(key, _)| key == "token"),
        "Unexpected tunnel URL parameters"
    );
    Ok(url)
}
fn validate_token(token: &str) -> Result<()> {
    ensure!(
        (16..=8192).contains(&token.len()) && token.bytes().all(|b| b.is_ascii_graphic()),
        "ServerPC returned an invalid service credential"
    );
    Ok(())
}
impl ServiceApi {
    pub fn new() -> Result<Arc<Self>> {
        Ok(Arc::new(Self {
            storage: Arc::new(NativeStore),
            #[cfg(test)]
            test_origin: None,
            links: Default::default(),
            resets: Default::default(),
            credential_gate: Arc::new(tokio::sync::Mutex::new(())),
            client: reqwest::Client::builder()
                .user_agent(concat!(
                    "SPUDZWARE-Launcher/",
                    env!("CARGO_PKG_VERSION"),
                    " (https://spudzware.net)"
                ))
                .https_only(true)
                .redirect(reqwest::redirect::Policy::none())
                .connect_timeout(Duration::from_secs(10))
                .read_timeout(Duration::from_secs(20))
                .timeout(Duration::from_secs(30))
                .build()?,
        }))
    }
    fn endpoint(&self, path: &str) -> Result<Url> {
        #[cfg(test)]
        if let Some(origin) = &self.test_origin {
            api_url(path)?;
            return Ok(origin.join(path)?);
        }
        api_url(path)
    }
    async fn saved(&self) -> Result<Option<SavedCredential>> {
        let gate = tokio::time::timeout(
            credential_timeout(),
            self.credential_gate.clone().lock_owned(),
        )
        .await
        .context("The credential store is busy. Try again later")?;
        let store = self.storage.clone();
        tokio::time::timeout(
            credential_timeout(),
            tasks::blocking(move || -> Result<Option<SavedCredential>> {
                let _gate = gate;
                let Some(text) = store.get()? else {
                    return Ok(None);
                };
                let text = Zeroizing::new(text);
                let credential: SavedCredential = serde_json::from_str(&text).map_err(|_| {
                    anyhow::anyhow!(
                    "The SPUDZWARE credential entry is damaged. Disconnect it and sign in again"
                )
                })?;
                validate_token(&credential.token)?;
                Ok(Some(credential))
            }),
        )
        .await
        .context("The operating-system credential store did not respond in time")??
    }
    pub async fn status(&self) -> AccountStatus {
        match self.saved().await {
            Ok(Some(c)) => {
                // A keyring entry is a saved identity, not proof the server still
                // accepts its session. Never erase it on a transient outage.
                let mut account = c.account.clone();
                let checked = self.check_session(&c).await;
                // A completed sign-in/disconnect takes precedence over an older
                // in-flight check. Do not paint the previous account over it.
                match self.saved().await {
                    Ok(None) => return AccountStatus::default(),
                    Ok(Some(latest)) if latest.token != c.token => return latest.account.clone(),
                    _ => {}
                }
                match checked {
                    Ok(true) => { account.connected = true; account.message = None; }
                    Ok(false) => {
                        account.connected = false;
                        account.message = Some("Your saved SPUDZWARE session is no longer accepted. Reconnect your account; local servers and worlds are unchanged.".into());
                    }
                    Err(_) => {
                        account.message = Some("Could not check your SPUDZWARE session. Your saved sign-in is retained; check your connection and retry.".into());
                    }
                }
                account
            },
            Ok(None) => AccountStatus::default(),
            Err(e) => AccountStatus {
                message: Some(redact(&e.to_string(), &[])),
                ..Default::default()
            },
        }
    }
    /// Local identity only; never use this as authorization. Hosted requests
    /// still send the saved bearer credential for the server to validate.
    pub(crate) async fn saved_status(&self) -> AccountStatus {
        self.saved().await.ok().flatten().map(|c| c.account.clone()).unwrap_or_default()
    }
    async fn check_session(&self, saved: &SavedCredential) -> Result<bool> {
        #[derive(Deserialize)]
        struct User { id: String }
        #[derive(Deserialize)]
        struct Session { authenticated: bool, user: Option<User> }
        let response = self.client.get(self.endpoint("/api/auth/me")?)
            .bearer_auth(&saved.token).timeout(Duration::from_secs(8)).send().await.map_err(network_error)?;
        if response.status() == StatusCode::UNAUTHORIZED { return Ok(false); }
        let value: Session = read_response(response, &[saved.token.clone()]).await?;
        Ok(value.authenticated && value.user.as_ref().map(|u| u.id.as_str()) == saved.account.id.as_deref())
    }
    pub async fn login(&self, email: &str, password: &str) -> Result<AccountStatus> {
        ensure!(
            email.len() <= 254 && email.contains('@') && !email.chars().any(char::is_control),
            "Enter your SPUDZWARE email address"
        );
        ensure!(
            !password.is_empty() && password.len() <= 1024,
            "Enter your SPUDZWARE password"
        );
        let password = Zeroizing::new(password.to_owned());
        #[derive(Deserialize)]
        struct User {
            id: String,
            #[serde(rename = "displayName")]
            display_name: Option<String>,
            name: Option<String>,
            username: Option<String>,
        }
        #[derive(Deserialize)]
        struct Reply {
            token: String,
            user: User,
        }
        impl Drop for Reply {
            fn drop(&mut self) {
                self.token.zeroize();
            }
        }
        let mut value: Reply = self
            .auth_post(
                "/api/auth/login",
                &json!({"email":email.trim(),"password":password.as_str()}),
            )
            .await?;
        let token = Zeroizing::new(std::mem::take(&mut value.token));
        validate_token(&token)?;
        let id = &value.user.id;
        ensure!(
            !id.is_empty() && id.len() <= 128 && !id.chars().any(char::is_control),
            "Invalid SPUDZWARE account identity"
        );
        let name = value
            .user
            .display_name
            .as_deref()
            .or(value.user.name.as_deref())
            .or(value.user.username.as_deref())
            .unwrap_or(email);
        ensure!(
            !name.chars().any(char::is_control),
            "Invalid SPUDZWARE account name"
        );
        let account = AccountStatus {
            connected: true,
            id: Some(id.clone()),
            name: Some(name.chars().take(128).collect()),
            email: Some(email.trim().into()),
            device_name: Some("Gaming PC".into()),
            message: None,
        };
        self.save_session::<()>(token, account.clone(), None)
            .await?;
        Ok(account)
    }
    pub(crate) async fn auth_post<T: DeserializeOwned, B: Serialize + Sync>(
        &self,
        path: &str,
        body: &B,
    ) -> Result<T> {
        let encoded = Zeroizing::new(serde_json::to_string(body)?);
        let response = self
            .client
            .post(self.endpoint(path)?)
            .header(reqwest::header::CONTENT_TYPE, "application/json")
            .body(encoded.as_bytes().to_vec())
            .send()
            .await
            .map_err(network_error)?;
        if !response.status().is_success() {
            return Err(ServiceError {
                status: response.status().as_u16(),
                message:
                    "The account service could not complete this request. Retry from its page."
                        .into(),
            }
            .into());
        }
        read_response(response, &[])
            .await
            .map_err(|_| anyhow::anyhow!("The account service returned an invalid response"))
    }
    pub(crate) async fn save_session<T: Send + 'static>(
        &self,
        token: Zeroizing<String>,
        account: AccountStatus,
        attempt: Option<Arc<crate::service_flow::Attempt<T>>>,
    ) -> Result<()> {
        validate_token(&token)?;
        let gate = tokio::time::timeout(
            credential_timeout(),
            self.credential_gate.clone().lock_owned(),
        )
        .await
        .context("Credential store is busy. Try again later")?;
        let encoded = Zeroizing::new(serde_json::to_string(
            &json!({"token":token.as_str(),"account":account}),
        )?);
        let cancelled = Arc::new(std::sync::atomic::AtomicBool::new(false));
        let worker_cancelled = cancelled.clone();
        let limit = std::time::Instant::now() + credential_timeout();
        let worker = attempt.clone();
        let store = self.storage.clone();
        let result = tokio::time::timeout(
            credential_timeout(),
            tasks::blocking(move || -> Result<()> {
                let _gate = gate;
                if let Some(a) = &worker {
                    a.check()?;
                }
                ensure!(
                    !worker_cancelled.load(std::sync::atomic::Ordering::SeqCst)
                        && std::time::Instant::now() < limit,
                    "Credential save expired"
                );
                store.set(&encoded)?;
                if worker_cancelled.load(std::sync::atomic::Ordering::SeqCst)
                    || std::time::Instant::now() >= limit
                    || worker.as_ref().map(|a| a.check().is_err()).unwrap_or(false)
                {
                    let _ = store.delete();
                    anyhow::bail!("Account attempt stopped before session storage completed");
                }
                Ok(())
            }),
        )
        .await;
        match result {
            Ok(r) => r?,
            Err(_) => {
                cancelled.store(true, std::sync::atomic::Ordering::SeqCst);
                if let Some(a) = attempt {
                    a.cancel();
                }
                anyhow::bail!("The operating-system credential store did not respond in time. No plaintext fallback is used.")
            }
        }
    }
    pub async fn disconnect(&self) -> Result<()> {
        let gate = tokio::time::timeout(
            credential_timeout(),
            self.credential_gate.clone().lock_owned(),
        )
        .await
        .context("The credential store is busy. Try again later")?;
        let store = self.storage.clone();
        tokio::time::timeout(
            credential_timeout(),
            tasks::blocking(move || {
                let _gate = gate;
                store.delete()
            }),
        )
        .await
        .context("The operating-system credential store did not respond in time")??
    }
    pub async fn request<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &str,
        body: Option<Value>,
    ) -> Result<T> {
        Ok(self.request_owned(method, path, body).await?.0)
    }
    pub async fn request_owned<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &str,
        body: Option<Value>,
    ) -> Result<(T, String)> {
        let saved = self
            .saved()
            .await?
            .context("Connect your SPUDZWARE account to use Local Hosting")?;
        let account = saved
            .account
            .id
            .clone()
            .context("Saved service account identity is missing")?;
        let token = Zeroizing::new(saved.token.clone());
        let mut request = self
            .client
            .request(method, self.endpoint(path)?)
            .bearer_auth(token.as_str());
        if let Some(body) = body {
            request = request.json(&body);
        }
        // Never automatically retry account, create, delete, action, or agent-token requests.
        let response = request.send().await.map_err(network_error)?;
        if response.status() == StatusCode::NOT_IMPLEMENTED && path.starts_with("/api/launcher/local-host/") {
            return Err(ServiceError {
                status: 501,
                message: "The ServerPC gateway does not support this hosting operation. The gateway needs updating; your local world and server files have not been removed.".into(),
            }.into());
        }
        Ok((
            read_response(response, &[token.to_string()]).await?,
            account,
        ))
    }
    pub async fn public_release<T: DeserializeOwned>(
        &self,
        path: &str,
    ) -> Result<(Option<T>, bool)> {
        let response = self
            .client
            .get(self.endpoint(path)?)
            .send()
            .await
            .map_err(network_error)?;
        if response.status() == StatusCode::NOT_FOUND {
            return Ok((None, true));
        }
        if response.status() == StatusCode::NO_CONTENT {
            return Ok((None, false));
        }
        Ok((Some(read_response(response, &[]).await?), false))
    }
    #[cfg(test)]
    pub(crate) fn release_fixture(origin: Url) -> Self {
        Self {
            storage: Arc::new(NativeStore),
            test_origin: Some(origin),
            client: reqwest::Client::builder()
                .no_proxy()
                .timeout(Duration::from_millis(200))
                .build()
                .unwrap(),
            links: Default::default(),
            resets: Default::default(),
            credential_gate: Arc::new(tokio::sync::Mutex::new(())),
        }
    }
    pub async fn public<T: DeserializeOwned>(&self, path: &str) -> Result<Option<T>> {
        let response = self
            .client
            .get(self.endpoint(path)?)
            .send()
            .await
            .map_err(network_error)?;
        if response.status() == StatusCode::NO_CONTENT {
            return Ok(None);
        }
        Ok(Some(read_response(response, &[]).await?))
    }
}
fn network_error(error: reqwest::Error) -> anyhow::Error {
    if error.is_timeout() {
        anyhow::anyhow!(
            "SPUDZWARE did not respond in time. Try again when your connection is available."
        )
    } else {
        anyhow::anyhow!(
            "Could not securely connect to SPUDZWARE. Check your connection and try again."
        )
    }
}
async fn read_response<T: DeserializeOwned>(
    response: reqwest::Response,
    secrets: &[String],
) -> Result<T> {
    let status = response.status();
    ensure!(
        response.content_length().unwrap_or(0) <= MAX_RESPONSE as u64,
        "SPUDZWARE response exceeds the size limit"
    );
    let mut bytes = Zeroizing::new(Vec::new());
    let mut stream = response.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let chunk = chunk.map_err(network_error)?;
        ensure!(
            bytes.len() + chunk.len() <= MAX_RESPONSE,
            "SPUDZWARE response exceeds the size limit"
        );
        bytes.extend_from_slice(&chunk);
    }
    if !status.is_success() {
        let body: Value = serde_json::from_slice(&bytes).unwrap_or(Value::Null);
        let message = body["error"]
            .as_str()
            .or(body["message"].as_str())
            .unwrap_or("The service is temporarily unavailable");
        let message: String = redact(message, secrets)
            .chars()
            .filter(|c| !c.is_control())
            .take(500)
            .collect();
        return Err(ServiceError {
            status: status.as_u16(),
            message,
        }
        .into());
    }
    serde_json::from_slice(&bytes).context("SPUDZWARE returned an invalid response")
}

#[cfg(test)]
mod service_tests {
    use super::*;
    use crate::diagnostics::MutexExt;
    use std::sync::Mutex;
    #[derive(Default)]
    struct MemoryStore {
        value: Mutex<Option<String>>,
        fail: bool,
        delay: u64,
    }
    impl CredentialStore for MemoryStore {
        fn get(&self) -> Result<Option<String>> {
            Ok(self.value.recover().clone())
        }
        fn set(&self, text: &str) -> Result<()> {
            if self.delay > 0 {
                std::thread::sleep(Duration::from_millis(self.delay));
            }
            ensure!(!self.fail, "Fixture credential store rejected save");
            *self.value.recover() = Some(text.into());
            Ok(())
        }
        fn delete(&self) -> Result<()> {
            self.value.recover().take();
            Ok(())
        }
    }
    async fn fixture(
        replies: Vec<(u16, Value, u64)>,
        storage: Arc<MemoryStore>,
    ) -> (Arc<ServiceApi>, tokio::task::JoinHandle<Vec<Value>>) {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let origin = Url::parse(&format!("http://{}/", listener.local_addr().unwrap())).unwrap();
        let server = tokio::spawn(async move {
            let mut requests = Vec::new();
            for (status, body, delay) in replies {
                let (mut socket, _) =
                    tokio::time::timeout(Duration::from_secs(3), listener.accept())
                        .await
                        .unwrap()
                        .unwrap();
                let mut bytes = Vec::new();
                let split = loop {
                    let mut b = [0; 1024];
                    let n = socket.read(&mut b).await.unwrap();
                    assert!(n > 0 && bytes.len() < 65536);
                    bytes.extend_from_slice(&b[..n]);
                    if let Some(p) = bytes.windows(4).position(|b| b == b"\r\n\r\n") {
                        break p + 4;
                    }
                };
                let headers = String::from_utf8_lossy(&bytes[..split]);
                let length = headers
                    .lines()
                    .find_map(|l| {
                        l.to_ascii_lowercase()
                            .strip_prefix("content-length:")
                            .and_then(|s| s.trim().parse::<usize>().ok())
                    })
                    .unwrap_or(0);
                let path = headers
                    .lines()
                    .next()
                    .unwrap()
                    .split_whitespace()
                    .nth(1)
                    .unwrap()
                    .to_string();
                let authorized = headers.lines().any(|line| line.to_ascii_lowercase().starts_with("authorization: bearer "));
                while bytes.len() < split + length {
                    let mut b = [0; 1024];
                    let n = socket.read(&mut b).await.unwrap();
                    assert!(n > 0);
                    bytes.extend_from_slice(&b[..n]);
                }
                let data: Value =
                    serde_json::from_slice(&bytes[split..split + length]).unwrap_or(Value::Null);
                requests.push(json!({"path":path,"body":data,"authorized":authorized}));
                tokio::time::sleep(Duration::from_millis(delay)).await;
                let body = serde_json::to_vec(&body).unwrap();
                let head=format!("HTTP/1.1 {status} Fixture\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",body.len());
                let _ = socket.write_all(head.as_bytes()).await;
                let _ = socket.write_all(&body).await;
            }
            requests
        });
        let api = Arc::new(ServiceApi {
            storage,
            test_origin: Some(origin),
            client: reqwest::Client::builder()
                .no_proxy()
                .redirect(reqwest::redirect::Policy::none())
                .timeout(Duration::from_secs(2))
                .build()
                .unwrap(),
            links: Default::default(),
            resets: Default::default(),
            credential_gate: Arc::new(tokio::sync::Mutex::new(())),
        });
        (api, server)
    }
    fn start() -> Value {
        json!({"ok":true,"linkId":"fixture-link-secret-00000000000000000001","code":"SPUD-ABCD-EFGH","verificationUrl":"https://spudzware.net/link","expiresInSeconds":600})
    }
    fn approved() -> Value {
        json!({"status":"approved","sessionToken":"fixture-session-token-0000000001","account":{"id":"player","email":"player@example.test","displayName":"Player"}})
    }
    #[tokio::test]
    async fn approval_saves_only_in_credential_store_and_never_serializes_secrets() {
        let store = Arc::new(MemoryStore::default());
        let (api, server) =
            fixture(vec![(200, start(), 0), (200, approved(), 0), (200, json!({"authenticated":true,"user":{"id":"player"}}), 0)], store.clone()).await;
        let id = uuid::Uuid::new_v4().to_string();
        let visible =
            serde_json::to_string(&api.link_start(&id, "fixture-device").await.unwrap()).unwrap();
        assert!(!visible.contains("linkId") && !visible.contains("fixture-link-secret"));
        let visible = serde_json::to_string(&api.link_poll(&id).await.unwrap()).unwrap();
        assert!(!visible.contains("fixture-session-token"));
        assert!(api.status().await.connected);
        assert!(api.link_poll(&id).await.is_err());
        let calls = server.await.unwrap();
        assert_eq!(
            calls[1]["body"]["linkId"],
            "fixture-link-secret-00000000000000000001"
        );
        api.disconnect().await.unwrap();
        assert!(!api.status().await.connected);
    }
    #[tokio::test]
    async fn failed_credential_save_cannot_connect_account() {
        let store = Arc::new(MemoryStore {
            fail: true,
            ..Default::default()
        });
        let (api, server) = fixture(vec![(200, start(), 0), (200, approved(), 0)], store).await;
        let id = uuid::Uuid::new_v4().to_string();
        api.link_start(&id, "device").await.unwrap();
        assert!(api.link_poll(&id).await.is_err());
        assert!(!api.status().await.connected);
        assert!(api.link_poll(&id).await.is_err());
        server.await.unwrap();
    }
    #[tokio::test]
    async fn late_native_save_is_removed_after_timeout() {
        let store = Arc::new(MemoryStore {
            delay: 200,
            ..Default::default()
        });
        let (api, server) = fixture(vec![], store.clone()).await;
        assert!(api
            .save_session::<()>(
                Zeroizing::new("fixture-session-token-0000000001".into()),
                AccountStatus {
                    connected: true,
                    ..Default::default()
                },
                None
            )
            .await
            .is_err());
        tokio::time::sleep(Duration::from_millis(150)).await;
        assert!(store.value.recover().is_none());
        server.await.unwrap();
    }
    #[tokio::test]
    async fn cancelled_start_cannot_restore_pending_secret() {
        let store = Arc::new(MemoryStore::default());
        let (api, server) = fixture(vec![(200, start(), 200)], store).await;
        let id = uuid::Uuid::new_v4().to_string();
        let a = api.clone();
        let key = id.clone();
        let work = tokio::spawn(async move { a.link_start(&key, "device").await });
        tokio::time::sleep(Duration::from_millis(30)).await;
        api.link_cancel(&id).unwrap();
        assert!(work.await.unwrap().is_err());
        assert!(api.link_poll(&id).await.is_err());
        server.await.unwrap();
    }
    #[tokio::test]
    async fn recovery_grant_is_memory_only_single_use_and_requires_confirmation() {
        let store = Arc::new(MemoryStore::default());
        let(api,server)=fixture(vec![(200,json!({"enabled":true,"codeLength":6,"minPasswordLength":8,"maxPasswordLength":128}),0),(200,json!({"ok":true,"expiresInSeconds":600}),0),(200,json!({"ok":true,"expiresInSeconds":300,"resetToken":"fixture-reset-grant-0000001"}),0),(200,json!({"ok":true}),0)],store.clone()).await;
        let id = uuid::Uuid::new_v4().to_string();
        api.reset_start(&id, "player@example.test").await.unwrap();
        assert!(api.reset_verify(&id, "12345").await.is_err());
        let value = serde_json::to_string(&api.reset_verify(&id, "123456").await.unwrap()).unwrap();
        assert!(!value.contains("resetToken") && !value.contains("fixture-reset"));
        assert!(api
            .reset_password(&id, "new-test-password", "different")
            .await
            .is_err());
        api.reset_password(&id, "new-test-password", "new-test-password")
            .await
            .unwrap();
        assert!(api
            .reset_password(&id, "another-password", "another-password")
            .await
            .is_err());
        assert!(store.value.recover().is_none());
        let calls = server.await.unwrap();
        assert_eq!(calls[3]["body"]["newPassword"], "new-test-password");
        assert_eq!(
            calls[3]["body"]["resetToken"],
            "fixture-reset-grant-0000001"
        );
        assert!(calls.iter().all(|c| !c.to_string().contains("google")));
    }
    #[tokio::test]
    async fn service_error_does_not_echo_response_secrets() {
        let store = Arc::new(MemoryStore::default());
        let (api, server) = fixture(
            vec![(
                401,
                json!({"error":"password=secret-test-password resetToken=secret-reset-grant"}),
                0,
            )],
            store,
        )
        .await;
        let err = api
            .login("player@example.test", "secret-test-password")
            .await
            .err()
            .unwrap()
            .to_string();
        assert!(!err.contains("secret-test"));
        assert!(!err.contains("secret-reset"));
        server.await.unwrap();
    }
    async fn saved_fixture(replies: Vec<(u16, Value, u64)>) -> (Arc<ServiceApi>, Arc<MemoryStore>, tokio::task::JoinHandle<Vec<Value>>) {
        let store = Arc::new(MemoryStore::default());
        let (api, server) = fixture(replies, store.clone()).await;
        api.save_session::<()>(Zeroizing::new("fixture-session-token-0000000001".into()), AccountStatus {
            connected: true, id: Some("player".into()), name: Some("Player".into()), ..Default::default()
        }, None).await.unwrap();
        (api, store, server)
    }
    #[tokio::test]
    async fn saved_identity_is_not_a_valid_session() {
        for (status, body) in [(200, json!({"authenticated":false,"user":null})), (401, json!({"error":"Please log in first."})), (200, json!({"authenticated":true,"user":{"id":"different-player"}}))] {
            let (api, store, server) = saved_fixture(vec![(status, body, 0)]).await;
            let before = store.value.recover().clone();
            let account = api.status().await;
            assert!(!account.connected);
            assert_eq!(account.id.as_deref(), Some("player"));
            assert!(account.message.unwrap().contains("Reconnect"));
            assert_eq!(*store.value.recover(), before);
            let calls = server.await.unwrap();
            assert_eq!(calls.len(), 1);
            assert_eq!(calls[0]["path"], "/api/auth/me");
            assert_eq!(calls[0]["authorized"], true);
        }
    }
    #[tokio::test]
    async fn outage_or_malformed_reply_never_erases_saved_sign_in() {
        for (status, body) in [(503, json!({"error":"temporarily unavailable"})), (200, json!({"unexpected":true}))] {
            let (api, store, server) = saved_fixture(vec![(status, body, 0)]).await;
            let before = store.value.recover().clone();
            let account = api.status().await;
            assert!(account.connected);
            assert!(account.message.unwrap().contains("retained"));
            assert_eq!(*store.value.recover(), before);
            server.await.unwrap();
        }
    }
    #[tokio::test]
    async fn gateway_delete_failure_is_actionable_and_never_retried() {
        let (api, store, server) = saved_fixture(vec![(501, json!({"error":"unsupported method"}), 0)]).await;
        let before = store.value.recover().clone();
        let err = api.request::<Value>(Method::DELETE, "/api/launcher/local-host/servers/test", None).await.unwrap_err();
        assert!(err.to_string().contains("gateway needs updating"));
        assert_eq!(*store.value.recover(), before);
        assert_eq!(server.await.unwrap().len(), 1);
    }
    #[tokio::test]
    async fn connection_failure_retains_the_saved_session() {
        let (api, store, server) = saved_fixture(vec![]).await;
        server.await.unwrap(); // Close the listener; simulate an unavailable service.
        let before = store.value.recover().clone();
        let account = api.status().await;
        assert!(account.connected);
        assert!(account.message.unwrap().contains("retained"));
        assert_eq!(*store.value.recover(), before);
    }
    #[tokio::test]
    async fn old_status_reply_cannot_reconnect_after_user_disconnects() {
        let (api, store, server) = saved_fixture(vec![(200, json!({"authenticated":true,"user":{"id":"player"}}), 200)]).await;
        let worker = api.clone();
        let pending = tokio::spawn(async move { worker.status().await });
        tokio::time::sleep(Duration::from_millis(30)).await;
        api.disconnect().await.unwrap();
        assert!(!pending.await.unwrap().connected);
        assert!(store.value.recover().is_none());
        server.await.unwrap();
    }
}
