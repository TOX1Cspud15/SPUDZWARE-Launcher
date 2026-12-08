//! Short-lived password grants remain in Rust memory and never change Google OAuth links.
use crate::{diagnostics::MutexExt, spudzware_account::ServiceApi};
use anyhow::{ensure, Context, Result};
use serde::{Deserialize, Serialize};
use tokio::time::Instant;
use zeroize::{Zeroize, Zeroizing};
pub(crate) struct Pending {
    email: Zeroizing<String>,
    token: Option<Zeroizing<String>>,
    expires: Instant,
    attempts: u8,
    policy: Capabilities,
}
#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Capabilities {
    #[serde(alias = "available", alias = "supported")]
    pub enabled: bool,
    #[serde(default = "six")]
    pub code_length: u32,
    #[serde(default = "eight")]
    pub min_password_length: u32,
    #[serde(default = "maximum")]
    pub max_password_length: u32,
}
fn six() -> u32 {
    6
}
fn eight() -> u32 {
    8
}
fn maximum() -> u32 {
    1024
}
fn expiry() -> u64 {
    600
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Reply {
    ok: bool,
    #[serde(default = "expiry")]
    expires_in_seconds: u64,
    #[serde(default)]
    reset_token: Option<String>,
}
impl Drop for Reply {
    fn drop(&mut self) {
        if let Some(t) = &mut self.reset_token {
            t.zeroize();
        }
    }
}
#[derive(Serialize)]
pub struct Step {
    pub expires_in_seconds: u64,
    pub min_password_length: u32,
    pub max_password_length: u32,
    pub message: &'static str,
}
const UNAVAILABLE: &str = "SPUDZWARE password recovery is temporarily unavailable.";
fn policy(c: &Capabilities) -> Result<()> {
    ensure!(
        c.enabled
            && c.code_length == 6
            && (8..=128).contains(&c.min_password_length)
            && (c.min_password_length..=1024).contains(&c.max_password_length),
        "ServerPC returned an unsupported password recovery policy"
    );
    Ok(())
}
fn email(e: &str) -> Result<()> {
    ensure!(
        e.len() <= 254 && e.contains('@') && !e.chars().any(char::is_control),
        "Enter your SPUDZWARE email address"
    );
    Ok(())
}
impl ServiceApi {
    pub async fn reset_capabilities(&self) -> Result<Capabilities> {
        let c: Capabilities = self
            .public("/api/auth/password/reset-capabilities")
            .await
            .map_err(|_| anyhow::anyhow!(UNAVAILABLE))?
            .context(UNAVAILABLE)?;
        policy(&c).map_err(|_| anyhow::anyhow!(UNAVAILABLE))?;
        Ok(c)
    }
    pub async fn reset_start(&self, id: &str, address: &str) -> Result<Step> {
        email(address)?;
        let a = self.resets.begin(id)?;
        let result=async {let c=a.run(self.reset_capabilities()).await?;let reply:Reply=a.run(self.auth_post("/api/auth/password/forgot",&serde_json::json!({"email":address.trim()}))).await?;ensure!(reply.ok&&(1..=600).contains(&reply.expires_in_seconds),"Password recovery could not issue a valid code");a.expiry(reply.expires_in_seconds);a.set(Pending{email:Zeroizing::new(address.trim().into()),token:None,expires:Instant::now()+std::time::Duration::from_secs(reply.expires_in_seconds),attempts:0,policy:c.clone()})?;Ok(Step{expires_in_seconds:reply.expires_in_seconds,min_password_length:c.min_password_length,max_password_length:c.max_password_length,message:"If this account can receive recovery mail, a code has been sent. Check your inbox and spam folder."})}.await;
        if result.is_err() {
            self.resets.finish(id);
        }
        result
    }
    pub async fn reset_verify(&self, id: &str, code: &str) -> Result<Step> {
        ensure!(
            code.len() == 6 && code.bytes().all(|b| b.is_ascii_digit()),
            "Enter the six-digit recovery code"
        );
        let a = self.resets.get(id)?;
        let _gate = a.gate.lock().await;
        a.check()?;
        let address = {
            let mut state = a.data.recover();
            let p = state.as_mut().context("Request a recovery code first")?;
            ensure!(
                Instant::now() < p.expires && p.attempts < 5 && p.token.is_none(),
                "This recovery code expired, was verified, or exceeded its attempt limit; request another code"
            );
            p.attempts += 1;
            p.email.clone()
        };
        let mut reply: Reply = a
            .run(self.auth_post(
                "/api/auth/password/verify-code",
                &serde_json::json!({"email":address.as_str(),"code":code}),
            ))
            .await?;
        ensure!(
            reply.ok && (1..=600).contains(&reply.expires_in_seconds),
            "The code was not accepted; check it or request a new code"
        );
        let token = Zeroizing::new(
            reply
                .reset_token
                .take()
                .context("ServerPC did not return a reset grant")?,
        );
        ensure!(
            (16..=8192).contains(&token.len()) && token.bytes().all(|b| b.is_ascii_graphic()),
            "Invalid password reset grant"
        );
        let mut state = a.data.recover();
        let p = state.as_mut().context("Recovery attempt stopped")?;
        p.expires = p
            .expires
            .min(Instant::now() + std::time::Duration::from_secs(reply.expires_in_seconds));
        let seconds = p
            .expires
            .saturating_duration_since(Instant::now())
            .as_secs();
        p.token = Some(token);
        a.expiry(seconds);
        Ok(Step {
            expires_in_seconds: seconds,
            min_password_length: p.policy.min_password_length,
            max_password_length: p.policy.max_password_length,
            message: "Code verified. Choose your new SPUDZWARE password.",
        })
    }
    pub async fn reset_password(
        &self,
        id: &str,
        password: &str,
        confirmation: &str,
    ) -> Result<Step> {
        let a = self.resets.get(id)?;
        let _gate = a.gate.lock().await;
        a.check()?;
        let (address, token, policy) = {
            let mut state = a.data.recover();
            let p = state.as_mut().context("Verify a recovery code first")?;
            ensure!(password == confirmation, "The passwords do not match");
            let length = password.chars().count() as u32;
            ensure!(
                length >= p.policy.min_password_length
                    && length <= p.policy.max_password_length
                    && password.len() <= 4096,
                "The new password does not meet the recovery policy"
            );
            ensure!(
                Instant::now() < p.expires,
                "The reset grant expired; request another code"
            );
            (
                p.email.clone(),
                p.token.take().context("Verify a recovery code first")?,
                p.policy.clone(),
            )
        };
        crate::tasks::commit("Submitting the password reset; do not retry an uncertain response")?;
        let secret = Zeroizing::new(password.to_owned());
        let reply:Result<Reply>=self.auth_post("/api/auth/password/reset",&serde_json::json!({"email":address.as_str(),"resetToken":token.as_str(),"newPassword":secret.as_str()})).await;
        self.resets.finish(id);
        let reply=reply.context("Password reset response was not confirmed. Return to sign-in or request a new code; this reset will not be retried automatically")?;
        ensure!(reply.ok, "ServerPC did not confirm the password change");
        Ok(Step {
            expires_in_seconds: 0,
            min_password_length: policy.min_password_length,
            max_password_length: policy.max_password_length,
            message: "SPUDZWARE password updated. Return to sign-in. Your Google login remains available.",
        })
    }
    pub fn reset_cancel(&self, id: &str) -> Result<()> {
        self.resets.cancel(id)
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn capability_policy_requires_six_digits_and_bounded_passwords() {
        let mut c = Capabilities {
            enabled: true,
            code_length: 6,
            min_password_length: 8,
            max_password_length: 1024,
        };
        assert!(policy(&c).is_ok());
        c.code_length = 5;
        assert!(policy(&c).is_err());
        c.code_length = 6;
        c.max_password_length = 4096;
        assert!(policy(&c).is_err());
        assert!(email("player@example.test").is_ok());
        assert!(email("bad\n@example.test").is_err());
    }
}
