//! Dependency proofs come from completed installer work, never progress-label text.
use anyhow::{ensure, Result};
use serde::{Deserialize, Serialize};

#[derive(Clone, Serialize, Deserialize)]
pub struct Component { pub id: String, pub name: String, pub status: String, pub reused: bool }
#[derive(Clone, Serialize, Deserialize)]
pub struct Installation {
    pub fingerprint: String, pub state: String, pub components: Vec<Component>,
    pub current: Option<String>, pub validation_done: u64, pub validation_total: u64,
}
impl Installation {
    pub fn runtime(fingerprint: String, vr: bool) -> Self {
        let mut rows = vec![("prepare", "Prepare installation"), ("java", "Java runtime"),
            ("minecraft", "Minecraft client"), ("loader", "Selected loader"),
            ("libraries", "Minecraft libraries"), ("natives", "Native libraries"),
            ("assets", "Game assets")];
        if vr { rows.push(("vr", "Vivecraft and VR configuration")); }
        rows.extend([("configure", "Configure installation"), ("validate", "Validate installation")]);
        Self::new(fingerprint, &rows)
    }
    pub fn server(fingerprint: String) -> Self {
        Self::new(fingerprint, &[("prepare","Prepare server"),("server","Install Minecraft and selected loader"),
            ("configure","Configure server"),("world","Prepare world"),("address","Connect SPUDZWARE address")])
    }
    fn new(fingerprint: String, rows: &[(&str,&str)]) -> Self {
        Self { fingerprint, state:"PREPARING".into(), current:None, validation_done:0, validation_total:0,
            components:rows.iter().map(|(id,name)|Component{id:(*id).into(),name:(*name).into(),status:"QUEUED".into(),reused:false}).collect() }
    }
    pub fn begin(&mut self, id: &str) -> Result<()> {
        ensure!(self.current.is_none(), "A required installation component is still active");
        let at=self.components.iter().position(|c|c.id==id).ok_or_else(||anyhow::anyhow!("Unknown installation component"))?;
        ensure!(self.components[..at].iter().all(|c|c.status=="COMPLETE"), "Required components must finish before {id}");
        ensure!(self.components[at].status!="COMPLETE", "Installation component already completed");
        self.components[at].status=if id=="validate" {"VERIFYING"} else {"INSTALLING"}.into();
        self.state=if id=="validate" {"VALIDATING"} else if id=="prepare" {"PREPARING"} else {"INSTALLING"}.into(); self.current=Some(id.into()); Ok(())
    }
    pub fn complete(&mut self, id:&str, reused:bool) -> Result<()> {
        ensure!(self.current.as_deref()==Some(id), "Only the active component can complete");
        let c=self.components.iter_mut().find(|c|c.id==id).unwrap(); c.status="COMPLETE".into(); c.reused=reused;
        self.current=None;
        if self.components.iter().all(|c|c.status=="COMPLETE") {self.state="READY".into();}
        Ok(())
    }
    pub fn stop(&mut self, paused:bool) {
        self.state=if paused {"PAUSED"} else if self.current.as_deref()==Some("validate") {"REPAIR REQUIRED"} else {"FAILED"}.into();
        if let Some(id)=self.current.take(){if let Some(c)=self.components.iter_mut().find(|c|c.id==id){c.status=if paused{"PAUSED"}else{"FAILED"}.into();}}
    }
    /// Transfer state comes from the downloader, never a translated progress label.
    pub fn transferring(&mut self, active:bool) {
        if let Some(id)=self.current.as_deref() {
            if id!="validate" {
                if let Some(c)=self.components.iter_mut().find(|c|c.id==id) {
                    c.status=if active {"DOWNLOADING"} else {"INSTALLING"}.into();
                    self.state=if active {"DOWNLOADING"} else if id=="prepare" {"PREPARING"} else {"INSTALLING"}.into();
                }
            }
        }
    }
    pub fn stopped(&mut self, status:&str) {
        if matches!(status,"paused"|"cancelled"|"interrupted") {
            self.state=status.to_uppercase();
            if let Some(id)=self.current.take(){if let Some(c)=self.components.iter_mut().find(|c|c.id==id){c.status=self.state.clone();}}
        } else {self.stop(false);}
    }
}
#[cfg(test)] mod tests {
    use super::*;
    #[test] fn every_configuration_requires_java_and_all_components_before_validation(){
        for version in ["26.3","26.2","26.1.2","1.21.11","1.21.10","1.21.9","1.21.8","1.21.1","1.20.1","1.19.2","snapshot"] {
            for loader in ["vanilla","fabric","quilt","forge","neoforge"] {for vr in [false,true]{
                let mut s=Installation::runtime(format!("{version}/{loader}/{vr}"),vr);
                assert!(s.begin("validate").is_err());
                for id in s.components.iter().map(|c|c.id.clone()).collect::<Vec<_>>() {
                    s.begin(&id).unwrap(); assert!(s.begin("validate").is_err()); s.complete(&id,id=="java").unwrap();
                    assert_eq!(s.state=="READY",id=="validate");
                }
            }}
        }
    }
    #[test] fn failures_and_interruption_clear_active_work(){
        let mut s=Installation::runtime("x".into(),false);s.begin("prepare").unwrap();s.stop(true);
        assert_eq!(s.state,"PAUSED"); assert!(s.current.is_none());
        for c in &mut s.components {c.status="COMPLETE".into();}s.components.last_mut().unwrap().status="QUEUED".into();
        s.begin("validate").unwrap();s.stop(false);assert_eq!(s.state,"REPAIR REQUIRED");assert!(s.current.is_none());
    }
}
