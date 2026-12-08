use crate::{
    diagnostics::MutexExt,
    microsoft_config::{
        ConfigSource, MicrosoftConfig, MINECRAFT_AUTH, MINECRAFT_ENTITLEMENTS, MINECRAFT_PROFILE,
        SCOPE, XBOX_AUTH, XSTS_AUTH,
    },
    model::*,
    tasks, Launcher,
};
use sha2::{Digest,Sha256};
use anyhow::{bail, ensure, Context, Result};
use futures_util::StreamExt;
use serde::{de::DeserializeOwned, Deserialize, Serialize};
use serde_json::{json, Value};
use std::{collections::VecDeque, ops::Deref, sync::Arc, time::Duration};
use tokio::sync::watch;
use zeroize::{Zeroize, Zeroizing};
tokio::task_local! {static SESSION_REFRESH: ();}

#[derive(Default)]
pub(crate) struct AuthControl {
    active: Option<(String, watch::Sender<bool>)>,
    cancelled: VecDeque<String>,
    committing: Option<String>,
}
pub(crate) struct LoginGuard<'a> {
    app: &'a Launcher,
    pub id: String,
    pub cancel: watch::Receiver<bool>,
    keep: bool,
}
impl LoginGuard<'_> {
    fn keep_pending(&mut self) {
        self.keep = true;
    }
    pub fn check(&self) -> Result<()> {
        ensure!(!*self.cancel.borrow(), "Microsoft sign-in cancelled");
        tasks::check()
    }
    fn commit(&self) -> Result<()> {
        let mut control = self.app.auth_control.recover();
        self.check()?;
        ensure!(
            control
                .active
                .as_ref()
                .is_some_and(|(id, _)| id == &self.id),
            "Microsoft sign-in cancelled"
        );
        tasks::commit("Saving the verified Minecraft account in the OS credential store")?;
        control.committing = Some(self.id.clone());
        let _ = self.app.events.send(Event { topic: "microsoft-auth".into(), data: json!({"attemptId":self.id,"committing":true,"step":"Saving your verified account securely…"}) });
        Ok(())
    }
}
impl Drop for LoginGuard<'_> {
    fn drop(&mut self) {
        if !self.keep {
            let mut control = self.app.auth_control.recover();
            if control
                .active
                .as_ref()
                .is_some_and(|(id, _)| id == &self.id)
            {
                control.active = None;
            }
            if control.committing.as_ref() == Some(&self.id) {
                control.committing = None;
            }
        }
    }
}
pub(crate) async fn cancellation(cancel: &mut watch::Receiver<bool>) {
    if !*cancel.borrow() {
        let _ = cancel.changed().await;
    }
}
pub struct DeviceFlow {
    pub code: Zeroizing<String>,
    pub client_id: String,
    pub authority: String,
    pub expires_at: u64,
    pub interval: u64,
    pub next_poll: u64,
    id: String,
    cancel: watch::Receiver<bool>,
    expiry_task: Option<tokio::task::JoinHandle<()>>,
}
impl Drop for DeviceFlow {
    fn drop(&mut self) {
        if let Some(task) = self.expiry_task.take() {
            task.abort();
        }
    }
}
#[derive(Serialize,Deserialize,Clone)]
pub(crate) struct JavaIdentity {id:String,name:String}
#[derive(Serialize, Deserialize, Clone)]
pub(crate) struct Tokens {
    #[serde(default)] microsoft_id: Option<String>,
    #[serde(default)] verified_profile: Option<JavaIdentity>,
    refresh_token: String,
    #[serde(skip_serializing, default)]
    minecraft_token: String,
    expires_at: u64,
    #[serde(default)]
    client_id: Option<String>,
    #[serde(default)]
    authority: Option<String>,
}
impl Drop for Tokens {
    fn drop(&mut self) {
        self.refresh_token.zeroize();
        self.minecraft_token.zeroize();
    }
}
#[derive(Deserialize)]
pub(crate) struct OAuthTokens {
    pub access_token: Option<String>,
    pub refresh_token: Option<String>,
    pub error: Option<String>,
}
impl Drop for OAuthTokens {
    fn drop(&mut self) {
        if let Some(v) = self.access_token.as_mut() {
            v.zeroize();
        }
        if let Some(v) = self.refresh_token.as_mut() {
            v.zeroize();
        }
    }
}
#[derive(Deserialize)]
pub(crate) struct DeviceReply {
    device_code: String,
    user_code: String,
    verification_uri: String,
    #[serde(default)]
    interval: Option<u64>,
    #[serde(default)]
    expires_in: Option<u64>,
    #[serde(default)]
    message: Option<String>,
}
impl Drop for DeviceReply {
    fn drop(&mut self) {
        self.device_code.zeroize();
    }
}
pub(crate) fn validate_device_reply(reply: &DeviceReply) -> Result<(u64, u64)> {
    let uri = reqwest::Url::parse(&reply.verification_uri)
        .context("Microsoft returned an invalid device verification address")?;
    ensure!(
        uri.scheme() == "https"
            && uri.username().is_empty()
            && uri.password().is_none()
            && uri.port().is_none()
            && uri.fragment().is_none()
            && [
                Some("www.microsoft.com"),
                Some("microsoft.com"),
                Some("login.microsoftonline.com")
            ]
            .contains(&uri.host_str()),
        "Microsoft returned an unexpected device verification address"
    );
    ensure!(
        !reply.device_code.is_empty()
            && reply.device_code.len() <= 8192
            && !reply.device_code.chars().any(char::is_control)
            && !reply.user_code.is_empty()
            && reply.user_code.len() <= 64
            && !reply.user_code.chars().any(char::is_control),
        "Microsoft did not return a valid device code"
    );
    let interval = reply.interval.unwrap_or(5);
    let expiry = reply
        .expires_in
        .context("Microsoft did not return the device code expiration")?;
    // Accept the provider's values exactly within a bounded one-day attempt.
    ensure!(
        (1..=86400).contains(&interval) && (1..=86400).contains(&expiry),
        "Microsoft returned invalid device code timing"
    );
    let _ = &reply.message; // Provider prose never enters diagnostics or errors.
    Ok((interval, expiry))
}
fn device_poll_pending(error: &str, interval: &mut u64) -> Result<bool> {
    match error {
        "authorization_pending" => Ok(true),
        "slow_down" => { *interval = interval.saturating_add(5); Ok(true) },
        "expired_token" => bail!("Microsoft sign-in code expired."),
        "authorization_declined" | "access_denied" => bail!("Microsoft sign-in was declined."),
        "bad_verification_code" => bail!("Microsoft did not recognize this sign-in code. Generate a new code."),
        _ => bail!("Microsoft rejected the device-code sign-in. Check the application registration and try again."),
    }
}
fn expire_device_flow(
    app: std::sync::Weak<Launcher>,
    attempt: String,
    expires: Duration,
) -> tokio::task::JoinHandle<()> {
    tokio::spawn(async move {
        tokio::time::sleep(expires).await;
        if let Some(app) = app.upgrade() {
            app.auth_cancel(Some(&attempt)).await;
        }
    })
}
fn has_java_ownership(value:&Value)->Result<bool>{
    let items=value["items"].as_array().context("Minecraft Services returned an invalid entitlement response.")?;
    Ok(items.iter().any(|item|matches!(item["name"].as_str(),Some("game_minecraft"|"product_minecraft"))))
}
fn verify_ownership(value:&Value)->Result<()>{ensure!(has_java_ownership(value)?,"Minecraft Java is not owned by this Microsoft account.");Ok(())}
fn require_java_profile(account:&Account)->Result<()>{ensure!(account.java_owned,"Minecraft: Java Edition ownership is required to play. Check ownership again after purchasing.");let id=account.minecraft_profile_id.as_deref().context("A verified Minecraft Java profile is required to play")?;parse_profile(&json!({"id":id,"name":account.username}))?;Ok(())}
fn parse_profile(value: &Value) -> Result<(&str, &str)> {
    let id = value["id"]
        .as_str()
        .context("Minecraft profile is missing")?;
    ensure!(
        uuid::Uuid::parse_str(id).is_ok_and(|id| !id.is_nil()),
        "Minecraft returned an invalid profile ID"
    );
    let name = value["name"]
        .as_str()
        .context("Minecraft username missing")?;
    ensure!(
        (1..=16).contains(&name.len())
            && name.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_'),
        "Minecraft returned an invalid username"
    );
    Ok((id, name))
}
fn service_auth_error(url: &str, status: u16, value: &Value) -> String {
    let code = value["XErr"]
        .as_u64()
        .map(|code| format!("; error {code}"))
        .unwrap_or_default();
    if url == XBOX_AUTH {
        format!("Xbox Live authentication failed (HTTP {status}{code}). Check this Microsoft account has an Xbox profile and try again.")
    } else if url == XSTS_AUTH {
        format!("Xbox security authorization failed (XSTS, HTTP {status}{code}). Check Xbox family permissions, age verification and regional availability.")
    } else if status == 401 {
        "Minecraft authentication expired. Sign in again for a fresh session.".into()
    } else if status == 403 {
        "Microsoft connected. Minecraft Services rejected SPUDZWARE Launcher. Minecraft Application ID approval may still be pending. Please try again later.".into()
    } else {
        format!("Minecraft Services unavailable (HTTP {status}). Please try again later.")
    }
}
pub(crate) fn auth_client() -> Result<reqwest::Client> {
    Ok(reqwest::Client::builder()
        .https_only(true)
        .redirect(reqwest::redirect::Policy::none())
        .connect_timeout(Duration::from_secs(10))
        .read_timeout(Duration::from_secs(30))
        .timeout(Duration::from_secs(30))
        .build()?)
}
fn decode_auth<T: DeserializeOwned>(bytes: &[u8]) -> Result<T> {
    serde_json::from_slice(bytes).map_err(|_| {
        anyhow::anyhow!("The account service returned an invalid authorization response")
    })
}
pub(crate) async fn auth_response<T: DeserializeOwned>(response: reqwest::Response) -> Result<T> {
    const LIMIT: usize = 128 * 1024;
    ensure!(
        response.content_length().unwrap_or(0) <= LIMIT as u64,
        "The account service returned an oversized authorization response"
    );
    let mut bytes = Zeroizing::new(Vec::new());
    let mut stream = response.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let chunk = chunk
            .map_err(|_| anyhow::anyhow!("The account authorization response was interrupted"))?;
        ensure!(
            bytes.len() + chunk.len() <= LIMIT,
            "The account service returned an oversized authorization response"
        );
        bytes.extend_from_slice(&chunk);
    }
    decode_auth(&bytes)
}
pub(crate) struct SensitiveJson(pub(crate) Value);
impl Deref for SensitiveJson {
    type Target = Value;
    fn deref(&self) -> &Value {
        &self.0
    }
}
impl Drop for SensitiveJson {
    fn drop(&mut self) {
        fn clear(value: &mut Value) {
            match value {
                Value::String(v) => v.zeroize(),
                Value::Array(v) => v.iter_mut().for_each(clear),
                Value::Object(v) => v.values_mut().for_each(clear),
                _ => {}
            }
        }
        clear(&mut self.0);
    }
}
fn reauthentication(error: &str) -> bool {
    [
        "invalid_grant",
        "interaction_required",
        "consent_required",
        "login_required",
    ]
    .contains(&error)
}
fn rotated_refresh(new: Option<String>, old: &str) -> Result<String> {
    let refresh = new.unwrap_or_else(|| old.into());
    ensure!(
        !refresh.is_empty() && refresh.len() <= 32768 && !refresh.chars().any(char::is_control),
        "Microsoft returned an invalid refresh credential"
    );
    Ok(refresh)
}
enum Poll {
    Pending(u64),
    Authorized(Account, Tokens),
}
impl Launcher {
    fn current_auth_stages(&self) -> &std::sync::Mutex<crate::auth_stages::AuthStages> {
        if SESSION_REFRESH.try_with(|_| ()).is_ok() {
            &self.auth_restore_stages
        } else {
            &self.auth_stages
        }
    }
    pub(crate) fn auth_stage_begin(&self, stage: &'static str) {
        self.current_auth_stages().recover().begin(stage);
        if SESSION_REFRESH.try_with(|_| ()).is_ok() {
            return;
        }
        let attempt = self
            .auth_control
            .recover()
            .active
            .as_ref()
            .map(|(id, _)| id.clone());
        let _ = self.events.send(Event {topic:"microsoft-auth".into(),data:json!({"attemptId":attempt,"authorizing":true,"step":stage,"stageResults":self.auth_stages.recover().clone()})});
    }
    pub(crate) fn auth_stage_pass(&self, stage: &'static str) {
        self.current_auth_stages().recover().pass(stage);
    }
    pub(crate) fn auth_stage_fail(&self) {
        self.current_auth_stages().recover().fail();
    }
    pub(crate) fn begin_microsoft_login(&self, attempt: Option<&str>) -> Result<LoginGuard<'_>> {
        let id = attempt
            .map(String::from)
            .unwrap_or_else(|| uuid::Uuid::new_v4().to_string());
        uuid::Uuid::parse_str(&id).context("Invalid Microsoft sign-in attempt")?;
        let mut control = self.auth_control.recover();
        ensure!(
            !control.cancelled.contains(&id),
            "Microsoft sign-in cancelled"
        );
        ensure!(
            control.active.is_none(),
            "Microsoft sign-in is already active. Close the existing sign-in window first."
        );
        let (send, cancel) = watch::channel(false);
        control.active = Some((id.clone(), send));
        drop(control);
        *self.auth_stages.recover() = crate::auth_stages::AuthStages::default();
        self.auth_stage_begin("MICROSOFT OAUTH");
        Ok(LoginGuard {
            app: self,
            id,
            cancel,
            keep: false,
        })
    }
    pub async fn auth_cancel(&self, attempt: Option<&str>) {
        if attempt.is_some_and(|id| uuid::Uuid::parse_str(id).is_err()) {
            return;
        }
        let cancelled_id = {
            let mut control = self.auth_control.recover();
            if control
                .committing
                .as_ref()
                .is_some_and(|id| attempt.is_none_or(|a| a == id))
            {
                return;
            }
            if let Some(id) = attempt {
                if !control.cancelled.iter().any(|v| v == id) {
                    control.cancelled.push_back(id.into());
                    while control.cancelled.len() > 32 {
                        control.cancelled.pop_front();
                    }
                }
            }
            if control
                .active
                .as_ref()
                .is_some_and(|(id, _)| attempt.is_none_or(|a| a == id))
            {
                let (id, cancel) = control.active.take().unwrap();
                let _ = cancel.send(true);
                Some(id)
            } else {
                None
            }
        };
        let mut flow = self.auth.lock().await;
        if flow.as_ref().is_some_and(|f| {
            attempt.is_none_or(|a| a == f.id) || cancelled_id.as_deref() == Some(&f.id)
        }) {
            *flow = None;
        }
    }
    pub async fn auth_begin(self: &Arc<Self>) -> Result<Value> {
        self.auth_begin_for(None).await
    }
    pub async fn auth_begin_for(self: &Arc<Self>, attempt: Option<&str>) -> Result<Value> {
        let mut login = self.begin_microsoft_login(attempt)?;
        let mut cancel = login.cancel.clone();
        let future = async {
            let config = MicrosoftConfig::resolve(&self.store.settings()?)?;
            let response = auth_client()?
                .post(config.endpoint("devicecode"))
                .form(&[("client_id", config.client_id.as_str()), ("scope", SCOPE)])
                .send()
                .await?;
            ensure!(response.status().is_success(), "Microsoft rejected the device-code request. Check the registered public Application ID and its account audience.");
            let mut response: DeviceReply = auth_response(response).await?;
            let (interval, expires) = validate_device_reply(&response)?;
            let expiry = now().saturating_add(expires);
            let mut flow = self.auth.lock().await;
            login.check()?;
            *flow = Some(DeviceFlow {
                code: Zeroizing::new(std::mem::take(&mut response.device_code)),
                client_id: config.client_id,
                authority: config.authority,
                expires_at: expiry,
                interval,
                next_poll: now().saturating_add(interval),
                id: login.id.clone(),
                cancel: login.cancel.clone(),
                expiry_task: Some(expire_device_flow(
                    Arc::downgrade(self),
                    login.id.clone(),
                    Duration::from_secs(expires),
                )),
            });
            Ok(
                json!({"user_code":response.user_code,"verification_uri":response.verification_uri,"expires_at":expiry,"expires_in":expires,"interval":interval}),
            )
        };
        let result = tokio::select! { r=future=>r, _=cancellation(&mut cancel)=>Err(anyhow::anyhow!("Microsoft sign-in cancelled")) };
        if result.is_ok() {
            login.keep_pending();
        } else {
            self.auth_stage_fail();
        }
        result
    }
    pub async fn auth_poll(&self) -> Result<Value> {
        self.auth_poll_for(None).await
    }
    pub async fn auth_poll_for(&self, attempt: Option<&str>) -> Result<Value> {
        let (id, mut cancel) = {
            let guard = self.auth.lock().await;
            let flow = guard.as_ref().context("Sign-in is not active")?;
            ensure!(
                attempt.is_none_or(|id| id == flow.id),
                "This Microsoft sign-in attempt is no longer active"
            );
            (flow.id.clone(), flow.cancel.clone())
        };
        let mut login = LoginGuard {
            app: self,
            id,
            cancel: cancel.clone(),
            keep: false,
        };
        login.check()?;
        let result = tokio::select! { r=tokio::time::timeout(Duration::from_secs(150),self.auth_poll_inner(&login.id))=>r.context("Microsoft sign-in verification timed out. Try again.").and_then(|v|v), _=cancellation(&mut cancel)=>Err(anyhow::anyhow!("Microsoft sign-in cancelled")) };
        match result {
            Ok(Poll::Pending(interval)) => {
                login.keep_pending();
                Ok(json!({"pending":true,"interval":interval}))
            }
            Ok(Poll::Authorized(account, tokens)) => {
                self.save_microsoft_identity(account, tokens, &login).await
            }
            Err(error) => {
                self.auth_stage_fail();
                let mut flow = self.auth.lock().await;
                if flow.as_ref().is_some_and(|f| f.id == login.id) {
                    *flow = None;
                }
                Err(error)
            }
        }
    }
    async fn auth_poll_inner(&self, attempt: &str) -> Result<Poll> {
        let mut guard = self.auth.lock().await;
        let flow = guard.as_mut().context("Sign-in is not active")?;
        ensure!(
            flow.id == attempt,
            "This Microsoft sign-in attempt is no longer active"
        );
        ensure!(!*flow.cancel.borrow(), "Microsoft sign-in cancelled");
        ensure!(flow.expires_at > now(), "Microsoft sign-in code expired.");
        if now() < flow.next_poll {
            return Ok(Poll::Pending(flow.interval));
        }
        flow.next_poll = now() + flow.interval;
        let config = MicrosoftConfig::registered(
            &flow.client_id,
            &flow.authority,
            ConfigSource::StoredAccount,
        )?;
        let response = auth_client()?
            .post(config.endpoint("token"))
            .form(&[
                ("client_id", config.client_id.as_str()),
                ("grant_type", "urn:ietf:params:oauth:grant-type:device_code"),
                ("device_code", flow.code.as_str()),
            ])
            .send()
            .await?;
        let status = response.status();
        let mut response: OAuthTokens = auth_response(response).await?;
        if let Some(error) = response.error.as_deref() {
            if device_poll_pending(error, &mut flow.interval)? {
                flow.next_poll = now().saturating_add(flow.interval);
                return Ok(Poll::Pending(flow.interval));
            }
        }
        ensure!(
            status.is_success(),
            "Microsoft rejected the device-code sign-in"
        );
        let ms = Zeroizing::new(
            response
                .access_token
                .take()
                .context("Microsoft access token missing")?,
        );
        let refresh = response
            .refresh_token
            .take()
            .context("Microsoft refresh token missing")?;
        *guard = None;
        drop(guard);
        let _ = self.events.send(Event { topic: "microsoft-auth".into(), data: json!({"attemptId":attempt,"committing":false,"authorizing":true,"step":"Verifying Xbox and Minecraft Java ownership…"}) });
        let (account, tokens) = self
            .minecraft_identity(&ms, refresh, &config, Some(MicrosoftAuthMethod::DeviceCode))
            .await?;
        Ok(Poll::Authorized(account, tokens))
    }
    pub(crate) async fn save_microsoft_identity(
        &self,
        mut account: Account,
        tokens: Tokens,
        login: &LoginGuard<'_>,
    ) -> Result<Value> {
        let _session = self.microsoft_credentials.session().await?;
        if let Some(previous)=self.store.accounts()?.into_iter().find(|a|a.id==account.id || account.microsoft_id.is_some()&&a.microsoft_id==account.microsoft_id){account.id=previous.id;account.avatar=account.avatar.or(previous.avatar);}
        login.commit()?;
        self.auth_stage_pass("MICROSOFT OAUTH");
        self.auth_stage_begin("SECURE SESSION SAVE");
        let serialized = Zeroizing::new(serde_json::to_string(&tokens)?);
        self.microsoft_credentials
            .save(&account.id, serialized, || login.check())
            .await
            .map_err(|e| {
                self.auth_stage_fail();
                e
            })?;
        self.auth_stage_pass("SECURE SESSION SAVE");
        self.store.put_account(&account)?;
        self.microsoft_sessions
            .recover()
            .insert(account.id.clone(), tokens);
        let mut s = self.store.settings()?;
        s.selected_account = Some(account.id.clone());
        self.store.put_settings(&s)?;
        self.changed();
        Ok(json!({"account":account}))
    }
    pub(crate) async fn minecraft_identity(
        &self,
        ms: &str,
        refresh: String,
        config: &MicrosoftConfig,
        method: Option<MicrosoftAuthMethod>,
    ) -> Result<(Account, Tokens)> {
        let refresh = Zeroizing::new(refresh);
        self.auth_stage_pass("MICROSOFT OAUTH");
        self.auth_stage_begin("XBOX LIVE");
        tasks::stage("Authorizing Xbox Live")?;
        let xbox=self.auth_json(XBOX_AUTH,json!({"Properties":{"AuthMethod":"RPS","SiteName":"user.auth.xboxlive.com","RpsTicket":format!("d={ms}")},"RelyingParty":"http://auth.xboxlive.com","TokenType":"JWT"})).await?;
        let token = xbox["Token"].as_str().context("Xbox token missing")?;
        self.auth_stage_pass("XBOX LIVE");
        self.auth_stage_begin("XSTS");
        tasks::stage("Checking Xbox security permissions")?;
        let xsts=self.auth_json(XSTS_AUTH,json!({"Properties":{"SandboxId":"RETAIL","UserTokens":[token]},"RelyingParty":"rp://api.minecraftservices.com/","TokenType":"JWT"})).await?;
        let uhs=xsts["DisplayClaims"]["xui"][0]["uhs"].as_str().context("Xbox profile is unavailable. Check this Microsoft account's Xbox profile and family permissions.")?;
        let xsts_token = xsts["Token"]
            .as_str()
            .context("Xbox authorization missing")?;
        self.auth_stage_pass("XSTS");
        self.auth_stage_begin("MINECRAFT SERVICES LOGIN");
        tasks::stage("Signing into Minecraft Services")?;
        let mc = self
            .auth_json(
                MINECRAFT_AUTH,
                json!({"identityToken":format!("XBL3.0 x={uhs};{xsts_token}")}),
            )
            .await?;
        let mc_token = Zeroizing::new(
            mc["access_token"]
                .as_str()
                .context("Minecraft access token missing")?
                .to_owned(),
        );
        ensure!(!mc_token.is_empty(), "Minecraft access token missing");
        let expiry = now() + mc["expires_in"].as_u64().unwrap_or(86400).clamp(1, 86400);
        self.auth_stage_pass("MINECRAFT SERVICES LOGIN");
        self.auth_stage_begin("ENTITLEMENTS");
        tasks::stage("Verifying Minecraft Java Edition ownership")?;
        let own = auth_client()?
            .get(MINECRAFT_ENTITLEMENTS)
            .bearer_auth(mc_token.as_str())
            .send()
            .await?;
        ensure!(
            own.status().is_success(),
            "{}",
            service_auth_error(MINECRAFT_ENTITLEMENTS, own.status().as_u16(), &json!({}))
        );
        let own: Value = auth_response(own).await?;
        let java_owned=has_java_ownership(&own)?;
        self.auth_stage_pass("ENTITLEMENTS");
        let microsoft_id=format!("ms-{}",hex::encode(Sha256::digest(uhs.as_bytes())));
        let mut profile_id=None;let mut username=xsts["DisplayClaims"]["xui"][0]["gtg"].as_str().filter(|s|!s.is_empty()&&s.len()<=64&&!s.chars().any(char::is_control)).unwrap_or("Microsoft account").to_string();let mut avatar=None;
        if java_owned {
            verify_ownership(&own)?;self.auth_stage_begin("MINECRAFT PROFILE");tasks::stage("Loading your Minecraft profile")?;
            let response=auth_client()?.get(MINECRAFT_PROFILE).bearer_auth(mc_token.as_str()).send().await?;
            ensure!(response.status().is_success(),"{}",service_auth_error(MINECRAFT_PROFILE,response.status().as_u16(),&json!({})));
            let profile:Value=auth_response(response).await?;let (id,name)=parse_profile(&profile)?;profile_id=Some(id.to_string());username=name.into();
            let address=profile["skins"].as_array().and_then(|rows|rows.iter().find(|v|v["state"].as_str()==Some("ACTIVE")).or(rows.first())).and_then(|skin|skin["url"].as_str());
            avatar=crate::artwork::cached_profile_head(&self.store.root,id,address).await;
            self.auth_stage_pass("MINECRAFT PROFILE");
        }
        let id=profile_id.clone().unwrap_or_else(||microsoft_id.clone());
        let verified_profile=profile_id.as_ref().map(|id|JavaIdentity{id:id.clone(),name:username.clone()});
        Ok((Account{id,username,java_owned,minecraft_profile_id:profile_id,microsoft_id:Some(microsoft_id.clone()),avatar,expires_at:expiry,last_used:now(),reauthentication_required:false,authentication_method:method},
            Tokens{microsoft_id:Some(microsoft_id),verified_profile,refresh_token:refresh.to_string(),minecraft_token:mc_token.to_string(),expires_at:expiry,client_id:Some(config.client_id.clone()),authority:Some(config.authority.clone())}))
    }
    async fn auth_json(&self, url: &str, body: Value) -> Result<SensitiveJson> {
        let body = SensitiveJson(body);
        let response = auth_client()?.post(url).json(&body.0).send().await?;
        let status = response.status();
        let payload = SensitiveJson(auth_response(response).await?);
        if !status.is_success() {
            bail!("{}", service_auth_error(url, status.as_u16(), &payload));
        }
        Ok(payload)
    }
    pub async fn account_token(&self,id:&str)->Result<(Account,String)>{let (account,token)=self.account_session(id).await?;if let Err(error)=require_java_profile(&account){drop(Zeroizing::new(token));return Err(error);}Ok((account,token))}
    pub async fn account_refresh(&self,id:&str)->Result<Account>{self.microsoft_sessions.recover().remove(id);let (account,token)=self.account_session(id).await?;drop(Zeroizing::new(token));self.changed();Ok(account)}
    pub async fn account_session(&self, id: &str) -> Result<(Account, String)> {
        SESSION_REFRESH
            .scope((), async {
                let result = self.account_token_inner(id).await;
                if result.is_err() {
                    self.auth_stage_fail();
                }
                result
            })
            .await
    }
    async fn account_token_inner(&self, id: &str) -> Result<(Account, String)> {
        let _session = self.microsoft_credentials.session().await?;
        let mut account = self
            .store
            .accounts()?
            .into_iter()
            .find(|a| a.id == id)
            .context("Account is not registered")?;
        ensure!(
            !account.reauthentication_required,
            "Microsoft Account Needs Reauthentication. Sign in again."
        );
        let cached = self.microsoft_sessions.recover().get(id).cloned();
        let mut tokens: Tokens = match cached {
            Some(tokens) => tokens,
            None => {
                *self.auth_restore_stages.recover() = crate::auth_stages::AuthStages::default();
                self.auth_stage_begin("SECURE SESSION LOAD");
                let text = match self.microsoft_credentials.read(id).await {
                    Ok(text) => text,
                    Err(error) => {
                        self.auth_stage_fail();
                        if crate::microsoft_credentials::invalid_session(&error) {
                            self.microsoft_credentials.delete(id).await?;
                            account.reauthentication_required = true;
                            self.store.put_account(&account)?;
                            self.changed();
                        }
                        return Err(error);
                    }
                };
                let mut restored: Tokens = match decode_auth(text.as_bytes()) {
                    Ok(tokens) => tokens,
                    Err(_) => {
                        self.auth_stage_fail();
                        self.microsoft_credentials.delete(id).await?;
                        account.reauthentication_required = true;
                        self.store.put_account(&account)?;
                        self.changed();
                        bail!("SECURE SESSION LOAD: Stored SPUDZWARE session is corrupt. Sign in again.");
                    }
                };
                // Even legacy short-lived bearer tokens are not trusted across a process restart.
                restored.minecraft_token.zeroize();
                restored.minecraft_token.clear();
                self.auth_stage_pass("SECURE SESSION LOAD");
                restored
            }
        };
        if tokens.minecraft_token.is_empty() || tokens.expires_at <= now() + 180 {
            self.auth_stage_begin("TOKEN REFRESH");
            let settings = self.store.settings()?;
            let config = match (&tokens.client_id, &tokens.authority) {
                (Some(client), Some(authority)) => MicrosoftConfig::registered(client, authority, ConfigSource::StoredAccount)?,
                (None, None) => MicrosoftConfig::resolve(&settings)?,
                _ => bail!("Microsoft Account Needs Reauthentication: the saved registration is incomplete. Sign in again."),
            };
            let response = auth_client()?
                .post(config.endpoint("token"))
                .form(&[
                    ("client_id", config.client_id.as_str()),
                    ("grant_type", "refresh_token"),
                    ("refresh_token", tokens.refresh_token.as_str()),
                    ("scope", SCOPE),
                ])
                .send()
                .await?;
            let status = response.status();
            let mut response: OAuthTokens = auth_response(response).await?;
            if let Some(error) = response.error.as_deref() {
                if reauthentication(error) {
                    self.auth_stage_fail();
                    self.microsoft_sessions.recover().remove(id);
                    self.microsoft_credentials.delete(id).await?;
                    account.reauthentication_required = true;
                    self.store.put_account(&account)?;
                    self.changed();
                    bail!("Microsoft Account Needs Reauthentication: Microsoft revoked or expired this session. Sign in again.");
                }
                bail!(
                    "Microsoft could not refresh this session. Try again later or sign in again."
                );
            }
            ensure!(
                status.is_success(),
                "Microsoft could not refresh this session. Try again later or sign in again."
            );
            let access = Zeroizing::new(
                response
                    .access_token
                    .take()
                    .context("The session expired. Sign in again.")?,
            );
            let refresh = rotated_refresh(response.refresh_token.take(), &tokens.refresh_token)?;
            self.auth_stage_pass("TOKEN REFRESH");
            // Preserve a rotated reusable credential even if the later game service is temporarily offline.
            tokens.refresh_token = refresh.clone();
            self.auth_stage_begin("SECURE SESSION SAVE");
            self.microsoft_credentials
                .save(
                    id,
                    Zeroizing::new(serde_json::to_string(&tokens)?),
                    tasks::check,
                )
                .await
                .map_err(|e| {
                    self.auth_stage_fail();
                    e
                })?;
            self.auth_stage_pass("SECURE SESSION SAVE");
            let (mut fresh, new_tokens) = tokio::time::timeout(
                Duration::from_secs(150),
                self.minecraft_identity(
                    &access,
                    refresh,
                    &config,
                    account.authentication_method.clone(),
                ),
            )
            .await
            .context("Minecraft session refresh timed out. Try again.")??;
            ensure!(
                fresh.id == id || tokens.microsoft_id.is_some() && new_tokens.microsoft_id==tokens.microsoft_id,
                "The refreshed account does not match the selected account"
            );
            fresh.id=account.id.clone();fresh.avatar=fresh.avatar.or(account.avatar.clone());
            self.auth_stage_begin("SECURE SESSION SAVE");
            self.microsoft_credentials
                .save(
                    id,
                    Zeroizing::new(serde_json::to_string(&new_tokens)?),
                    tasks::check,
                )
                .await
                .map_err(|e| {
                    self.auth_stage_fail();
                    e
                })?;
            self.auth_stage_pass("SECURE SESSION SAVE");
            account = fresh;
            tokens = new_tokens;
        }
        self.microsoft_sessions
            .recover()
            .insert(id.to_owned(), tokens.clone());
        account.java_owned=tokens.verified_profile.is_some();
        account.minecraft_profile_id=tokens.verified_profile.as_ref().map(|p|p.id.clone());
        if let Some(profile)=tokens.verified_profile.as_ref(){account.username=profile.name.clone();}
        account.last_used = now();
        self.store.put_account(&account)?;
        Ok((account, std::mem::take(&mut tokens.minecraft_token)))
    }
    pub async fn logout(&self, id: &str) -> Result<()> {
        ensure!(
            self.store
                .accounts()?
                .iter()
                .any(|account| account.id == id),
            "Account is not registered"
        );
        self.auth_cancel(None).await;
        let _session = self.microsoft_credentials.session().await?;
        self.microsoft_sessions.recover().remove(id);
        self.auth_stage_begin("SECURE SESSION DELETE");
        self.microsoft_credentials.delete(id).await.map_err(|e| {
            self.auth_stage_fail();
            e
        })?;
        self.auth_stage_pass("SECURE SESSION DELETE");
        *self.auth_stages.recover() = crate::auth_stages::AuthStages::default();
        self.store.remove_account(id)?;
        let mut s = self.store.settings()?;
        if s.selected_account.as_deref() == Some(id) {
            s.selected_account = None;
            self.store.put_settings(&s)?;
        }
        self.changed();
        Ok(())
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    fn device_reply(interval: u64, expires: u64, uri: &str) -> DeviceReply {
        decode_auth(format!(r#"{{"device_code":"private-device-fixture","user_code":"ABCD-EFGH","verification_uri":"{uri}","interval":{interval},"expires_in":{expires},"message":"Provider instructions"}}"#).as_bytes()).unwrap()
    }
    #[test]
    fn persistent_session_contains_no_short_lived_minecraft_bearer() {
        let token = Tokens {
            microsoft_id:None,verified_profile:None,
            refresh_token: "PRIVATE-REFRESH-FIXTURE".into(),
            minecraft_token: "PRIVATE-BEARER-FIXTURE".into(),
            expires_at: 1000,
            client_id: Some("bc47c2df-bfa1-4ae4-8968-51e5a424ac21".into()),
            authority: Some("consumers".into()),
        };
        let encoded = Zeroizing::new(serde_json::to_string(&token).unwrap());
        assert!(!encoded.contains("PRIVATE-BEARER-FIXTURE"));
        assert!(!encoded.contains("minecraft_token"));
        let restored: Tokens = decode_auth(encoded.as_bytes()).unwrap();
        assert_eq!(restored.refresh_token, "PRIVATE-REFRESH-FIXTURE");
        assert!(restored.minecraft_token.is_empty());
    }
    #[test]
    fn device_response_uses_returned_uri_interval_and_expiration_exactly() {
        for uri in [
            "https://microsoft.com/devicelogin",
            "https://login.microsoftonline.com/consumers/deviceauth",
        ] {
            let reply = device_reply(45, 1234, uri);
            assert_eq!(reply.verification_uri, uri);
            assert_eq!(validate_device_reply(&reply).unwrap(), (45, 1234));
            assert_eq!(reply.user_code, "ABCD-EFGH");
        }
        let mut reply = device_reply(2, 300, "https://microsoft.com/devicelogin");
        assert_eq!(validate_device_reply(&reply).unwrap(), (2, 300));
        reply.interval = None;
        assert_eq!(validate_device_reply(&reply).unwrap(), (5, 300));
    }
    #[test]
    fn device_response_rejects_untrusted_urls_and_invalid_timing() {
        for uri in [
            "http://microsoft.com/devicelogin",
            "https://spudzware.net/link",
            "https://microsoft.com.evil.example/devicelogin",
            "https://user@microsoft.com/devicelogin",
        ] {
            assert!(validate_device_reply(&device_reply(5, 900, uri)).is_err());
        }
        for (interval, expiry) in [(0, 900), (5, 0), (86401, 900), (5, 86401)] {
            assert!(validate_device_reply(&device_reply(
                interval,
                expiry,
                "https://microsoft.com/devicelogin"
            ))
            .is_err());
        }
        let mut reply = device_reply(5, 900, "https://microsoft.com/devicelogin");
        reply.expires_in = None;
        assert!(validate_device_reply(&reply).is_err());
    }
    #[test]
    fn pending_and_repeated_slow_down_never_lower_the_provider_interval() {
        let mut interval = 45;
        assert!(device_poll_pending("authorization_pending", &mut interval).unwrap());
        assert_eq!(interval, 45);
        assert!(device_poll_pending("slow_down", &mut interval).unwrap());
        assert_eq!(interval, 50);
        assert!(device_poll_pending("slow_down", &mut interval).unwrap());
        assert_eq!(interval, 55);
    }
    #[test]
    fn declined_expired_and_unknown_oauth_errors_are_distinct_and_safe() {
        let mut interval = 5;
        assert_eq!(
            device_poll_pending("expired_token", &mut interval)
                .unwrap_err()
                .to_string(),
            "Microsoft sign-in code expired."
        );
        assert_eq!(
            device_poll_pending("authorization_declined", &mut interval)
                .unwrap_err()
                .to_string(),
            "Microsoft sign-in was declined."
        );
        assert!(!device_poll_pending("private-error-fixture", &mut interval)
            .unwrap_err()
            .to_string()
            .contains("private-error-fixture"));
    }
    #[test]
    fn application_rejection_does_not_imply_missing_ownership() {
        let message = service_auth_error(
            MINECRAFT_AUTH,
            403,
            &json!({"message":"PRIVATE-PROVIDER-FIXTURE"}),
        );
        assert!(message.contains("Microsoft connected"));
        assert!(message.contains("approval may still be pending"));
        assert!(!message.contains("PRIVATE-PROVIDER-FIXTURE"));
    }
    #[test]
    fn entitlement_and_profile_outages_are_not_missing_ownership() {
        for url in [MINECRAFT_ENTITLEMENTS, MINECRAFT_PROFILE] {
            let unavailable =
                service_auth_error(url, 503, &json!({"message":"PRIVATE-PROVIDER-FIXTURE"}));
            assert!(unavailable.contains("Minecraft Services unavailable"));
            assert!(
                !unavailable.contains("owned") && !unavailable.contains("PRIVATE-PROVIDER-FIXTURE")
            );
            assert!(service_auth_error(url, 401, &json!({})).contains("authentication expired"));
            assert!(
                service_auth_error(url, 403, &json!({})).contains("approval may still be pending")
            );
        }
    }
    #[test]
    fn java_ownership_cannot_be_replaced_by_an_unrelated_entitlement() {
        assert!(verify_ownership(&json!({}))
            .unwrap_err()
            .to_string()
            .contains("invalid entitlement response"));
        for value in [
            json!({"items":[]}),
            json!({"items":[{"name":"unrelated_product"}]}),
        ] {
            assert_eq!(
                verify_ownership(&value).unwrap_err().to_string(),
                "Minecraft Java is not owned by this Microsoft account."
            );
        }
        for name in ["game_minecraft", "product_minecraft"] {
            assert!(verify_ownership(&json!({"items":[{"name":name}]})).is_ok());
        }
    }
    #[test]
    fn profile_requires_a_real_uuid_and_valid_java_username() {
        let value = json!({"id":"12345678123441238123123456789abc","name":"Spud_Player"});
        assert_eq!(
            parse_profile(&value).unwrap(),
            ("12345678123441238123123456789abc", "Spud_Player")
        );
        for value in [
            json!({"id":"bad","name":"Player"}),
            json!({"id":"00000000000000000000000000000000","name":"Player"}),
            json!({"id":"12345678123441238123123456789abc","name":"bad\nname"}),
            json!({"id":"12345678123441238123123456789abc","name":""}),
        ] {
            assert!(parse_profile(&value).is_err());
        }
    }
    #[test]
    fn xbox_and_xsts_errors_do_not_echo_tokens_or_provider_messages() {
        let payload = json!({"XErr":2148916233u64,"Token":"private-xbox-fixture","Message":"private-message-fixture"});
        let xbox = service_auth_error(XBOX_AUTH, 401, &payload);
        let xsts = service_auth_error(XSTS_AUTH, 403, &payload);
        assert!(xbox.contains("Xbox Live"));
        assert!(xsts.contains("XSTS") && xsts.contains("2148916233"));
        for message in [
            xbox,
            xsts,
            service_auth_error(MINECRAFT_AUTH, 403, &payload),
        ] {
            assert!(
                !message.contains("private-xbox-fixture")
                    && !message.contains("private-message-fixture")
            );
        }
    }
    async fn pending_device(app: &Arc<Launcher>, expiry: Duration) -> String {
        let mut login = app.begin_microsoft_login(None).unwrap();
        let id = login.id.clone();
        *app.auth.lock().await = Some(DeviceFlow {
            code: Zeroizing::new("private-device-fixture".into()),
            client_id: "12345678-1234-4123-8123-123456789abc".into(),
            authority: "consumers".into(),
            expires_at: now() + 900,
            interval: 5,
            next_poll: now() + 5,
            id: id.clone(),
            cancel: login.cancel.clone(),
            expiry_task: Some(expire_device_flow(Arc::downgrade(app), id.clone(), expiry)),
        });
        login.keep_pending();
        id
    }
    #[tokio::test]
    async fn device_cancel_discards_grant_and_releases_the_login_slot() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let id = pending_device(&app, Duration::from_secs(900)).await;
        app.auth_cancel(Some(&id)).await;
        assert!(app.auth.lock().await.is_none());
        assert!(app.begin_microsoft_login(None).is_ok());
    }
    #[tokio::test]
    async fn device_expiry_cleans_up_even_if_the_interface_stops_polling() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        pending_device(&app, Duration::from_millis(10)).await;
        tokio::time::timeout(Duration::from_secs(2), async {
            loop {
                if app.auth.lock().await.is_none() {
                    break;
                }
                tokio::time::sleep(Duration::from_millis(5)).await;
            }
        })
        .await
        .unwrap();
        assert!(app.begin_microsoft_login(None).is_ok());
    }
    #[tokio::test]
    async fn invalid_enabled_registration_starts_neither_login_method() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let mut settings = Settings::default();
        settings.microsoft_development_override_enabled = true;
        app.store.put_settings(&settings).unwrap();
        assert_eq!(
            app.auth_begin().await.unwrap_err().to_string(),
            crate::microsoft_config::NOT_CONFIGURED
        );
        assert_eq!(
            app.auth_browser_login(None).await.unwrap_err().to_string(),
            crate::microsoft_config::NOT_CONFIGURED
        );
        assert!(app.auth.lock().await.is_none());
        assert!(app.begin_microsoft_login(None).is_ok());
    }

    #[tokio::test]
    async fn client_download_rejects_missing_or_revoked_accounts_before_fetching() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let mut instance: Instance = serde_json::from_value(json!({
            "id":"12345678-1234-4123-8123-123456789abc","name":"Ownership fixture","minecraft":"1.21.1",
            "loader":"vanilla","loader_version":null,"status":"installing","java_major":21,"ram_mb":1024,
            "custom_java":null,"jvm_args":[],"favorite":false,"vr":false,"created_at":1,"last_played":null,
            "playtime_seconds":0,"sessions":0,"mods":[],"background":null
        })).unwrap();
        let target = root.path().join("ownership-fixture");
        let error = app
            .install_files_into(&mut instance, json!({}), target.clone(), false)
            .await
            .unwrap_err();
        assert!(error.to_string().contains("verify ownership first"));
        let account = Account {
            java_owned:true,minecraft_profile_id:None,microsoft_id:None,avatar:None,
            id: instance.id.clone(),
            username: "FixturePlayer".into(),
            expires_at: 0,
            last_used: 0,
            reauthentication_required: true,
            authentication_method: None,
        };
        app.store.put_account(&account).unwrap();
        let mut settings = app.store.settings().unwrap();
        settings.selected_account = Some(account.id.clone());
        app.store.put_settings(&settings).unwrap();
        let error = app
            .install_files_into(&mut instance, json!({}), target.clone(), false)
            .await
            .unwrap_err();
        assert!(error.to_string().contains("Needs Reauthentication"));
        assert!(!target.exists());
        assert_eq!(
            std::fs::read_dir(root.path().join("downloads"))
                .unwrap()
                .count(),
            0
        );
        assert!(app.downloads.tasks().is_empty());
    }
    #[tokio::test]
    async fn cancelled_attempt_cannot_register_after_its_window_closes() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let id = uuid::Uuid::new_v4().to_string();
        app.auth_cancel(Some(&id)).await;
        assert!(app.begin_microsoft_login(Some(&id)).is_err());
        assert!(app.begin_microsoft_login(None).is_ok());
    }
    #[tokio::test]
    async fn old_cancel_and_guard_drop_do_not_cancel_a_new_login() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let old = app.begin_microsoft_login(None).unwrap();
        app.auth_cancel(Some(&old.id)).await;
        assert!(old.check().is_err());
        let fresh = app.begin_microsoft_login(None).unwrap();
        app.auth_cancel(Some(&old.id)).await;
        drop(old);
        assert!(fresh.check().is_ok());
        assert!(app.begin_microsoft_login(None).is_err());
        drop(fresh);
        assert!(app.begin_microsoft_login(None).is_ok());
    }
    #[test]
    fn existing_account_metadata_remains_readable() {
        let account: Account = serde_json::from_value(
            json!({"id":"old-account","username":"Player","expires_at":1,"last_used":1}),
        )
        .unwrap();
        assert!(!account.reauthentication_required);
    }
    #[test]
    fn refresh_rotation_and_revoked_consent_are_handled() {
        assert_eq!(
            rotated_refresh(Some("rotated-fixture".into()), "old-fixture").unwrap(),
            "rotated-fixture"
        );
        assert_eq!(rotated_refresh(None, "old-fixture").unwrap(), "old-fixture");
        assert!(rotated_refresh(Some("".into()), "old-fixture").is_err());
        for e in [
            "invalid_grant",
            "consent_required",
            "interaction_required",
            "login_required",
        ] {
            assert!(reauthentication(e));
        }
        assert!(!reauthentication("temporarily_unavailable"));
    }
    #[test]
    fn legacy_credentials_and_new_refresh_origin_remain_readable() {
        let old: Tokens = decode_auth(
            br#"{"refresh_token":"fixture","minecraft_token":"fixture","expires_at":1}"#,
        )
        .unwrap();
        assert!(old.client_id.is_none() && old.authority.is_none());
        let new: Tokens = decode_auth(br#"{"refresh_token":"fixture","minecraft_token":"fixture","expires_at":1,"client_id":"12345678-1234-4123-8123-123456789abc","authority":"common"}"#).unwrap();
        assert_eq!(new.authority.as_deref(), Some("common"));
    }
    #[tokio::test]
    async fn bounded_credential_commit_is_not_interrupted_by_late_modal_cancel() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let login = app.begin_microsoft_login(None).unwrap();
        login.commit().unwrap();
        app.auth_cancel(Some(&login.id)).await;
        assert!(login.check().is_ok());
        drop(login);
        assert!(app.begin_microsoft_login(None).is_ok());
    }
    #[test]
    fn malformed_token_response_does_not_echo_the_response_secret() {
        let error =
            decode_auth::<OAuthTokens>(br#"{"access_token":{ "private-token-fixture":true }}"#)
                .err()
                .unwrap();
        assert!(!format!("{error:#}").contains("private-token-fixture"));
    }
}

#[cfg(test)] mod posttest_accounts {
 use super::*;
 fn record(id:&str,owned:bool,profile:Option<String>)->Account{Account{id:id.into(),username:if owned{"Player_1"}else{"Microsoft account"}.into(),java_owned:owned,minecraft_profile_id:profile,microsoft_id:Some("ms-verified-subject".into()),avatar:None,expires_at:now()+3600,last_used:now(),reauthentication_required:false,authentication_method:Some(MicrosoftAuthMethod::DeviceCode)}}
 fn token(profile:Option<JavaIdentity>)->Tokens{Tokens{refresh_token:"PRIVATE-REFRESH-FIXTURE".into(),minecraft_token:"PRIVATE-MINECRAFT-FIXTURE".into(),expires_at:now()+3600,client_id:Some("bc47c2df-bfa1-4ae4-8968-51e5a424ac21".into()),authority:Some("consumers".into()),microsoft_id:Some("ms-verified-subject".into()),verified_profile:profile}}
 #[tokio::test] async fn non_owner_keeps_a_connected_secure_session_but_play_is_blocked(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().into()).unwrap();let account=record("ms-local-account",false,None);app.store.put_account(&account).unwrap();app.microsoft_sessions.recover().insert(account.id.clone(),token(None));let (connected,bearer)=app.account_session(&account.id).await.unwrap();drop(Zeroizing::new(bearer));assert!(!connected.java_owned);assert!(connected.minecraft_profile_id.is_none());assert!(connected.expires_at>now());assert!(!connected.reauthentication_required);let failure=app.account_token(&account.id).await.unwrap_err().to_string();assert!(failure.contains("ownership is required to play"));assert_eq!(app.store.accounts().unwrap().len(),1);assert!(!app.store.accounts().unwrap()[0].reauthentication_required);}
 #[tokio::test] async fn writable_public_profile_cannot_fabricate_entitlement_or_java_uuid(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().into()).unwrap();let account=record("ms-non-owner",true,Some(uuid::Uuid::new_v4().simple().to_string()));app.store.put_account(&account).unwrap();app.microsoft_sessions.recover().insert(account.id.clone(),token(None));assert!(app.account_token(&account.id).await.is_err());let public=app.store.accounts().unwrap().remove(0);assert!(!public.java_owned);assert!(public.minecraft_profile_id.is_none());}
 #[tokio::test] async fn java_owner_uses_real_verified_profile_even_with_a_stable_microsoft_record_id(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().into()).unwrap();let profile=uuid::Uuid::new_v4().simple().to_string();let account=record("ms-existing-connected-account",true,Some(profile.clone()));app.store.put_account(&account).unwrap();app.microsoft_sessions.recover().insert(account.id.clone(),token(Some(JavaIdentity{id:profile.clone(),name:"Player_1".into()})));let (verified,bearer)=app.account_token(&account.id).await.unwrap();assert!(verified.java_owned);assert_eq!(verified.id,account.id);assert_eq!(verified.minecraft_profile_id.as_deref(),Some(profile.as_str()));assert_ne!(verified.id,profile);assert!(!bearer.is_empty());drop(Zeroizing::new(bearer));}
 #[test] fn a_valid_negative_entitlement_is_distinct_from_malformed_or_bedrock_only(){assert!(!has_java_ownership(&json!({"items":[]})).unwrap());assert!(!has_java_ownership(&json!({"items":[{"name":"product_minecraft_bedrock"}]})).unwrap());assert!(has_java_ownership(&json!({})).is_err());assert!(has_java_ownership(&json!({"items":[{"name":"game_minecraft"}]})).unwrap());}
}
