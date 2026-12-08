//! Website-approved device links. The short code never authorizes an account by itself.
use crate::{
    diagnostics::MutexExt,
    spudzware_account::{AccountStatus, ServiceApi},
};
use anyhow::{ensure, Context, Result};
use serde::{Deserialize, Serialize};
use std::time::Duration;
use tokio::time::Instant;
use zeroize::{Zeroize, Zeroizing};
pub(crate) struct Pending {
    secret: Zeroizing<String>,
    expires: Instant,
    next: Instant,
    interval: u64,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Start {
    ok: bool,
    link_id: String,
    code: String,
    verification_url: String,
    expires_in_seconds: u64,
    #[serde(default)]
    interval: Option<u64>,
}
impl Drop for Start {
    fn drop(&mut self) {
        self.link_id.zeroize();
    }
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Status {
    status: String,
    session_token: Option<String>,
    account: Option<LinkedAccount>,
}
impl Drop for Status {
    fn drop(&mut self) {
        if let Some(token) = &mut self.session_token {
            token.zeroize();
        }
    }
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct LinkedAccount {
    #[serde(default)]
    id: Option<String>,
    email: String,
    #[serde(default)]
    display_name: Option<String>,
}
#[derive(Serialize)]
pub struct LinkCode {
    pub code: String,
    pub verification_url: String,
    pub expires_in_seconds: u64,
    pub interval_seconds: u64,
    pub device_name: &'static str,
}
#[derive(Serialize)]
pub struct LinkState {
    pub status: &'static str,
    pub account: Option<AccountStatus>,
    pub interval_seconds: u64,
}
const UNAVAILABLE: &str = "SPUDZWARE account linking is temporarily unavailable.";
fn account(a: &LinkedAccount) -> Result<AccountStatus> {
    ensure!(
        a.email.len() <= 254 && a.email.contains('@') && !a.email.chars().any(char::is_control),
        "ServerPC returned an invalid linked account"
    );
    let id = a.id.clone().unwrap_or_else(|| a.email.to_lowercase());
    ensure!(
        !id.is_empty() && id.len() <= 254 && !id.chars().any(char::is_control),
        "Invalid linked account identity"
    );
    let name = a.display_name.as_deref().unwrap_or(&a.email);
    ensure!(
        name.chars().count() <= 128 && !name.chars().any(char::is_control),
        "Invalid linked account name"
    );
    Ok(AccountStatus {
        connected: true,
        id: Some(id),
        name: Some(name.into()),
        email: Some(a.email.clone()),
        device_name: Some("Gaming PC".into()),
        message: None,
    })
}
impl ServiceApi {
    pub async fn link_start(&self, id: &str, device: &str) -> Result<LinkCode> {
        let attempt = self.links.begin(id)?;
        let result = async {
            let raw: Start = attempt
                .run(self.auth_post(
                    "/api/launcher/link/start",
                    &serde_json::json!({"deviceId":device,"deviceName":"Gaming PC"}),
                ))
                .await
                .map_err(|_| anyhow::anyhow!(UNAVAILABLE))?;
            ensure!(
                raw.ok
                    && (32..=512).contains(&raw.link_id.len())
                    && raw
                        .link_id
                        .bytes()
                        .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_'),
                "ServerPC returned an invalid pending link secret"
            );
            ensure!(
                (8..=24).contains(&raw.code.len())
                    && raw.code.starts_with("SPUD-")
                    && raw
                        .code
                        .bytes()
                        .all(|b| b.is_ascii_uppercase() || b.is_ascii_digit() || b == b'-'),
                "ServerPC returned an invalid visible link code"
            );
            ensure!(
                raw.verification_url == "https://spudzware.net/link"
                    && (1..=600).contains(&raw.expires_in_seconds),
                "ServerPC returned an unsafe or expired link"
            );
            attempt.check()?;
            attempt.expiry(raw.expires_in_seconds);
            let interval = raw.interval.unwrap_or(5).clamp(5, 30);
            attempt.set(Pending {
                secret: Zeroizing::new(raw.link_id.clone()),
                expires: Instant::now() + Duration::from_secs(raw.expires_in_seconds),
                next: Instant::now(),
                interval,
            })?;
            Ok(LinkCode {
                code: raw.code.clone(),
                verification_url: raw.verification_url.clone(),
                expires_in_seconds: raw.expires_in_seconds,
                interval_seconds: interval,
                device_name: "Gaming PC",
            })
        }
        .await;
        if result.is_err() {
            self.links.finish(id);
        }
        result
    }
    pub async fn link_poll(&self, id: &str) -> Result<LinkState> {
        let attempt = self.links.get(id)?;
        let _gate = attempt.gate.lock().await;
        attempt.check()?;
        let (secret, interval) = {
            let mut pending = attempt.data.recover();
            let p = pending.as_mut().context("Link request has not completed")?;
            ensure!(
                Instant::now() < p.expires,
                "Link code expired; request a new code"
            );
            if Instant::now() < p.next {
                return Ok(LinkState {
                    status: "pending",
                    account: None,
                    interval_seconds: p.interval,
                });
            }
            p.next = Instant::now() + Duration::from_secs(p.interval);
            (p.secret.clone(), p.interval)
        };
        let response: Result<Status> = attempt
            .run(self.auth_post(
                "/api/launcher/link/status",
                &serde_json::json!({"linkId":secret.as_str()}),
            ))
            .await;
        let mut response = match response {
            Ok(v) => v,
            Err(e) => {
                if e.downcast_ref::<crate::spudzware_account::ServiceError>()
                    .map(|e| e.status == 429)
                    .unwrap_or(false)
                {
                    if let Some(p) = attempt.data.recover().as_mut() {
                        p.interval = (p.interval + 5).min(30);
                        p.next = Instant::now() + Duration::from_secs(p.interval);
                        return Ok(LinkState {
                            status: "pending",
                            account: None,
                            interval_seconds: p.interval,
                        });
                    }
                }
                self.links.finish(id);
                return Err(anyhow::anyhow!(UNAVAILABLE));
            }
        };
        match response.status.as_str() {
            "pending" => Ok(LinkState {
                status: "pending",
                account: None,
                interval_seconds: interval,
            }),
            "approved" => {
                let result = async {
                    let account = account(
                        response
                            .account
                            .as_ref()
                            .context("Linked account identity missing")?,
                    )?;
                    let token = Zeroizing::new(
                        response
                            .session_token
                            .take()
                            .context("Approved link did not include a launcher session")?,
                    );
                    attempt
                        .run(self.save_session(token, account.clone(), Some(attempt.clone())))
                        .await?;
                    Ok(LinkState {
                        status: "approved",
                        account: Some(account),
                        interval_seconds: interval,
                    })
                }
                .await;
                self.links.finish(id);
                result
            }
            "expired" | "cancelled" => {
                let status = if response.status == "expired" {
                    "expired"
                } else {
                    "cancelled"
                };
                self.links.finish(id);
                Ok(LinkState {
                    status,
                    account: None,
                    interval_seconds: interval,
                })
            }
            _ => {
                self.links.finish(id);
                anyhow::bail!("ServerPC returned an invalid link status")
            }
        }
    }
    pub fn link_cancel(&self, id: &str) -> Result<()> {
        self.links.cancel(id)
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn linked_account_accepts_backend_email_identity() {
        let a: LinkedAccount = serde_json::from_value(
            serde_json::json!({"email":"player@example.test","displayName":"Player"}),
        )
        .unwrap();
        let s = account(&a).unwrap();
        assert!(s.connected);
        assert_eq!(s.id.as_deref(), Some("player@example.test"));
        assert_eq!(s.device_name.as_deref(), Some("Gaming PC"));
    }
    #[test]
    fn credentials_are_deserialize_only() {
        let raw:Start=serde_json::from_value(serde_json::json!({"ok":true,"linkId":"a".repeat(32),"code":"SPUD-7K4M","verificationUrl":"https://spudzware.net/link","expiresInSeconds":600})).unwrap();
        assert_eq!(raw.expires_in_seconds, 600);
        let status: Status =
            serde_json::from_value(serde_json::json!({"status":"pending"})).unwrap();
        assert!(status.session_token.is_none());
    }
}
