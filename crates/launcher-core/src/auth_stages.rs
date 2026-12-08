//! Public, token-free stage results. Provider payloads never enter this record.
use serde::Serialize;
use std::collections::BTreeMap;
#[derive(Serialize, Clone)]
pub(crate) struct AuthStages {
    pub current: Option<&'static str>,
    pub results: BTreeMap<&'static str, &'static str>,
}
impl Default for AuthStages {
    fn default() -> Self {
        Self {
            current: None,
            results: [
                "MICROSOFT OAUTH",
                "XBOX LIVE",
                "XSTS",
                "MINECRAFT SERVICES LOGIN",
                "ENTITLEMENTS",
                "MINECRAFT PROFILE",
                "SECURE SESSION SAVE",
                "SECURE SESSION LOAD",
                "TOKEN REFRESH",
                "SECURE SESSION DELETE",
            ]
            .into_iter()
            .map(|x| (x, "NOT RUN"))
            .collect(),
        }
    }
}
impl AuthStages {
    pub fn begin(&mut self, stage: &'static str) {
        self.current = Some(stage);
        self.results.insert(stage, "NOT RUN");
    }
    pub fn pass(&mut self, stage: &'static str) {
        self.results.insert(stage, "PASS");
    }
    pub fn fail(&mut self) {
        if let Some(stage) = self.current {
            self.results.insert(stage, "FAIL");
        }
    }
}
