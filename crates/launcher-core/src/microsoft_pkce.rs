//! System-browser OAuth for a public desktop client. Temporary secrets never leave Rust.
use crate::{
    auth::{auth_client, auth_response, cancellation, LoginGuard, OAuthTokens, Tokens},
    microsoft_config::{MicrosoftConfig, CALLBACK_PATH, SCOPE},
    model::{Account, MicrosoftAuthMethod},
    tasks, Launcher,
};
use anyhow::{bail, ensure, Context, Result};
use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
use reqwest::Url;
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::{net::Ipv4Addr, time::Duration};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::{TcpListener, TcpStream},
    sync::watch,
};
use zeroize::Zeroizing;

const SIGN_IN_TIMEOUT: Duration = Duration::from_secs(600);
const CALLBACK_TIMEOUT: Duration = Duration::from_secs(300);
const MAX_REQUEST: usize = 16 * 1024;

struct Pkce {
    verifier: Zeroizing<String>,
    state: Zeroizing<String>,
}
fn random_secret() -> Zeroizing<String> {
    // UUID v4 obtains its randomness from the OS CSPRNG. Two independent UUIDs
    // provide 244 random bits; hexadecimal is in RFC 7636's unreserved alphabet.
    let mut bytes = Zeroizing::new(Vec::with_capacity(32));
    bytes.extend_from_slice(uuid::Uuid::new_v4().as_bytes());
    bytes.extend_from_slice(uuid::Uuid::new_v4().as_bytes());
    Zeroizing::new(hex::encode(&bytes))
}
impl Pkce {
    fn new() -> Self {
        Self {
            verifier: random_secret(),
            state: random_secret(),
        }
    }
}
pub fn pkce_challenge(verifier: &str) -> String {
    URL_SAFE_NO_PAD.encode(Sha256::digest(verifier.as_bytes()))
}
pub fn verify_state(expected: &str, received: &str) -> Result<()> {
    ensure!(
        !expected.is_empty() && expected.len() == received.len(),
        "Invalid Microsoft OAuth state"
    );
    let difference = expected
        .bytes()
        .zip(received.bytes())
        .fold(0u8, |v, (a, b)| v | (a ^ b));
    ensure!(difference == 0, "Invalid Microsoft OAuth state");
    Ok(())
}
enum Callback {
    Code(Zeroizing<String>),
    Declined,
}
fn parse_callback(request: &str, port: u16, state: &str) -> Result<Callback> {
    let mut lines = request.split("\r\n");
    let first: Vec<_> = lines
        .next()
        .context("Missing OAuth callback request")?
        .split_whitespace()
        .collect();
    ensure!(
        first.len() == 3 && first[0] == "GET" && ["HTTP/1.0", "HTTP/1.1"].contains(&first[2]),
        "Invalid OAuth callback method"
    );
    ensure!(
        first[1].split('?').next() == Some(CALLBACK_PATH) && !first[1].contains('#'),
        "Invalid OAuth callback path"
    );
    let host: Vec<_> = lines
        .filter_map(|line| line.split_once(':'))
        .filter(|(key, _)| key.eq_ignore_ascii_case("host"))
        .map(|(_, value)| value.trim())
        .collect();
    ensure!(
        host.len() == 1 && host[0] == format!("localhost:{port}"),
        "Invalid OAuth callback host"
    );
    let url = Url::parse(&format!("http://localhost:{port}{}", first[1]))
        .context("Invalid OAuth callback URL")?;
    let mut received_state = None;
    let mut code = None;
    let mut error = None;
    for (key, value) in url.query_pairs() {
        match key.as_ref() {
            "state" => {
                ensure!(received_state.is_none(), "Duplicate OAuth state");
                received_state = Some(Zeroizing::new(value.into_owned()));
            }
            "code" => {
                ensure!(code.is_none(), "Duplicate OAuth code");
                code = Some(Zeroizing::new(value.into_owned()));
            }
            "error" => {
                ensure!(error.is_none(), "Duplicate OAuth error");
                error = Some(value.into_owned());
            }
            _ => {} // Provider metadata is never echoed into HTML, errors or logs.
        }
    }
    verify_state(
        state,
        received_state
            .as_deref()
            .map(|s| s.as_str())
            .context("Missing Microsoft OAuth state")?,
    )?;
    ensure!(
        code.is_none() || error.is_none(),
        "Ambiguous OAuth callback"
    );
    if error.is_some() {
        return Ok(Callback::Declined);
    }
    let code = code.context("Missing Microsoft authorization code")?;
    ensure!(
        !code.is_empty() && code.len() <= 8192 && !code.chars().any(char::is_control),
        "Invalid Microsoft authorization code"
    );
    Ok(Callback::Code(code))
}
async fn read_request(socket: &mut TcpStream) -> Result<Zeroizing<String>> {
    let mut bytes = Zeroizing::new(Vec::new());
    let mut buffer = [0u8; 2048];
    loop {
        let n = socket.read(&mut buffer).await?;
        ensure!(n > 0, "OAuth callback connection closed");
        ensure!(
            bytes.len() + n <= MAX_REQUEST,
            "OAuth callback exceeds the request limit"
        );
        bytes.extend_from_slice(&buffer[..n]);
        if bytes.windows(4).any(|v| v == b"\r\n\r\n") {
            break;
        }
    }
    Ok(Zeroizing::new(
        String::from_utf8(bytes.to_vec()).context("OAuth callback must be UTF-8")?,
    ))
}
async fn reply(socket: &mut TcpStream, accepted: bool) {
    let body = if accepted {
        "<!doctype html><html><meta charset=utf-8><meta name=referrer content=no-referrer><title>SPUDZWARE sign-in</title><body style=\"background:#101014;color:#f4f2ff;font:18px system-ui;padding:48px\"><h1>Return to SPUDZWARE</h1><p>Your sign-in response was received. The launcher is checking your Minecraft account. You can close this tab.</p></body></html>"
    } else {
        "Invalid sign-in response. Continue using the Microsoft sign-in tab."
    };
    let status = if accepted {
        "200 OK"
    } else {
        "400 Bad Request"
    };
    let response = format!("HTTP/1.1 {status}\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\nContent-Length: {}\r\n\r\n{body}", body.len());
    let _ = tokio::time::timeout(
        Duration::from_secs(2),
        socket.write_all(response.as_bytes()),
    )
    .await;
}
async fn wait_callback(
    listener: TcpListener,
    state: &str,
    deadline: Duration,
    mut cancel: watch::Receiver<bool>,
) -> Result<Zeroizing<String>> {
    let port = listener.local_addr()?.port();
    let waiting = async {
        loop {
            let (mut socket, peer) = listener
                .accept()
                .await
                .context("Microsoft callback listener failed")?;
            if !peer.ip().is_loopback() {
                continue;
            }
            let parsed =
                match tokio::time::timeout(Duration::from_secs(3), read_request(&mut socket)).await
                {
                    Ok(Ok(request)) => parse_callback(&request, port, state),
                    _ => Err(anyhow::anyhow!("Invalid Microsoft callback request")),
                };
            match parsed {
                Ok(Callback::Code(code)) => {
                    reply(&mut socket, true).await;
                    return Ok(code);
                }
                Ok(Callback::Declined) => {
                    reply(&mut socket, true).await;
                    bail!("Microsoft sign-in was declined. Try again or use Device Code Instead.");
                }
                Err(_) => {
                    reply(&mut socket, false).await;
                } // A stray localhost request must not cancel the real login.
            }
        }
    };
    tokio::select! {
        result = tokio::time::timeout(deadline, waiting) => result.context("Microsoft sign-in timed out. Try again or use Device Code Instead.")?,
        _ = cancellation(&mut cancel) => Err(anyhow::anyhow!("Microsoft sign-in cancelled")),
    }
    // Both the listener and the currently accepted socket are owned by this
    // future. Cancellation/timeout drops them; no detached listener task exists.
}
async fn open_system_browser(url: &Url) -> Result<()> {
    // Own the OS opener helper so a stalled helper is reaped on cancellation.
    for helper in open::commands(url.as_str()) {
        let mut command = tokio::process::Command::from(helper);
        command
            .kill_on_drop(true)
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null());
        #[cfg(windows)]
        command.creation_flags(0x08000000);
        if let Ok(Ok(status)) =
            tokio::time::timeout(Duration::from_secs(10), command.status()).await
        {
            if status.success() {
                return Ok(());
            }
        }
    }
    bail!("Could not open your default browser. Try Device Code Instead.")
}
impl Launcher {
    pub async fn auth_browser_login(&self, attempt: Option<&str>) -> Result<Value> {
        ensure!(!cfg!(target_os = "android"), "Android browser sign-in requires its native MSAL adapter and registered msauth callback. The desktop localhost adapter is unavailable on Android and Quest.");
        let login = self.begin_microsoft_login(attempt)?;
        let mut cancel = login.cancel.clone();
        let task = tasks::current();
        let task_cancel = async {
            if let Some(task) = task {
                let signal = task.notify.notified();
                tokio::pin!(signal);
                signal.as_mut().enable();
                task.check()?;
                signal.await;
            } else {
                std::future::pending::<()>().await;
            }
            Err::<(Account, Tokens), anyhow::Error>(anyhow::anyhow!("Microsoft sign-in cancelled"))
        };
        let result = tokio::select! {
            result = tokio::time::timeout(SIGN_IN_TIMEOUT, self.browser_login_inner(&login)) => result.context("Microsoft sign-in timed out. Try again.")?,
            _ = cancellation(&mut cancel) => Err(anyhow::anyhow!("Microsoft sign-in cancelled")),
            result = task_cancel => result,
        };
        let (account, tokens) = result.map_err(|e| {
            self.auth_stage_fail();
            e
        })?;
        self.save_microsoft_identity(account, tokens, &login).await
    }
    async fn browser_login_inner(&self, login: &LoginGuard<'_>) -> Result<(Account, Tokens)> {
        tasks::stage("Checking the Microsoft Application ID")?;
        let config = MicrosoftConfig::resolve(&self.store.settings()?)?;
        login.check()?;
        tasks::stage("Preparing a secure localhost callback")?;
        let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0))
            .await
            .context("Could not open the localhost sign-in callback. Try Device Code Instead.")?;
        let redirect = config.loopback_redirect(listener.local_addr()?.port());
        let pkce = Pkce::new();
        let challenge = pkce_challenge(&pkce.verifier);
        let mut authorize = Url::parse(&config.endpoint("authorize"))?;
        authorize.query_pairs_mut().extend_pairs([
            ("client_id", config.client_id.as_str()),
            ("response_type", "code"),
            ("redirect_uri", redirect.as_str()),
            ("response_mode", "query"),
            ("scope", SCOPE),
            ("code_challenge", challenge.as_str()),
            ("code_challenge_method", "S256"),
            ("state", pkce.state.as_str()),
            ("prompt", "select_account"),
        ]);
        tasks::stage("Opening Microsoft in your default browser")?;
        tokio::time::timeout(Duration::from_secs(30), open_system_browser(&authorize))
            .await
            .context("Opening the browser timed out. Try Device Code Instead.")??;
        tasks::stage("Waiting for Microsoft sign-in in your browser")?;
        let code = wait_callback(
            listener,
            &pkce.state,
            CALLBACK_TIMEOUT,
            login.cancel.clone(),
        )
        .await?;
        login.check()?;
        tasks::stage("Validating the callback and exchanging the PKCE authorization code")?;
        let response = auth_client()?
            .post(config.endpoint("token"))
            .form(&[
                ("client_id", config.client_id.as_str()),
                ("grant_type", "authorization_code"),
                ("code", code.as_str()),
                ("redirect_uri", redirect.as_str()),
                ("code_verifier", pkce.verifier.as_str()),
                ("scope", SCOPE),
            ])
            .send()
            .await
            .context("Microsoft token exchange failed. Check your connection and try again.")?;
        let status = response.status();
        let mut tokens: OAuthTokens = auth_response(response).await?;
        ensure!(status.is_success() && tokens.error.is_none(), "Microsoft rejected sign-in. Check this public application's account audience, redirect URI http://localhost, and Minecraft API approval, or use Device Code Instead.");
        let ms = Zeroizing::new(
            tokens
                .access_token
                .take()
                .context("Microsoft did not return an access token")?,
        );
        let refresh = tokens
            .refresh_token
            .take()
            .context("Microsoft did not return a refresh token")?;
        login.check()?;
        self.minecraft_identity(&ms, refresh, &config, Some(MicrosoftAuthMethod::Browser))
            .await
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn request(port: u16, query: &str) -> String {
        format!("GET {CALLBACK_PATH}?{query} HTTP/1.1\r\nHost: localhost:{port}\r\n\r\n")
    }
    #[test]
    fn challenge_matches_rfc7636_example() {
        assert_eq!(
            pkce_challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        );
    }
    #[test]
    fn verifier_and_state_are_independent_and_valid() {
        let first = Pkce::new();
        let second = Pkce::new();
        assert_eq!(first.verifier.len(), 64);
        assert!(first.verifier.bytes().all(|b| b.is_ascii_hexdigit()));
        assert_ne!(first.verifier.as_str(), first.state.as_str());
        assert_ne!(first.verifier.as_str(), second.verifier.as_str());
        assert_eq!(pkce_challenge(&first.verifier).len(), 43);
    }
    #[test]
    fn state_rejects_missing_mismatched_or_different_length_values() {
        assert!(verify_state("abcdef", "abcdef").is_ok());
        for value in ["", "abcde", "abcdeg", "abcdefg"] {
            assert!(verify_state("abcdef", value).is_err());
        }
        assert!(verify_state("", "").is_err());
    }
    #[test]
    fn callback_decodes_code_and_rejects_injection_or_duplicates() {
        match parse_callback(&request(12345, "code=a%2Bb&state=secure"), 12345, "secure").unwrap() {
            Callback::Code(code) => assert_eq!(code.as_str(), "a+b"),
            _ => panic!("expected code"),
        }
        for query in [
            "code=x",
            "code=x&state=wrong",
            "code=x&state=secure&state=secure",
            "code=x&code=y&state=secure",
            "code=x&error=bad&state=secure",
            "code=&state=secure",
        ] {
            assert!(parse_callback(&request(12345, query), 12345, "secure").is_err());
        }
        assert!(parse_callback(
            &request(12345, "code=x&state=secure").replace("localhost", "evil.example"),
            12345,
            "secure"
        )
        .is_err());
        assert!(parse_callback(
            &request(12345, "code=x&state=secure").replace(CALLBACK_PATH, "/other"),
            12345,
            "secure"
        )
        .is_err());
        assert!(matches!(
            parse_callback(
                &request(12345, "error=access_denied&state=secure"),
                12345,
                "secure"
            )
            .unwrap(),
            Callback::Declined
        ));
    }
    #[tokio::test]
    async fn cancellation_closes_listener_and_partial_callback_socket() {
        let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0)).await.unwrap();
        let address = listener.local_addr().unwrap();
        assert!(address.ip().is_loopback());
        let (send, receive) = watch::channel(false);
        let waiting = tokio::spawn(async move {
            wait_callback(listener, "secure", Duration::from_secs(30), receive).await
        });
        let mut socket = TcpStream::connect(address).await.unwrap();
        socket.write_all(b"GET /?").await.unwrap();
        send.send(true).unwrap();
        let result = tokio::time::timeout(Duration::from_secs(2), waiting)
            .await
            .unwrap()
            .unwrap();
        assert!(result.is_err());
        assert!(TcpListener::bind(address).await.is_ok());
    }
    #[tokio::test]
    async fn timeout_releases_loopback_port() {
        let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0)).await.unwrap();
        let address = listener.local_addr().unwrap();
        let (_send, receive) = watch::channel(false);
        assert!(
            wait_callback(listener, "secure", Duration::from_millis(20), receive)
                .await
                .is_err()
        );
        assert!(TcpListener::bind(address).await.is_ok());
    }
    #[tokio::test]
    async fn invalid_callback_does_not_consume_real_login() {
        let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0)).await.unwrap();
        let address = listener.local_addr().unwrap();
        let (_send, receive) = watch::channel(false);
        let waiting = tokio::spawn(async move {
            wait_callback(listener, "secure", Duration::from_secs(3), receive).await
        });
        for query in ["code=wrong&state=invalid", "code=accepted&state=secure"] {
            let mut socket = TcpStream::connect(address).await.unwrap();
            socket
                .write_all(request(address.port(), query).as_bytes())
                .await
                .unwrap();
            let mut bytes = Vec::new();
            socket.read_to_end(&mut bytes).await.unwrap();
            let response = String::from_utf8(bytes).unwrap();
            assert!(!response.contains("accepted") && !response.contains("secure"));
        }
        assert_eq!(waiting.await.unwrap().unwrap().as_str(), "accepted");
    }
}
