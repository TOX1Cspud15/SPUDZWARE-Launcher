//! Public native-client registration. There is deliberately no client secret.
use crate::model::Settings;
use anyhow::{ensure, Context, Result};
use serde::Serialize;

pub const DESKTOP_REDIRECT: &str = "http://localhost";
pub const CALLBACK_PATH: &str = "/";
pub const SCOPE: &str = "XboxLive.signin offline_access";
pub const XBOX_AUTH: &str = "https://user.auth.xboxlive.com/user/authenticate";
pub const XSTS_AUTH: &str = "https://xsts.auth.xboxlive.com/xsts/authorize";
pub const MINECRAFT_AUTH: &str = "https://api.minecraftservices.com/authentication/login_with_xbox";
pub const MINECRAFT_ENTITLEMENTS: &str = "https://api.minecraftservices.com/entitlements/mcstore";
pub const MINECRAFT_PROFILE: &str = "https://api.minecraftservices.com/minecraft/profile";
pub const NOT_CONFIGURED: &str = "Microsoft authentication is not configured in this build.";
pub const OFFICIAL_CLIENT_ID: &str = "bc47c2df-bfa1-4ae4-8968-51e5a424ac21";
pub(crate) fn publisher_client_id() -> Option<&'static str> {
    // An explicit build variable (including empty) still controls custom builds.
    Some(option_env!("SPUDZWARE_MICROSOFT_CLIENT_ID").unwrap_or(OFFICIAL_CLIENT_ID))
}
pub fn is_development_build() -> bool {
    cfg!(debug_assertions) || option_env!("SPUDZWARE_DEVELOPMENT_BUILD") == Some("true")
}

#[derive(Clone, Debug, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub enum ConfigSource {
    Publisher,
    DevelopmentOverride,
    StoredAccount,
}
#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MicrosoftConfig {
    pub client_id: String,
    pub account_audience: &'static str,
    pub authority: String,
    pub desktop_redirect: &'static str,
    pub android_redirect: Option<String>,
    pub browser_pkce_enabled: bool,
    pub device_code_enabled: bool,
    pub source: ConfigSource,
}
impl MicrosoftConfig {
    pub fn resolve(settings: &Settings) -> Result<Self> {
        let mut config = Self::with_publisher(
            settings,
            publisher_client_id(),
            option_env!("SPUDZWARE_MICROSOFT_AUTHORITY"),
        )?;
        // Android's real package and signing-certificate redirect are supplied by
        // its native build. A desktop loopback callback is never a mobile fallback.
        config.android_redirect = android_redirect(
            option_env!("SPUDZWARE_MICROSOFT_ANDROID_REDIRECT"),
            option_env!("SPUDZWARE_ANDROID_PACKAGE_NAME"),
        )?;
        Ok(config)
    }
    fn with_publisher(
        settings: &Settings,
        publisher: Option<&str>,
        audience: Option<&str>,
    ) -> Result<Self> {
        if settings.microsoft_development_override_enabled {
            Self::registered(
                &settings.microsoft_client_id,
                &settings.microsoft_authority,
                ConfigSource::DevelopmentOverride,
            )
        } else {
            Self::registered(
                publisher.unwrap_or(""),
                audience.unwrap_or("consumers"),
                ConfigSource::Publisher,
            )
        }
    }
    pub(crate) fn registered(client: &str, authority: &str, source: ConfigSource) -> Result<Self> {
        ensure!(!client.trim().is_empty(), NOT_CONFIGURED);
        let id = uuid::Uuid::parse_str(client.trim()).context("The Microsoft Application Client ID must be a valid UUID. Open Microsoft Authentication Setup.")?;
        ensure!(
            !id.is_nil(),
            "The Microsoft Application Client ID must be a registered, non-empty UUID."
        );
        validate_authority(authority)?;
        Ok(Self {
            client_id: id.to_string(),
            account_audience: if authority == "consumers" {
                "Personal Microsoft Accounts"
            } else {
                "Personal + Organization"
            },
            authority: authority.into(),
            desktop_redirect: DESKTOP_REDIRECT,
            android_redirect: None,
            browser_pkce_enabled: true,
            device_code_enabled: true,
            source,
        })
    }
    pub fn endpoint(&self, action: &str) -> String {
        format!(
            "https://login.microsoftonline.com/{}/oauth2/v2.0/{action}",
            self.authority
        )
    }
    pub fn loopback_redirect(&self, port: u16) -> String {
        format!("{}:{port}{CALLBACK_PATH}", self.desktop_redirect)
    }
}
pub(crate) fn validate_authority(value: &str) -> Result<()> {
    ensure!(["consumers", "common"].contains(&value), "Choose consumers for personal Microsoft accounts or common for personal plus organizational accounts.");
    Ok(())
}
fn android_redirect(redirect: Option<&str>, package: Option<&str>) -> Result<Option<String>> {
    let Some(redirect) = redirect.filter(|s| !s.is_empty()) else {
        return Ok(None);
    };
    let package = package
        .context("The Android redirect requires the actual native application's package name.")?;
    let url = reqwest::Url::parse(redirect).context("Invalid Android Microsoft redirect")?;
    ensure!(url.scheme() == "msauth" && url.host_str() == Some(package)
        && !package.is_empty() && !package.contains(['<', '>'])
        && url.username().is_empty() && url.password().is_none() && url.port().is_none()
        && url.query().is_none() && url.fragment().is_none() && url.path().len() > 1
        && !url.path().contains(['<', '>']), "Configure the msauth redirect for the real Android package and signing certificate. Windows localhost is not an Android redirect.");
    Ok(Some(redirect.into()))
}
pub fn publisher_status() -> serde_json::Value {
    let cfg = MicrosoftConfig::with_publisher(
        &Settings::default(),
        publisher_client_id(),
        option_env!("SPUDZWARE_MICROSOFT_AUTHORITY"),
    );
    serde_json::json!({"clientId":cfg.as_ref().ok().map(|c|c.client_id.as_str()),"authority":cfg.as_ref().ok().map(|c|c.authority.as_str()),"configured":cfg.is_ok()})
}

/// Preserve an existing user's explicitly saved registration when migrating old
/// metadata. A formerly auto-filled publisher ID does not become an override.
pub(crate) fn migrate_legacy_settings(
    raw: &str,
    mut settings: Settings,
    publisher: Option<&str>,
) -> Settings {
    let old = serde_json::from_str::<serde_json::Value>(raw).ok();
    if old
        .as_ref()
        .is_some_and(|v| v.get("microsoft_development_override_enabled").is_none())
    {
        let saved = settings.microsoft_client_id.trim();
        settings.microsoft_development_override_enabled =
            !saved.is_empty() && publisher.is_none_or(|p| !p.trim().eq_ignore_ascii_case(saved));
    }
    settings
}

#[cfg(test)]
mod tests {
    use super::*;
    const ID: &str = "12345678-1234-4123-8123-123456789abc";
    const DEV: &str = "87654321-1234-4123-8123-123456789abc";
    #[test]
    fn publisher_and_explicit_enabled_override_resolution() {
        let mut s = Settings::default();
        s.microsoft_client_id = DEV.into();
        let c = MicrosoftConfig::with_publisher(&s, Some(ID), Some("common")).unwrap();
        assert_eq!(c.client_id, ID);
        assert_eq!(c.authority, "common");
        assert_eq!(c.source, ConfigSource::Publisher);
        s.microsoft_development_override_enabled = true;
        let c = MicrosoftConfig::with_publisher(&s, Some(ID), Some("common")).unwrap();
        assert_eq!(c.client_id, DEV);
        assert_eq!(c.authority, "consumers");
        assert_eq!(c.source, ConfigSource::DevelopmentOverride);
        s.microsoft_client_id.clear();
        assert!(MicrosoftConfig::with_publisher(&s, Some(ID), None).is_err());
    }
    #[test]
    fn missing_nil_ids_and_organization_only_authorities_are_rejected() {
        let s = Settings::default();
        for id in [
            None,
            Some("bad"),
            Some("00000000-0000-0000-0000-000000000000"),
        ] {
            assert!(MicrosoftConfig::with_publisher(&s, id, None).is_err());
        }
        assert!(MicrosoftConfig::with_publisher(&s, Some(ID), Some("organizations")).is_err());
        assert_eq!(
            MicrosoftConfig::with_publisher(&s, None, None)
                .unwrap_err()
                .to_string(),
            NOT_CONFIGURED
        );
    }
    #[test]
    fn publisher_ids_are_not_copied_into_saved_overrides() {
        let raw = format!(r#"{{"microsoft_client_id":"{ID}"}}"#);
        let old: Settings = serde_json::from_str(&raw).unwrap();
        assert!(
            !migrate_legacy_settings(&raw, old.clone(), Some(ID))
                .microsoft_development_override_enabled
        );
        assert!(
            migrate_legacy_settings(&raw, old, Some(DEV)).microsoft_development_override_enabled
        );
        let explicit = format!(
            r#"{{"microsoft_client_id":"{ID}","microsoft_development_override_enabled":false}}"#
        );
        assert!(
            !migrate_legacy_settings(&explicit, serde_json::from_str(&explicit).unwrap(), None)
                .microsoft_development_override_enabled
        );
        assert!(
            !migrate_legacy_settings("{}", Settings::default(), None)
                .microsoft_development_override_enabled
        );
    }
    #[test]
    fn native_redirects_are_distinct_and_never_placeholder_defaults() {
        let c = MicrosoftConfig::with_publisher(&Settings::default(), Some(ID), None).unwrap();
        assert_eq!(c.desktop_redirect, "http://localhost");
        assert_eq!(c.loopback_redirect(12345), "http://localhost:12345/");
        assert!(c.android_redirect.is_none());
        assert!(
            android_redirect(Some("http://localhost"), Some("net.spudzware.launcher")).is_err()
        );
        assert!(
            android_redirect(Some("msauth://wrong/hash"), Some("net.spudzware.launcher")).is_err()
        );
        assert!(android_redirect(Some("msauth://net.spudzware.launcher/hash"), None).is_err());
    }
}
