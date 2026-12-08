//! Publisher/developer diagnostics contain only public configuration and status.
use crate::diagnostics::MutexExt;
use crate::{
    auth::{auth_client, auth_response, cancellation, SensitiveJson},
    microsoft_config::{MicrosoftConfig, DESKTOP_REDIRECT, SCOPE},
    model::Settings,
    tasks, Launcher,
};
use anyhow::{Context, Result};
use serde_json::{json, Value};
use std::time::Duration;

fn draft(settings: &Settings, payload: &Value) -> Result<Settings> {
    let mut settings = settings.clone();
    settings.microsoft_development_override_enabled = payload["enabled"]
        .as_bool()
        .context("Choose whether the development override is enabled")?;
    settings.microsoft_client_id = payload["clientId"].as_str().unwrap_or("").trim().into();
    settings.microsoft_authority = payload["authority"].as_str().unwrap_or("consumers").into();
    if settings.microsoft_development_override_enabled {
        MicrosoftConfig::resolve(&settings)?;
    }
    Ok(settings)
}
fn diagnostics(settings: &Settings, verified: bool) -> Value {
    let result = MicrosoftConfig::resolve(settings);
    let config = result.as_ref().ok();
    let ready = config.is_some();
    let publisher = crate::microsoft_config::publisher_status();
    json!({
        "configured":ready,
        "developmentBuild":crate::microsoft_config::is_development_build(),
        "source":config.map(|c| &c.source),
        "clientId":config.map(|c| c.client_id.as_str()),
        "accountAudience":config.map(|c| c.account_audience),
        "authority":config.map(|c| c.authority.as_str()),
        "windowsRedirect":DESKTOP_REDIRECT,
        "browserPkce":if ready { "Ready locally; registration requires a live sign-in test" } else { "Not Ready" },
        "deviceCode":if ready { "Ready locally; public client flow must be enabled in Microsoft" } else { "Not Ready" },
        "publicClientFlow":"Required — enabled in Microsoft app registration",
        "androidRedirect":config.and_then(|c| c.android_redirect.as_deref()),
        "androidBrowser":"Shared native Device Code opens Microsoft verification in the system browser; no OAuth redirect configured",
        "questLogin":"Shared native Device Code and Android Keystore; ARM64/OpenXR target",
        "publisherClientId":if publisher["configured"] == true { "Configured" } else { "Not Configured" },
        "secureTokenStorage":"OS credential adapter configured; use Test Configuration to verify availability",
        "xboxAuthentication":if verified { "A verified Minecraft account is saved; live refresh not tested by diagnostics" } else { "Needs live sign-in test" },
        "minecraftServices":if verified { "Verified account metadata saved; ownership is checked again during refresh" } else { "Needs live sign-in and ownership verification" },
        "configurationError":result.err().map(|e| e.to_string()),
        "notice":"Local readiness does not verify the Microsoft app registration, Minecraft API approval or account ownership. No tokens are included."
    })
}
impl Launcher {
    pub async fn microsoft_storage_probe(&self) -> Result<Value> {
        match self.microsoft_credentials.probe().await {
            Ok(()) => Ok(
                json!({"passed":true,"backend":if cfg!(windows){"Windows Credential Manager"}else{"OS keyring"},"operations":"create/read/delete; 8192-character synthetic credential; no account used"}),
            ),
            Err(error) => Err(error),
        }
    }
    pub fn microsoft_diagnostics(&self) -> Result<Value> {
        let verified = self
            .store
            .accounts()?
            .iter()
            .any(|a| !a.reauthentication_required);
        let mut result = diagnostics(&self.store.settings()?, verified);
        result["sessionStages"] = serde_json::to_value(self.auth_stages.recover().clone())?;
        result["restoreStages"] = serde_json::to_value(self.auth_restore_stages.recover().clone())?;
        Ok(result)
    }
    pub fn save_microsoft_development_config(&self, payload: &Value) -> Result<Value> {
        let settings = draft(&self.store.settings()?, payload)?;
        self.store.put_settings(&settings)?;
        self.changed();
        self.microsoft_diagnostics()
    }
    pub async fn test_microsoft_configuration(&self, payload: &Value) -> Result<Value> {
        // Resolve before either an OAuth request or an OS probe. Missing IDs can
        // never be bypassed with the diagnostic's device-code request.
        let settings = draft(&self.store.settings()?, payload)?;
        let config = MicrosoftConfig::resolve(&settings)?;
        let login = self.begin_microsoft_login(payload["attemptId"].as_str())?;
        let mut cancel = login.cancel.clone();
        let future = async {
            tasks::stage("Testing the registered Microsoft public client")?;
            let response = auth_client()?.post(config.endpoint("devicecode"))
                .form(&[("client_id", config.client_id.as_str()), ("scope", SCOPE)]).send().await
                .map_err(|_| anyhow::anyhow!("Microsoft configuration test could not connect. Check your network and try again."))?;
            let accepted = response.status().is_success();
            let bytes: Value = auth_response(response).await?;
            // A real grant is requested once to test public-client availability;
            // it is never shown, polled, saved or used to connect an account.
            let secret = SensitiveJson(bytes);
            let valid_grant = accepted
                && serde_json::from_value::<crate::auth::DeviceReply>(secret.0.clone())
                    .ok()
                    .is_some_and(|reply| crate::auth::validate_device_reply(&reply).is_ok());
            drop(secret);
            login.check()?;
            tasks::stage("Testing secure credential storage")?;
            let storage = self.microsoft_credentials.probe().await;
            login.check()?;
            let storage_ready = storage.is_ok();
            let storage_status = storage
                .err()
                .map(|e| e.to_string())
                .unwrap_or_else(|| "Ready — secure write/read/delete test passed".into());
            let mut status = diagnostics(&settings, false);
            status["test"] = json!({
                "passed": valid_grant && storage_ready,
                "deviceCode":if valid_grant { "Ready — Microsoft accepted this public client" } else { "Not Ready — check Client ID, account audience and public client flow" },
                "secureTokenStorage":storage_status,
                "browserPkce":"Live browser sign-in is required to verify the registered redirect",
                "minecraftServices":"Live sign-in is required to verify Xbox, Minecraft API access and ownership",
                "testedAt":crate::model::now()
            });
            Ok(status)
        };
        tokio::select! {
            result = tokio::time::timeout(Duration::from_secs(60), future) => result.context("Microsoft configuration test timed out")?,
            _ = cancellation(&mut cancel) => Err(anyhow::anyhow!("Microsoft configuration test cancelled")),
        }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn safe_diagnostics_do_not_contain_credentials_or_claim_live_success() {
        let value = diagnostics(&Settings::default(), false);
        let text = value.to_string();
        assert!(!text.contains("refresh_token") && !text.contains("access_token"));
        assert!(text.contains("Needs live sign-in"));
        assert_eq!(value["windowsRedirect"], "http://localhost");
        assert!(value["androidRedirect"].is_null());
    }
    #[tokio::test]
    async fn development_save_changes_only_auth_configuration() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let mut s = app.store.settings().unwrap();
        s.backup_retention = 7;
        s.selected_instance = Some("existing-selection".into());
        app.store.put_settings(&s).unwrap();
        let p = json!({"enabled":true,"clientId":"12345678-1234-4123-8123-123456789abc","authority":"common"});
        app.save_microsoft_development_config(&p).unwrap();
        let saved = app.store.settings().unwrap();
        assert!(saved.microsoft_development_override_enabled);
        assert_eq!(saved.backup_retention, 7);
        assert_eq!(saved.selected_instance, s.selected_instance);
        app.save_microsoft_development_config(
            &json!({"enabled":false,"clientId":"","authority":"consumers"}),
        )
        .unwrap();
        assert!(
            !app.store
                .settings()
                .unwrap()
                .microsoft_development_override_enabled
        );
    }
}
