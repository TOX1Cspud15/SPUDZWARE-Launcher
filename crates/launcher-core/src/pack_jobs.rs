//! Durable pack lifecycle; the library record exists before any managed network work.
use crate::{model::*,pack_workflow::{self,ImportOptions,PackPreview,StagedPack},packs::PackFile,security::*,tasks,Launcher};
use anyhow::{ensure,Context,Result};
use serde::{Serialize,Deserialize};
use serde_json::{json,Value};
use std::{fs,path::{Path,PathBuf}};

#[derive(Clone,Serialize,Deserialize)]
pub struct PackJob {
 pub instance_id:String,pub state:String,pub sha256:String,pub options:ImportOptions,
 pub preview:PackPreview,pub staging:Option<String>,pub checks:Vec<Check>,pub error:Option<String>,
 #[serde(default)]pub resolutions:Vec<crate::mods::ResolutionRemoval>,
 pub updated:u64,
}
impl Launcher {
 pub(crate) fn installed_modpack(&self, instance: &Instance) -> Result<bool> {
  if instance.vr { return Ok(false); }
  let path = self.pack_job_file(&instance.id)?;
  if path.try_exists()? {
   let job: PackJob = serde_json::from_slice(&read_metadata(&path)?)?;
   return Ok(job.instance_id == instance.id && job.state == "ready");
  }
  // Packs imported before installation jobs had an inventory in the game folder.
  let game = self.store.game(&instance.id)?;
  Ok(pack_workflow::read_record(&game, instance).is_ok())
 }
 pub(crate) fn pack_pending(&self,id:&str)->Result<bool>{let path=self.pack_job_file(id)?;if !path.exists(){return Ok(false);}let job:PackJob=serde_json::from_slice(&read_metadata(&path)?)?;Ok(job.state!="ready")}
 pub(crate) fn pack_state(&self,id:&str,state:&str)->Result<()>{let mut job:PackJob=serde_json::from_slice(&read_metadata(&self.pack_job_file(id)?)?)?;job.state=state.into();job.updated=now();self.save_pack_job(&job)?;let mut i=self.store.instance(id)?;i.status=state.into();self.store.put_instance(&i)?;self.changed();Ok(())}

 fn pack_job_file(&self,id:&str)->Result<PathBuf>{Ok(self.store.instance_dir(id)?.join("pack-install.json"))}
 pub fn pack_job_status(&self,id:&str)->Result<Option<PackJob>>{
  self.store.instance(id)?;
  if !self.pack_job_file(id)?.try_exists()?{return Ok(None);}
  self.pack_job(id).map(Some)
 }
 pub fn pack_job(&self,id:&str)->Result<PackJob>{
  let mut job:PackJob=serde_json::from_slice(&read_metadata(&self.pack_job_file(id)?)?)?;
  ensure!(job.instance_id==id,"Saved installation identity mismatch");
  if ["setting_up","downloading","installing","resolving","validating","cancelling","pausing"].contains(&job.state.as_str()) && !self.tasks.list().iter().any(|t|t.instance_id.as_deref()==Some(id)&&["running","cancelling"].contains(&t.status.as_str())){
   job.state="interrupted".into();job.error=Some("The previous worker ended. Resume to reuse verified cached files.".into());self.save_pack_job(&job)?;
   let mut i=self.store.instance(id)?;if i.status!="ready"{i.status="interrupted".into();self.store.put_instance(&i)?;}
  }Ok(job)
 }
 pub(crate) fn save_pack_job(&self,job:&PackJob)->Result<()>{atomic_write(&self.pack_job_file(&job.instance_id)?,&serde_json::to_vec_pretty(job)?)?;Ok(())}
 fn pack_input(&self,id:&str)->Result<PathBuf>{Ok(self.store.instance_dir(id)?.join("pack-source.archive"))}
 fn retained_stage(&self,job:&PackJob)->Result<Option<PathBuf>>{
  let Some(name)=job.staging.as_deref()else{return Ok(None)};
  let suffix=name.strip_prefix("pack-").context("Invalid saved installation staging path")?;uuid::Uuid::parse_str(suffix)?;
  let root=self.store.root.join("downloads");let path=safe_join(&root,name)?;
  if path.exists(){ensure!(!fs::symlink_metadata(&path)?.file_type().is_symlink(),"Staging links are not allowed");}
  Ok(Some(path))
 }
 fn clean_pack_stage(&self,job:&mut PackJob)->Result<()>{if let Some(path)=self.retained_stage(job)?{if path.exists(){fs::remove_dir_all(path)?;}}job.staging=None;Ok(())}
 pub fn pack_begin(&self,path:&Path,name:Option<&str>,mut options:ImportOptions)->Result<Instance>{
  let preview=pack_workflow::inspect_pack(path,false)?.preview;
  ensure!(options.sha256.as_deref()==Some(preview.sha256.as_str()),"The pack changed. Review the current file before creating an instance.");
  ensure!(preview.warnings.is_empty()||options.confirmed,"Review the pack warnings first");
  ensure!(preview.errors.iter().all(|e|e.contains(" does not support the ")&&e.ends_with(" loader.")||e.contains(" is incompatible with Minecraft ")),"This archive has blocking inspection errors. Review it before creating an install.");
  ensure!(preview.errors.is_empty()||options.confirmed,"Confirm staging the known compatibility conflicts for review; no removal is automatic");
  let minecraft=preview.minecraft.clone().or(options.minecraft.clone()).context("Choose the pack's Minecraft version")?;
  let loader=preview.loader.clone().or(options.loader.clone()).context("Choose the pack's loader")?;
  if let Some(chosen)=&options.minecraft{ensure!(*chosen==minecraft,"Pack Minecraft version is authoritative");}
  if let Some(chosen)=&options.loader{ensure!(*chosen==loader,"Pack loader is authoritative");}
  if let (Some(known),Some(chosen))=(&preview.loader_version,&options.loader_version){ensure!(known==chosen,"Pack loader version is authoritative");}
  let name=name.unwrap_or(&preview.name).trim();ensure!(!name.is_empty()&&name.chars().count()<=64&&!name.chars().any(char::is_control),"Choose an instance name of 1–64 characters");
  let ram=self.store.settings()?.default_ram_mb;self.validate_ram(ram)?;
  let i=Instance{id:uuid::Uuid::new_v4().to_string(),name:name.into(),minecraft,loader,loader_version:preview.loader_version.clone().or(options.loader_version.clone()),status:"setting_up".into(),java_major:8,ram_mb:ram,custom_java:None,jvm_args:Vec::new(),favorite:false,vr:false,created_at:now(),last_played:None,playtime_seconds:0,sessions:0,mods:Vec::new(),background:None};
  options.instance_id=Some(i.id.clone());let mut job=PackJob{instance_id:i.id.clone(),state:"setting_up".into(),sha256:preview.sha256.clone(),options,preview,staging:None,checks:Vec::new(),error:None,resolutions:Vec::new(),updated:now()};
  self.store.put_instance(&i)?;self.save_pack_job(&job)?;
  let mut settings=self.store.settings()?;settings.selected_instance=Some(i.id.clone());self.store.put_settings(&settings)?;
  if let Some(t)=tasks::current(){t.bind(&i.id);}
  self.changed();
  if let Err(error)=atomic_copy(path,&self.pack_input(&i.id)?){job.state="failed".into();job.error=Some(redact(&format!("{error:#}"),&[]));self.save_pack_job(&job)?;let mut failed=i.clone();failed.status="failed".into();self.store.put_instance(&failed)?;self.changed();return Err(error);}
  Ok(i)
 }
 pub async fn pack_import_options(&self,path:&Path,name:Option<&str>,options:ImportOptions)->Result<Instance>{
  let i=if let Some(id)=options.instance_id.as_deref(){let job=self.pack_job(id)?;ensure!(job.sha256==crate::safe_archive::sha256(path)?,"Resume pack checksum mismatch");self.store.instance(id)?}else{self.pack_begin(path,name,options)?};
  self.pack_resume(&i.id).await
 }
 pub async fn pack_resume(&self,id:&str)->Result<Instance>{
  let result=self.pack_resume_work(id).await;
  if let Err(error)=&result{if let Ok(raw)=read_metadata(&self.pack_job_file(id)?){if let Ok(mut job)=serde_json::from_slice::<PackJob>(&raw){if !["ready","paused","cancelled","needs_attention","failed"].contains(&job.state.as_str()){let task=tasks::current();job.state=if task.as_ref().is_some_and(|t|t.is_paused()){"paused"}else if task.as_ref().is_some_and(|t|t.is_cancelled()){"cancelled"}else{"failed"}.into();job.error=Some(redact(&format!("{error:#}"),&[]));self.save_pack_job(&job)?;let mut i=self.store.instance(id)?;if i.status!="ready"{i.status=job.state;self.store.put_instance(&i)?;}self.changed();}}}}
  result
 }
 async fn pack_resume_work(&self,id:&str)->Result<Instance>{
  let _lock=self.lock(id).await;self.ensure_stopped(id)?;
  let mut job=self.pack_job(id)?;let mut instance=self.store.instance(id)?;
  ensure!(job.state!="ready" && instance.status!="ready","This pack is already ready. Open the same instance.");
  if let Some(task)=tasks::current(){task.bind(id);}
  let source=self.pack_input(id)?;ensure!(crate::safe_archive::sha256(&source)?==job.sha256,"The saved pack changed; review it again before retrying");
  // Committed files are never discarded by an import retry. Only finish their integrity check.
  if self.store.game(id)?.exists(){self.verify_runtime(&instance,true)?;instance.status="ready".into();self.store.put_instance(&instance)?;job.state="ready".into();job.error=None;self.save_pack_job(&job)?;self.changed();return Ok(instance);}
  self.clean_pack_stage(&mut job)?;job.state="installing".into();job.error=None;job.updated=now();self.save_pack_job(&job)?;
  instance.status="installing".into();self.store.put_instance(&instance)?;self.changed();
  self.cache_pack_artwork(id,&source).await?;
  let result=self.pack_import_existing(&source,instance,job.options.clone()).await;
  let mut job:PackJob=serde_json::from_slice(&read_metadata(&self.pack_job_file(id)?)?)?;
  job.updated=now();
  match &result{
   Ok(_)=>{job.state="ready".into();job.error=None;self.clean_pack_stage(&mut job)?;},
   Err(error)=>{
    let task=tasks::current();let stopped=task.as_ref().is_some_and(|t|t.is_cancelled());
    if stopped{job.state=if task.is_some_and(|t|t.is_paused()){ "paused" }else{ "cancelled" }.into();self.clean_pack_stage(&mut job)?;}
    else if job.state!="needs_attention"{job.state="failed".into();}
    job.error=Some(redact(&format!("{error:#}"),&[]));let mut i=self.store.instance(id)?;
    if i.status!="ready"{i.status=job.state.clone();self.store.put_instance(&i)?;}
   }
  }
  self.save_pack_job(&job)?;self.changed();result
 }
 pub(crate) fn retain_pack_attention(&self,id:&str,pack:&StagedPack,checks:&[Check])->Result<()>{
  let mut job:PackJob=serde_json::from_slice(&read_metadata(&self.pack_job_file(id)?)?)?;
  job.state="needs_attention".into();job.checks=checks.to_vec();job.staging=Some(pack.stage.0.file_name().context("Staging name missing")?.to_string_lossy().into());job.updated=now();self.save_pack_job(&job)?;
  atomic_write(&pack.stage.0.join("pack-references.json"),&serde_json::to_vec(&pack.references)?)?;
  if let Some(t)=tasks::current(){t.waiting("needs_attention");}Ok(())
 }
 pub fn pack_job_control(&self,id:&str,action:&str)->Result<Value>{
  ensure!(["pause","cancel","remove"].contains(&action),"Unknown install action");let mut job=self.pack_job(id)?;
  ensure!(job.state!="ready","Ready instances are not cancelled or removed by install controls");
  if let Some(active)=self.tasks.list().into_iter().find(|t|t.instance_id.as_deref()==Some(id)&&["running","cancelling"].contains(&t.status.as_str())){
   ensure!(action!="remove","Cancel the active worker before removing its job");
   if action=="pause"{self.tasks.pause(&active.id)?;}else{self.tasks.cancel(&active.id)?;}
   return Ok(json!({"state":if action=="pause"{"pausing"}else{"cancelling"}}));
  }
  self.clean_pack_stage(&mut job)?;
  if action=="remove"{fs::remove_file(self.pack_job_file(id)?)?;let source=self.pack_input(id)?;if source.exists(){fs::remove_file(source)?;}}
  else{job.state=if action=="pause"{"paused"}else{"cancelled"}.into();job.error=None;job.updated=now();self.save_pack_job(&job)?;}
  let mut instance=self.store.instance(id)?;instance.status=if action=="remove"{"incomplete"}else{&job.state}.into();self.store.put_instance(&instance)?;self.changed();Ok(json!({"state":instance.status}))
 }
 pub(crate) fn apply_saved_pack_decisions(&self,id:&str,game:&Path)->Result<()>{
  let job:PackJob=serde_json::from_slice(&read_metadata(&self.pack_job_file(id)?)?)?;
  for removal in job.resolutions{let path=safe_join(game,&removal.path)?;if path.exists()&&crate::safe_archive::sha256(&path)?==removal.sha256{fs::remove_file(path)?;}}
  Ok(())
 }
 pub fn pack_resolve_preview(&self,id:&str)->Result<Value>{
  let job=self.pack_job(id)?;ensure!(job.state=="needs_attention","Review the current complete staged pack first");
  let stage=self.retained_stage(&job)?.context("The staged pack is unavailable. Resume its verified download first.")?;
  let game=stage.join("instance/.minecraft");let instance=self.store.instance(id)?;
  let mut proposal=crate::mods::resolution(&game,&instance)?;for removal in &mut proposal.removals{if let Some(art)=self.content_art_association(id,"mod",removal.path.strip_prefix("mods/").unwrap_or(&removal.path)){removal.project_id=art.project_id;removal.version_id=art.version_id;}}
  let inventory=pack_workflow::inventory(&game)?;
  let value=json!({"proposal":proposal,"inventory":inventory,"packSha256":job.sha256});
  atomic_write(&stage.join("resolution-proposal.json"),&serde_json::to_vec(&value)?)?;
  Ok(json!({"recommended":proposal.recommended,"removals":proposal.removals,"remaining":proposal.remaining,"notice":proposal.notice,"facts":proposal.facts,"token":crate::safe_archive::sha256(&stage.join("resolution-proposal.json"))?}))
 }
 pub fn pack_resolve_apply(&self,id:&str,token:&str)->Result<Value>{
  let mut job=self.pack_job(id)?;ensure!(job.state=="needs_attention","The installation state changed. Review it again");
  let stage=self.retained_stage(&job)?.context("Staging unavailable")?;let path=stage.join("resolution-proposal.json");
  ensure!(crate::safe_archive::sha256(&path)?==token,"Resolution changed. Review the new proposal before applying");
  let saved:Value=serde_json::from_slice(&read_metadata(&path)?)?;let proposal:crate::mods::Resolution=serde_json::from_value(saved["proposal"].clone())?;
  ensure!(proposal.recommended && !proposal.removals.is_empty(),"Automatic resolution is not recommended. Manual review is required");
  let game=stage.join("instance/.minecraft");ensure!(serde_json::to_value(pack_workflow::inventory(&game)?)?==saved["inventory"],"Staged content changed. Calculate a fresh resolution first");
  let instance=self.store.instance(id)?;let mut moved=Vec::new();let quarantine=stage.join("resolution-removed");fs::create_dir_all(&quarantine)?;
  let result=(||->Result<()>{for removal in &proposal.removals{pack_workflow::approved(&removal.path)?;ensure!(removal.path.starts_with("mods/"),"Only reviewed mod removals are supported");let from=safe_join(&game,&removal.path)?;ensure!(crate::safe_archive::sha256(&from)?==removal.sha256,"A removal file changed");let to=quarantine.join(from.file_name().context("Missing mod filename")?);ensure!(!to.exists(),"A resolution transaction already exists");fs::rename(&from,&to)?;moved.push((from,to));}
   let checks=crate::mods::scan(&game,&instance)?;ensure!(!checks.iter().any(|c|c.level=="error"),"The proposed removal would leave unresolved dependencies");
   let references:Vec<PackFile>=serde_json::from_slice(&read_metadata(&stage.join("pack-references.json"))?)?;
   for reference in references{let path=safe_join(&game,&reference.path)?;if proposal.removals.iter().any(|r|r.path==reference.path){continue;}ensure!(path.is_file()&&fs::metadata(&path)?.len()==reference.size,"A required staged file is missing");verify(&path,&reference.hashes)?;}
   for mut removal in proposal.removals.clone(){removal.timestamp=now();job.resolutions.push(removal);}job.checks=checks;job.state="paused".into();job.error=None;self.save_pack_job(&job)?;Ok(())})();
  if let Err(error)=result{for (from,to) in moved.into_iter().rev(){fs::rename(to,from)?;}return Err(error);}
  // The original archive and completed instance/world directories are untouched.
  fs::remove_dir_all(quarantine)?;let mut i=instance;i.status="paused".into();self.store.put_instance(&i)?;self.changed();Ok(json!({"state":"paused","notice":"Resolution applied to staging. Resume to finish verification and promotion."}))
 }
}

#[cfg(test)] mod posttest_tests {
 use super::*;use std::{io::{Cursor,Write},sync::Arc};
 fn jar(id:&str,loader:&str,depends:Value)->Vec<u8>{let mut z=zip::ZipWriter::new(Cursor::new(Vec::new()));if loader=="fabric"{z.start_file("fabric.mod.json",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(json!({"schemaVersion":1,"id":id,"version":"1.0.0","depends":depends}).to_string().as_bytes()).unwrap();}else{z.start_file("META-INF/mods.toml",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(format!("modLoader=\"javafml\"\nloaderVersion=\"[47,)\"\n[[mods]]\nmodId=\"{id}\"\nversion=\"1.0.0\"\n").as_bytes()).unwrap();}z.finish().unwrap().into_inner()}
 fn fixture(root:&Path)->(PathBuf,ImportOptions){let p=root.join("test.mrpack");let mut z=zip::ZipWriter::new(fs::File::create(&p).unwrap());z.start_file("modrinth.index.json",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(json!({"formatVersion":1,"game":"minecraft","versionId":"1","name":"Fixture","dependencies":{"minecraft":"1.20.1","forge":"47.4.10"},"files":[]}).to_string().as_bytes()).unwrap();z.start_file("overrides/mods/chunksfadein.jar",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(&jar("chunksfadein","fabric",json!({"minecraft":"1.20.1"}))).unwrap();z.finish().unwrap();let options=ImportOptions{sha256:Some(crate::safe_archive::sha256(&p).unwrap()),confirmed:true,..Default::default()};(p,options)}
 fn app(root:&Path)->Arc<Launcher>{Launcher::new(root.join("launcher")).unwrap()}
 #[test] fn instance_is_registered_before_runtime_or_network_and_survives_restart(){let temp=tempfile::tempdir().unwrap();let (pack,options)=fixture(temp.path());let a=app(temp.path());let i=a.pack_begin(&pack,None,options).unwrap();assert_eq!(a.store.instances().unwrap().len(),1);assert_eq!(i.status,"setting_up");assert_eq!(a.store.instances().unwrap()[0].status,"setting_up");assert!(!a.store.game(&i.id).unwrap().exists());assert!(a.pack_input(&i.id).unwrap().is_file());drop(a);let b=app(temp.path());assert_eq!(b.store.instances().unwrap()[0].id,i.id);assert_eq!(b.pack_job(&i.id).unwrap().state,"interrupted");assert_eq!(b.store.instances().unwrap()[0].status,"interrupted");assert_eq!(b.store.instances().unwrap().len(),1);}
 #[test] fn cancel_and_remove_never_delete_completed_world_files_or_shared_cache(){let temp=tempfile::tempdir().unwrap();let (pack,options)=fixture(temp.path());let a=app(temp.path());let i=a.pack_begin(&pack,None,options).unwrap();let game=a.store.game(&i.id).unwrap();fs::create_dir_all(game.join("saves/important")).unwrap();fs::write(game.join("saves/important/level.dat"),b"WORLD").unwrap();let cache=a.store.root.join("cache/verified-object");fs::write(&cache,b"VERIFIED").unwrap();a.pack_job_control(&i.id,"cancel").unwrap();a.pack_job_control(&i.id,"remove").unwrap();assert_eq!(fs::read(game.join("saves/important/level.dat")).unwrap(),b"WORLD");assert_eq!(fs::read(cache).unwrap(),b"VERIFIED");assert_eq!(a.store.instances().unwrap()[0].status,"incomplete");}
 #[test] fn dedicated_pack_cannot_bypass_import_using_generic_runtime_repair(){let temp=tempfile::tempdir().unwrap();let (pack,options)=fixture(temp.path());let a=app(temp.path());let i=a.pack_begin(&pack,None,options).unwrap();assert!(a.pack_pending(&i.id).unwrap());}
 #[test] fn forge_resolution_is_read_only_and_removes_only_actual_wrong_loader(){let temp=tempfile::tempdir().unwrap();let game=temp.path();fs::create_dir(game.join("mods")).unwrap();let bad=jar("chunksfadein","fabric",json!({"minecraft":"1.20.1"}));fs::write(game.join("mods/chunksfadein.jar"),&bad).unwrap();fs::write(game.join("mods/compatible.jar"),jar("compatible","forge",json!({}))).unwrap();let mut i=crate::model::test_instance();i.minecraft="1.20.1".into();i.loader=Loader::Forge;i.loader_version=Some("47.4.10".into());let plan=crate::mods::resolution(game,&i).unwrap();assert!(plan.recommended,"{}",plan.notice);assert_eq!(plan.removals.len(),1);assert_eq!(plan.removals[0].mod_id,"chunksfadein");assert_eq!(fs::read(game.join("mods/chunksfadein.jar")).unwrap(),bad);assert_eq!(plan.remaining,1);}
 #[test] fn resolution_removes_required_dependents_instead_of_leaving_orphans(){let temp=tempfile::tempdir().unwrap();let game=temp.path();fs::create_dir(game.join("mods")).unwrap();fs::write(game.join("mods/wrong.jar"),jar("wrong","forge",json!({}))).unwrap();fs::write(game.join("mods/dependent.jar"),jar("dependent","fabric",json!({"wrong":"*"}))).unwrap();fs::write(game.join("mods/kept.jar"),jar("kept","fabric",json!({}))).unwrap();let mut i=crate::model::test_instance();i.loader=Loader::Fabric;let plan=crate::mods::resolution(game,&i).unwrap();assert!(!plan.recommended,"Removing two of three pack files needs manual review");assert_eq!(plan.removals.len(),2);let names:Vec<_>=plan.removals.iter().map(|r|r.mod_id.as_str()).collect();assert!(names.contains(&"dependent")&&names.contains(&"wrong"));assert_eq!(plan.remaining,1);}
 #[test] fn legitimate_override_paths_are_accepted_but_executable_escape_and_credentials_are_not(){for path in ["defaultconfigs/a.toml","config/a.json","kubejs/client_scripts/a.js","scripts/start.zs","patchouli_books/manual/book.json","client-overrides/options.txt"]{if !path.starts_with("client-overrides/"){assert!(pack_workflow::approved(path).is_ok(),"{path}");}}for path in ["../x","/etc/passwd","config/x.exe","launcher/source.rs","credentials/token.json"]{assert!(pack_workflow::approved(path).is_err(),"{path}");}}
 #[test] fn resolution_requires_explicit_current_proposal_and_changes_staging_only(){
  let temp=tempfile::tempdir().unwrap();let (archive,options)=fixture(temp.path());let a=app(temp.path());let i=a.pack_begin(&archive,None,options).unwrap();
  let stage=crate::safe_archive::Stage::new(&a.store.root,"pack").unwrap();let game=stage.0.join("instance/.minecraft");fs::create_dir_all(game.join("mods")).unwrap();
  fs::write(game.join("mods/chunksfadein.jar"),jar("chunksfadein","fabric",json!({}))).unwrap();fs::write(game.join("mods/compatible.jar"),jar("compatible","forge",json!({}))).unwrap();
  fs::write(stage.0.join("pack-references.json"),b"[]").unwrap();let mut job=a.pack_job(&i.id).unwrap();job.state="needs_attention".into();job.staging=Some(stage.0.file_name().unwrap().to_string_lossy().into());a.save_pack_job(&job).unwrap();let stage_path=stage.persist();
  let proposal=a.pack_resolve_preview(&i.id).unwrap();assert!(game.join("mods/chunksfadein.jar").exists());assert!(a.pack_resolve_apply(&i.id,"unapproved").is_err());
  a.pack_resolve_apply(&i.id,proposal["token"].as_str().unwrap()).unwrap();assert!(!game.join("mods/chunksfadein.jar").exists());assert!(game.join("mods/compatible.jar").exists());assert_eq!(crate::safe_archive::sha256(&archive).unwrap(),job.sha256);
  let saved=a.pack_job(&i.id).unwrap();assert_eq!(saved.resolutions.len(),1);assert!(saved.resolutions[0].timestamp>0);assert_eq!(saved.state,"paused");assert!(!a.store.game(&i.id).unwrap().exists());assert!(stage_path.is_dir());
 }
 #[test] fn genuine_top_level_duplicates_remain_detected(){let temp=tempfile::tempdir().unwrap();fs::create_dir(temp.path().join("mods")).unwrap();for name in ["one.jar","two.jar"]{fs::write(temp.path().join("mods").join(name),jar("duplicate","fabric",json!({}))).unwrap();}let mut i=crate::model::test_instance();i.loader=Loader::Fabric;let checks=crate::mods::scan(temp.path(),&i).unwrap();assert!(checks.iter().any(|c|c.title=="MOD CONFLICT"));}
}
#[cfg(test)] mod posttest_worker_tests {
 use super::*;use std::{collections::BTreeMap,time::Duration};use tokio::{io::{AsyncReadExt,AsyncWriteExt},net::TcpListener};
 #[tokio::test] async fn pause_aborts_a_real_inflight_transfer_and_resume_reuses_the_same_instance(){
  let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().to_path_buf()).unwrap();let mut instance=crate::model::test_instance();instance.id=uuid::Uuid::new_v4().to_string();app.store.put_instance(&instance).unwrap();
  let server=TcpListener::bind("127.0.0.1:0").await.unwrap();let address=server.local_addr().unwrap();let (ready_tx,ready_rx)=tokio::sync::oneshot::channel();
  let serving=tokio::spawn(async move{let (mut socket,_)=server.accept().await.unwrap();let mut request=[0;4096];socket.read(&mut request).await.unwrap();socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 1000000\r\n\r\nFIRST").await.unwrap();ready_tx.send(()).unwrap();let mut byte=[0];let _=socket.read(&mut byte).await;});
  let task=app.tasks.begin("pack_resume",&json!({"id":instance.id})).unwrap();task.installation(crate::install_state::Installation::runtime("test".into(),false),&instance.id);task.component("prepare",false,false).unwrap();task.component("prepare",true,false).unwrap();task.component("java",false,false).unwrap();let copy=app.clone();let owner=task.clone();let target=root.path().join("worker-download.jar");let dest=target.clone();
  let worker=tokio::spawn(tasks::scope(owner.clone(),async move{let result=copy.downloads.to(&format!("http://{address}/fixture.jar"),&BTreeMap::new(),&dest,"pack fixture").await.map(|_|Value::Null);owner.finish(&result);result}));
  tokio::time::timeout(Duration::from_secs(5),ready_rx).await.unwrap().unwrap();
  tokio::time::timeout(Duration::from_secs(3),async{while app.tasks.list()[0].download_summary.received<5{tokio::time::sleep(Duration::from_millis(10)).await;}}).await.unwrap();
  let live=app.tasks.list()[0].clone();let progress=live.installation.unwrap();assert_eq!(progress.state,"DOWNLOADING");assert_eq!(progress.components.iter().filter(|c|c.status=="COMPLETE").count(),1);assert_eq!(progress.components[1].status,"DOWNLOADING");assert_eq!(progress.components.len(),9);
  app.tasks.pause(&task.id).unwrap();assert!(tokio::time::timeout(Duration::from_secs(3),worker).await.unwrap().unwrap().is_err());
  assert_eq!(app.tasks.list()[0].status,"paused");assert_eq!(app.tasks.list()[0].installation.as_ref().unwrap().state,"PAUSED");let revision=app.tasks.list()[0].revision;task.update("late worker callback",999,None,"");assert_eq!(app.tasks.list()[0].revision,revision);assert!(!target.exists());assert_eq!(app.store.instances().unwrap()[0].id,instance.id);assert_eq!(app.store.instances().unwrap().len(),1);
  serving.abort();let next=app.tasks.begin("pack_resume",&json!({"id":instance.id})).unwrap();assert_ne!(next.id,task.id);task.finish(&Err(anyhow::anyhow!("late finish")));assert!(app.tasks.begin("pack_resume",&json!({"id":instance.id})).is_err());assert_eq!(app.tasks.list()[0].instance_id.as_deref(),Some(instance.id.as_str()));
 }
}

#[cfg(test)] mod optional_status_tests {
 use super::*;
 #[test] fn regular_instance_has_no_pack_job_and_does_not_produce_an_error(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().to_path_buf()).unwrap();let i=crate::model::test_instance();app.store.put_instance(&i).unwrap();assert!(app.pack_job_status(&i.id).unwrap().is_none());assert!(app.pack_job(&i.id).is_err());}
 #[test] fn missing_instance_and_corrupt_pack_record_still_report_errors(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().to_path_buf()).unwrap();let i=crate::model::test_instance();assert!(app.pack_job_status(&i.id).is_err());app.store.put_instance(&i).unwrap();let p=app.store.instance_dir(&i.id).unwrap().join("pack-install.json");fs::create_dir_all(p.parent().unwrap()).unwrap();fs::write(&p,b"invalid").unwrap();assert!(app.pack_job_status(&i.id).is_err());assert_eq!(fs::read(p).unwrap(),b"invalid");}
}
