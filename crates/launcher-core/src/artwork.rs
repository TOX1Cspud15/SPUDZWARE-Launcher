//! Managed public artwork: decoded bounded images, immutable local copies, no auth URLs.
use crate::{model::*,security::*,tasks,Launcher};
use anyhow::{ensure,Context,Result};
use futures_util::{StreamExt,stream};
use image::{ImageReader,ImageFormat,imageops::FilterType};
use serde::{Serialize,Deserialize};use serde_json::{json,Value};
use sha2::{Digest,Sha256};use std::{collections::BTreeMap,fs,io::{Cursor,Read},path::{Path,PathBuf},time::Duration};
#[derive(Clone,Default,Serialize,Deserialize)]
#[serde(default)]
pub struct ContentArt{pub file_hash:Option<String>,pub image:Option<String>,pub project_id:Option<String>,pub version_id:Option<String>,pub provider:Option<String>,pub title:Option<String>}
#[derive(Default,Serialize,Deserialize)]
#[serde(default)]
pub struct ArtIndex{pub mode:String,pub custom:Option<String>,pub pack:Option<String>,pub builtin:Option<String>,pub content:BTreeMap<String,ContentArt>}
fn builtin_image(id:&str)->Result<&'static [u8]>{Ok(match id {
 "meadow"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/meadow.png"),
 "twilight"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/twilight.png"),
 "mesa"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/mesa.png"),
 "frost"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/frost.png"),
 "vanilla"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/vanilla.png"),
 "fabric"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/fabric.png"),
 "forge"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/forge.png"),
 "neoforge"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/neoforge.png"),
 "quilt"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/quilt.png"),
 "survival"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/survival.png"),
 "creative"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/creative.png"),
 "modded"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/modded.png"),
 "shaders"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/shaders.png"),
 "vr"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/vr.png"),
 "technical"=>include_bytes!("../../../native/shared/src/main/assets/instance-covers/technical.png"),
 _=>anyhow::bail!("Choose one of the built-in instance images"),
})}

#[cfg(test)]
mod polish_builtin_artwork {
 use super::*;
 #[test]
 fn builtin_choice_survives_reopen_and_preserves_pack_and_game_data() {
  let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();
  let mut instance=crate::model::test_instance();instance.id=uuid::Uuid::new_v4().to_string();app.store.put_instance(&instance).unwrap();
  let game=app.store.game(&instance.id).unwrap();fs::create_dir_all(game.join("saves")).unwrap();fs::write(game.join("saves/world.dat"),b"existing world").unwrap();
  let pack=app.put_art(&instance.id,builtin_image("meadow").unwrap()).unwrap();
  app.save_art_index(&instance.id,&ArtIndex{pack:Some(pack.clone()),..Default::default()}).unwrap();
  for choice in ["meadow","twilight","mesa","frost"] {
   let mode=format!("builtin:{choice}");let result=app.instance_image_set(&instance.id,&mode,None).unwrap();
   let stored=PathBuf::from(result["image_path"].as_str().unwrap());assert_eq!(fs::read(&stored).unwrap(),builtin_image(choice).unwrap());
   assert_eq!(image::image_dimensions(&stored).unwrap(),(768,432));
   let reopened=Launcher::new(root.path().join("launcher")).unwrap();
   assert_eq!(reopened.instance_image(&instance.id).unwrap()["mode"],mode);
   assert_eq!(reopened.art_index(&instance.id).unwrap().pack.as_deref(),Some(pack.as_str()));
  }
  app.instance_image_set(&instance.id,"pack",None).unwrap();
  assert_eq!(app.instance_image(&instance.id).unwrap()["image_path"],app.instance_image(&instance.id).unwrap()["pack_image_path"]);
  app.instance_image_set(&instance.id,"reset",None).unwrap();
  assert_eq!(fs::read(game.join("saves/world.dat")).unwrap(),b"existing world");
  assert_eq!(app.store.instance(&instance.id).unwrap().minecraft,instance.minecraft);
 }
 #[test]
 fn unknown_or_path_like_builtin_choice_cannot_change_saved_artwork() {
  let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();
  let mut instance=crate::model::test_instance();instance.id=uuid::Uuid::new_v4().to_string();app.store.put_instance(&instance).unwrap();
  let before=app.instance_image_set(&instance.id,"builtin:twilight",None).unwrap();
  for choice in ["builtin:","builtin:../../outside","builtin:unknown","builtin:https://example.com/a.png"] {
   assert!(app.instance_image_set(&instance.id,choice,None).is_err());assert_eq!(app.instance_image(&instance.id).unwrap(),before);
  }
 }
}
fn normalized(bytes:&[u8],size:u32)->Result<Vec<u8>>{
 ensure!(!bytes.is_empty()&&bytes.len()<=8*1024*1024,"Choose a PNG, JPEG or WEBP image smaller than 8 MB");
 let format=image::guess_format(bytes)?;ensure!(matches!(format,ImageFormat::Png|ImageFormat::Jpeg|ImageFormat::WebP),"Only PNG, JPEG and WEBP images are supported");
 let dimensions=ImageReader::with_format(Cursor::new(bytes),format).into_dimensions()?;
 ensure!(dimensions.0>0&&dimensions.1>0&&dimensions.0<=8192&&dimensions.1<=8192&&u64::from(dimensions.0)*u64::from(dimensions.1)<=16_000_000,"Image dimensions exceed the safe limit");
 let mut reader=ImageReader::with_format(Cursor::new(bytes),format);let mut limits=image::Limits::default();limits.max_image_width=Some(8192);limits.max_image_height=Some(8192);limits.max_alloc=Some(64*1024*1024);reader.limits(limits);
 let image=reader.decode()?.resize_to_fill(size,size,FilterType::Lanczos3);let mut png=Cursor::new(Vec::new());image.write_to(&mut png,ImageFormat::Png)?;Ok(png.into_inner())
}
pub(crate) fn home_background(bytes:&[u8])->Result<Vec<u8>>{
 ensure!(!bytes.is_empty()&&bytes.len()<=8*1024*1024,"Choose a PNG, JPEG or WEBP image smaller than 8 MB");
 let format=image::guess_format(bytes)?;ensure!(matches!(format,ImageFormat::Png|ImageFormat::Jpeg|ImageFormat::WebP),"Only PNG, JPEG and WEBP images are supported");
 let dimensions=ImageReader::with_format(Cursor::new(bytes),format).into_dimensions()?;
 ensure!(dimensions.0>0&&dimensions.1>0&&dimensions.0<=8192&&dimensions.1<=8192&&u64::from(dimensions.0)*u64::from(dimensions.1)<=16_000_000,"Image dimensions exceed the safe limit");
 let mut reader=ImageReader::with_format(Cursor::new(bytes),format);let mut limits=image::Limits::default();limits.max_image_width=Some(8192);limits.max_image_height=Some(8192);limits.max_alloc=Some(64*1024*1024);reader.limits(limits);
 let image=reader.decode()?.resize_to_fill(1600,900,FilterType::Lanczos3);let mut png=Cursor::new(Vec::new());image.write_to(&mut png,ImageFormat::Png)?;Ok(png.into_inner())
}
pub(crate) fn skin_head(bytes:&[u8])->Result<Vec<u8>>{
 ensure!(bytes.len()<=2*1024*1024&&image::guess_format(bytes)?==ImageFormat::Png,"Invalid public skin image");
 let (w,h)=ImageReader::with_format(Cursor::new(bytes),ImageFormat::Png).into_dimensions()?;
 ensure!(w>=64&&w<=1024&&w%64==0&&(h==w||h*2==w),"Unsupported Minecraft skin dimensions");
 let skin=image::load_from_memory_with_format(bytes,ImageFormat::Png)?;let scale=w/64;let mut face=skin.crop_imm(8*scale,8*scale,8*scale,8*scale).to_rgba8();
 let overlay=skin.crop_imm(40*scale,8*scale,8*scale,8*scale).to_rgba8();image::imageops::overlay(&mut face,&overlay,0,0);
 let head=image::DynamicImage::ImageRgba8(face).resize_exact(64,64,FilterType::Nearest);let mut out=Cursor::new(Vec::new());head.write_to(&mut out,ImageFormat::Png)?;Ok(out.into_inner())
}
fn public_image_url(address:&str)->Result<reqwest::Url>{let url=reqwest::Url::parse(address)?;ensure!(url.scheme()=="https"&&url.username().is_empty()&&url.password().is_none()&&url.query().is_none()&&url.fragment().is_none()&&url.port_or_known_default()==Some(443),"Artwork requires a public HTTPS URL without credentials");ensure!(["cdn.modrinth.com","media.forgecdn.net","edge.forgecdn.net","textures.minecraft.net"].contains(&url.host_str().unwrap_or("")),"Artwork source is not approved");Ok(url)}
fn client()->Result<reqwest::Client>{Ok(reqwest::Client::builder().user_agent("SPUDZWARE-Launcher/public-artwork").redirect(reqwest::redirect::Policy::none()).connect_timeout(Duration::from_secs(3)).timeout(Duration::from_secs(6)).build()?)}
async fn art_cancelled(){if let Some(parent)=tasks::current(){loop{if parent.is_cancelled(){return;}tokio::select!{_=parent.notify.notified()=>{},_=tokio::time::sleep(Duration::from_millis(100))=>{}}}}else{std::future::pending::<()>().await;}}
async fn bytes(request:reqwest::RequestBuilder,max:usize)->Result<Vec<u8>>{tasks::check()?;let response=tokio::select!{r=request.send()=>r?,_=art_cancelled()=>anyhow::bail!("Artwork request cancelled")}.error_for_status()?;ensure!(response.content_length().unwrap_or(0)<=max as u64,"Artwork metadata exceeds the size limit");let mut body=Vec::new();let mut stream=response.bytes_stream();while let Some(chunk)=tokio::select!{chunk=stream.next()=>chunk,_=art_cancelled()=>anyhow::bail!("Artwork request cancelled")}{tasks::check()?;let chunk=chunk?;ensure!(body.len()+chunk.len()<=max,"Artwork response exceeds the size limit");body.extend_from_slice(&chunk);}Ok(body)}
pub(crate) fn skin_url(address:&str)->Result<reqwest::Url>{
 let mut url=reqwest::Url::parse(address)?;
 ensure!(url.host_str()==Some("textures.minecraft.net")&&url.path().starts_with("/texture/")&&url.username().is_empty()&&url.password().is_none()&&url.query().is_none()&&url.fragment().is_none(),"Skin source is not the public Minecraft texture service");
 if url.scheme()=="http" {ensure!(url.port().is_none(),"Unexpected skin port");url.set_scheme("https").map_err(|_|anyhow::anyhow!("Invalid skin URL"))?;}
 public_image_url(url.as_str())
}
pub(crate) async fn public_skin(address:&str)->Result<Vec<u8>>{skin_head(&bytes(client()?.get(skin_url(address)?),2*1024*1024).await?)}
/// Texture URLs are content-addressed; a changed URL is a changed skin. Keep the last good head offline.
pub(crate) async fn cached_profile_head(root:&Path,id:&str,address:Option<&str>)->Option<String>{
 use base64::Engine;
 let cache=root.join("cache/account-artwork").join(format!("{}.png",hex::encode(Sha256::digest(id.as_bytes()))));let metadata=cache.with_extension("json");
 let old=std::fs::symlink_metadata(&cache).ok().filter(|m|m.is_file()&&!m.file_type().is_symlink()&&m.len()<65536).and_then(|_|fs::read(&cache).ok()).filter(|v|image::load_from_memory(v).is_ok());
 let address=address.and_then(|v|skin_url(v).ok()).map(|u|u.to_string());
 let saved=read_metadata(&metadata).ok().and_then(|v|serde_json::from_slice::<Value>(&v).ok());
 let mut head=old;
 if let Some(url)=address{if head.is_none()||saved.as_ref().and_then(|m|m["url"].as_str())!=Some(url.as_str()){
  if let Ok(Ok(png))=tokio::time::timeout(Duration::from_secs(6),public_skin(&url)).await{let _=atomic_write(&cache,&png);let _=atomic_write(&metadata,&serde_json::to_vec(&json!({"url":url})).ok()?);head=Some(png);}
 }}
 head.map(|png|format!("data:image/png;base64,{}",base64::engine::general_purpose::STANDARD.encode(png)))
}
fn embedded(path:&Path)->Result<Vec<u8>>{
 let mut zip=zip::ZipArchive::new(fs::File::open(path)?)?;let mut names=vec!["pack.png".to_string(),"icon.png".into()];
 for document in ["fabric.mod.json","quilt.mod.json"]{
  let value={if let Ok(f)=zip.by_name(document){ensure!(f.size()<=1024*1024,"Mod icon metadata too large");let mut raw=Vec::new();f.take(1024*1024).read_to_end(&mut raw)?;Some(crate::fabric_json::parse(&raw)?)}else{None}};
  if let Some(value)=value{let icon=if document.starts_with("quilt"){&value["quilt_loader"]["metadata"]["icon"]}else{&value["icon"]};if let Some(name)=icon.as_str(){safe_relative(name)?;names.insert(0,name.into());}else if let Some(icons)=icon.as_object(){let mut sizes:Vec<_>=icons.iter().filter_map(|(k,v)|Some((k.parse::<u32>().ok()?,v.as_str()?))).collect();sizes.sort_by_key(|(n,_)|std::cmp::Reverse(*n));for (_,name) in sizes{safe_relative(name)?;names.insert(0,name.into());}}}
 }
 for document in ["META-INF/mods.toml","META-INF/neoforge.mods.toml"]{let value={if let Ok(f)=zip.by_name(document){ensure!(f.size()<=1024*1024,"Mod icon metadata too large");let mut text=String::new();f.take(1024*1024).read_to_string(&mut text)?;Some(toml::from_str::<toml::Value>(&text)?)}else{None}};if let Some(value)=value{if let Some(logo)=value.get("logoFile").and_then(|v|v.as_str()){safe_relative(logo)?;names.insert(0,logo.into());}if let Some(mods)=value.get("mods").and_then(|v|v.as_array()){for m in mods{if let Some(logo)=m.get("logoFile").and_then(|v|v.as_str()){safe_relative(logo)?;names.insert(0,logo.into());}}}}}
 for name in names{if let Ok(f)=zip.by_name(&name){ensure!(f.size()<=8*1024*1024,"Embedded artwork is too large");let mut raw=Vec::new();f.take(8*1024*1024+1).read_to_end(&mut raw)?;if let Ok(png)=normalized(&raw,256){return Ok(png);}}}anyhow::bail!("No usable embedded artwork")
}
impl Launcher{
 pub(crate) fn content_art_association(&self,id:&str,kind:&str,file:&str)->Option<ContentArt>{self.art_index(id).ok()?.content.get(&format!("{kind}:{file}")).cloned()}
 fn art_index_path(&self,id:&str)->Result<PathBuf>{Ok(self.store.instance_dir(id)?.join("artwork.json"))}
 fn art_index(&self,id:&str)->Result<ArtIndex>{let path=self.art_index_path(id)?;if !path.exists(){return Ok(ArtIndex::default());}Ok(serde_json::from_slice(&read_metadata(&path)?)?)}
 fn save_art_index(&self,id:&str,index:&ArtIndex)->Result<()>{atomic_write(&self.art_index_path(id)?,&serde_json::to_vec_pretty(index)?)?;Ok(())}
 fn put_art(&self,id:&str,png:&[u8])->Result<String>{let name=format!("artwork/{}.png",hex::encode(Sha256::digest(png)));atomic_write(&safe_join(&self.store.instance_dir(id)?,&name)?,png)?;Ok(name)}
 fn art_path(&self,id:&str,path:Option<&String>)->Option<PathBuf>{let path=path?;let file=path.strip_prefix("artwork/")?.strip_suffix(".png")?;if file.len()!=64||!file.bytes().all(|b|b.is_ascii_hexdigit()){return None;}let target=safe_join(&self.store.instance_dir(id).ok()?,path).ok()?;if target.is_file()&&!fs::symlink_metadata(&target).ok()?.file_type().is_symlink(){Some(target)}else{None}}
 pub fn instance_image_set(&self,id:&str,mode:&str,path:Option<&str>)->Result<Value>{self.store.instance(id)?;let mut index=self.art_index(id)?;match mode{
  "custom"=>{let path=Path::new(path.context("Choose an image")?);ensure!(fs::symlink_metadata(path)?.is_file()&&!fs::symlink_metadata(path)?.file_type().is_symlink()&&fs::metadata(path)?.len()<=8*1024*1024,"Choose a regular PNG, JPEG or WEBP smaller than 8 MB");let png=normalized(&fs::read(path)?,512)?;index.custom=Some(self.put_art(id,&png)?);index.mode="custom".into();},
  "pack"=>{ensure!(self.art_path(id,index.pack.as_ref()).is_some(),"This instance has no cached pack icon yet");index.mode="pack".into();},
  "reset"=>{index.mode="default".into();index.custom=None;},
  choice if choice.starts_with("builtin:")=>{let png=builtin_image(&choice[8..])?;index.builtin=Some(self.put_art(id,png)?);index.mode=choice.into();},
  _=>anyhow::bail!("Unknown profile image action")}
  self.save_art_index(id,&index)?;self.changed();self.instance_image(id)
 }
 pub fn instance_image(&self,id:&str)->Result<Value>{let index=self.art_index(id)?;let chosen=if index.mode=="custom"{index.custom.as_ref()}else if index.mode=="default"{None}else if index.mode.starts_with("builtin:"){index.builtin.as_ref()}else{index.pack.as_ref()};Ok(json!({"image_path":self.art_path(id,chosen),"pack_image_path":self.art_path(id,index.pack.as_ref()),"mode":index.mode}))}
 pub fn instances_with_artwork(&self)->Result<Vec<Value>>{self.store.instances()?.into_iter().map(|i|{let mut value=serde_json::to_value(&i)?;let index=self.art_index(&i.id).unwrap_or_default();let image=self.instance_image(&i.id).unwrap_or(Value::Null);value["profile_image"]=image["image_path"].clone();value["pack_image"]=image["pack_image_path"].clone();value["profile_image_mode"]=image["mode"].clone();for (row,m) in value["mods"].as_array_mut().context("Invalid instance mod records")?.iter_mut().zip(i.mods.iter()){if let Some(art)=index.content.get(&format!("{}:{}",m.kind,m.filename)){row["image_path"]=json!(self.art_path(&i.id,art.image.as_ref()));row["provider_project_id"]=json!(art.project_id);row["provider_version_id"]=json!(art.version_id);}}Ok(value)}).collect()}
 pub async fn content_artwork_refresh(&self,id:&str)->Result<Value>{let _lock=self.lock(id).await;let instance=self.store.instance(id)?;let mut records=instance.mods.clone();self.cache_content_artwork(id,&self.store.game(id)?,&mut records).await?;self.changed();Ok(json!({"cached":true}))}
 pub(crate) async fn cache_content_artwork(&self,id:&str,game:&Path,mods:&mut[InstalledMod])->Result<()>{
  let mut index=self.art_index(id)?;let mut hashes=BTreeMap::<String,usize>::new();
  for (n,m) in mods.iter().enumerate(){tasks::check()?;let key=format!("{}:{}",m.kind,m.filename);
   let dir=match m.kind.as_str(){"mod"=>"mods","shader"=>"shaderpacks","resourcepack"=>"resourcepacks",_=>continue};let path=safe_join(game,&format!("{dir}/{}{}",m.filename,if m.enabled{""}else{".disabled"}))?;
   let identity=m.hashes.get("sha512").or(m.hashes.get("sha1")).or(m.hashes.get("sha256")).cloned().or_else(||crate::safe_archive::sha256(&path).ok());
   if identity.is_some()&&index.content.get(&key).is_some_and(|a|a.file_hash==identity&&self.art_path(id,a.image.as_ref()).is_some()){continue;}
   index.content.entry(key.clone()).or_default().file_hash=identity;
   if let Ok(png)=embedded(&path){let image=self.put_art(id,&png)?;index.content.entry(key.clone()).or_default().image=Some(image);}
   if !m.project_id.starts_with("local-")&&!m.project_id.starts_with("pack-"){let art=index.content.entry(key).or_default();art.project_id=Some(m.project_id.clone());art.version_id=Some(m.version_id.clone());art.provider=Some("modrinth".into());}
   if let Some(hash)=m.hashes.get("sha512"){hashes.insert(hash.clone(),n);}else if let Some(hash)=m.hashes.get("sha1"){hashes.insert(hash.clone(),n);}
  }
  self.save_art_index(id,&index)?;
  let network=async{
   let client=client()?;let mut projects=BTreeMap::<String,Value>::new();let mut known=BTreeMap::<usize,String>::new();
   for algorithm in ["sha512","sha1"]{let requested:Vec<_>=hashes.keys().filter(|h|h.len()==if algorithm=="sha512"{128}else{40}).cloned().collect();for batch in requested.chunks(200){let response=bytes(client.post("https://api.modrinth.com/v2/version_files").json(&json!({"hashes":batch,"algorithm":algorithm})),8*1024*1024).await?;let versions:Value=serde_json::from_slice(&response)?;for (hash,version) in versions.as_object().context("Invalid artwork version metadata")?{let Some(n)=hashes.get(hash).copied()else{continue};let matches=version["files"].as_array().is_some_and(|files|files.iter().any(|f|f["hashes"][algorithm].as_str()==Some(hash.as_str())));if !matches{continue;}let project=version["project_id"].as_str().context("Artwork project missing")?;provider_id(project)?;let release=version["id"].as_str().context("Artwork release missing")?;provider_id(release)?;known.insert(n,project.into());let m=&mut mods[n];let art=index.content.entry(format!("{}:{}",m.kind,m.filename)).or_default();art.project_id=Some(project.into());art.version_id=Some(release.into());art.provider=Some("modrinth".into());if m.project_id.starts_with("pack-") {m.project_id=project.into();m.version_id=release.into();}projects.entry(project.into()).or_insert(Value::Null);}}}
   let ids:Vec<_>=projects.keys().cloned().collect();for batch in ids.chunks(100){let address=reqwest::Url::parse_with_params("https://api.modrinth.com/v2/projects",&[("ids",serde_json::to_string(batch)?)])?;let response=bytes(client.get(address),8*1024*1024).await?;let infos:Vec<Value>=serde_json::from_slice(&response)?;for info in infos{if let Some(id)=info["id"].as_str(){if projects.contains_key(id){projects.insert(id.into(),info);}}}}
   let targets:Vec<_>=known.iter().filter_map(|(n,id)|{let info=projects.get(id)?;Some((*n,info["icon_url"].as_str()?.to_string()))}).collect();
   let mut downloads=stream::iter(targets).map(|(n,address)|{let client=client.clone();async move{let result=async{let url=public_image_url(&address)?;normalized(&bytes(client.get(url),2*1024*1024).await?,256)}.await;(n,result)}}).buffer_unordered(6);
   while let Some((n,result))=downloads.next().await{tasks::check()?;if let Ok(png)=result{let image=self.put_art(id,&png)?;let m=&mods[n];index.content.entry(format!("{}:{}",m.kind,m.filename)).or_default().image=Some(image);}}
   Ok::<_,anyhow::Error>(())
  };
  let outcome=tokio::time::timeout(Duration::from_secs(25),network).await;
  if let Ok(Err(_))|Err(_)=outcome{tasks::check()?;}
  // Optional image service failure never invalidates verified content or deletes cached artwork.
  self.save_art_index(id,&index)?;Ok(())
 }
 pub(crate) async fn cache_pack_artwork(&self,id:&str,archive:&Path)->Result<()>{let mut index=self.art_index(id)?;if self.art_path(id,index.pack.as_ref()).is_some(){return Ok(());}if let Ok(png)=embedded(archive){index.pack=Some(self.put_art(id,&png)?);self.save_art_index(id,&index)?;}
  let attempt=async{let mut hasher=sha2::Sha512::new();let mut file=fs::File::open(archive)?;let mut chunk=[0u8;65536];loop{tasks::check()?;let n=file.read(&mut chunk)?;if n==0{break;}hasher.update(&chunk[..n]);}let hash=hex::encode(hasher.finalize());let client=client()?;let value:Value=serde_json::from_slice(&bytes(client.get(format!("https://api.modrinth.com/v2/version_file/{hash}?algorithm=sha512")),4*1024*1024).await?)?;
   ensure!(value["files"].as_array().is_some_and(|files|files.iter().any(|f|f["hashes"]["sha512"].as_str()==Some(hash.as_str()))),"Pack artwork identity mismatch");let project=value["project_id"].as_str().context("Pack project missing")?;provider_id(project)?;let info:Value=serde_json::from_slice(&bytes(client.get(format!("https://api.modrinth.com/v2/project/{project}")),2*1024*1024).await?)?;let url=public_image_url(info["icon_url"].as_str().context("Pack has no icon")?)?;let png=normalized(&bytes(client.get(url),2*1024*1024).await?,512)?;index.pack=Some(self.put_art(id,&png)?);Ok::<_,anyhow::Error>(())};let _=tokio::time::timeout(Duration::from_secs(12),attempt).await;tasks::check()?;self.save_art_index(id,&index)?;Ok(())
 }
}

#[cfg(test)] mod posttest_artwork {
 use super::*;use std::io::Write;
 fn png(width:u32,height:u32)->Vec<u8>{let image=image::DynamicImage::new_rgb8(width,height);let mut out=Cursor::new(Vec::new());image.write_to(&mut out,ImageFormat::Png).unwrap();out.into_inner()}
 fn instance(app:&Launcher)->Instance{let mut i=crate::model::test_instance();i.id=uuid::Uuid::new_v4().to_string();app.store.put_instance(&i).unwrap();fs::create_dir_all(app.store.game(&i.id).unwrap()).unwrap();i}
 #[test] fn profile_copy_crop_and_reset_survive_source_deletion_and_restart(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();let i=instance(&app);let original=root.path().join("photo.png");fs::write(&original,png(120,60)).unwrap();let image=app.instance_image_set(&i.id,"custom",original.to_str()).unwrap();let path=PathBuf::from(image["image_path"].as_str().unwrap());assert_ne!(path,original);assert_eq!(image::image_dimensions(&path).unwrap(),(512,512));fs::remove_file(original).unwrap();drop(app);let restored=Launcher::new(root.path().join("launcher")).unwrap();assert_eq!(restored.instance_image(&i.id).unwrap()["image_path"],image["image_path"]);assert!(path.is_file());restored.instance_image_set(&i.id,"reset",None).unwrap();assert!(restored.instance_image(&i.id).unwrap()["image_path"].is_null());}
 #[test] fn only_real_png_jpeg_webp_are_decoded_with_bounded_dimensions(){for format in [ImageFormat::Png,ImageFormat::Jpeg,ImageFormat::WebP]{let image=image::DynamicImage::new_rgb8(30,80);let mut bytes=Cursor::new(Vec::new());image.write_to(&mut bytes,format).unwrap();let out=normalized(&bytes.into_inner(),128).unwrap();assert_eq!(image::load_from_memory(&out).unwrap().width(),128);}assert!(normalized(b"<svg><script>alert(1)</script></svg>",128).is_err());assert!(normalized(&vec![0;8*1024*1024+1],128).is_err());}
 #[tokio::test] async fn embedded_content_artwork_and_provider_link_survive_offline_reopen_without_fingerprint_change(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();let mut i=instance(&app);let game=app.store.game(&i.id).unwrap();fs::create_dir_all(game.join("resourcepacks")).unwrap();let path=game.join("resourcepacks/art.zip");let mut z=zip::ZipWriter::new(fs::File::create(&path).unwrap());z.start_file("pack.png",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(&png(16,16)).unwrap();z.finish().unwrap();i.mods.push(InstalledMod{project_id:"AbCd1234".into(),version_id:"EfGh5678".into(),name:"Art pack".into(),version:"1".into(),filename:"art.zip".into(),enabled:true,kind:"resourcepack".into(),hashes:BTreeMap::from([("sha256".into(),crate::safe_archive::sha256(&path).unwrap())]),url:String::new(),published:String::new()});app.store.put_instance(&i).unwrap();let fingerprint=crate::instance_flow::fingerprint(&i);let mut records=i.mods.clone();app.cache_content_artwork(&i.id,&game,&mut records).await.unwrap();drop(app);let restored=Launcher::new(root.path().join("launcher")).unwrap();let view=restored.instances_with_artwork().unwrap();assert!(Path::new(view[0]["mods"][0]["image_path"].as_str().unwrap()).is_file());assert_eq!(view[0]["mods"][0]["provider_project_id"],"AbCd1234");assert_eq!(crate::instance_flow::fingerprint(&restored.store.instance(&i.id).unwrap()),fingerprint);}
 #[tokio::test] async fn pack_icon_can_be_reselected_without_losing_custom_or_original_pack(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();let i=instance(&app);let archive=root.path().join("with-icon.mrpack");let mut z=zip::ZipWriter::new(fs::File::create(&archive).unwrap());z.start_file("pack.png",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(&png(32,32)).unwrap();z.finish().unwrap();let before=crate::safe_archive::sha256(&archive).unwrap();app.cache_pack_artwork(&i.id,&archive).await.unwrap();assert!(app.instance_image(&i.id).unwrap()["pack_image_path"].is_string());app.instance_image_set(&i.id,"reset",None).unwrap();assert!(app.instance_image(&i.id).unwrap()["image_path"].is_null());assert!(app.instance_image_set(&i.id,"pack",None).unwrap()["image_path"].is_string());assert_eq!(crate::safe_archive::sha256(&archive).unwrap(),before);}
 #[test] fn skin_head_is_real_cropped_texture_and_secret_bearing_urls_are_rejected(){let mut skin=image::RgbaImage::from_pixel(64,64,image::Rgba([0,0,0,0]));for y in 8..16{for x in 8..16{skin.put_pixel(x,y,image::Rgba([220,10,20,255]));}}let mut out=Cursor::new(Vec::new());image::DynamicImage::ImageRgba8(skin).write_to(&mut out,ImageFormat::Png).unwrap();let head=image::load_from_memory(&skin_head(&out.into_inner()).unwrap()).unwrap().to_rgba8();assert_eq!(head.dimensions(),(64,64));assert_eq!(head.get_pixel(0,0).0,[220,10,20,255]);for url in ["http://cdn.modrinth.com/a.png","https://user:secret@cdn.modrinth.com/a.png","https://cdn.modrinth.com/a.png?token=secret","file:///home/me/private.png","https://example.invalid/icon.png"]{assert!(public_image_url(url).is_err());}}
}

#[cfg(test)] mod validation_skin_cache {
 use super::*;
 #[tokio::test] async fn official_http_skin_normalizes_and_cached_real_head_survives_fetch_failure() {
  let url="http://textures.minecraft.net/texture/eca68ec3cd130cd7813017227d4d2692748f7b20262154dab92e6f8130c8c451";
  let secure=skin_url(url).unwrap().to_string();assert!(secure.starts_with("https://textures.minecraft.net/texture/"));
  for invalid in ["http://textures.minecraft.net.evil.test/texture/x","https://textures.minecraft.net/texture/x?token=private","http://textures.minecraft.net:8080/texture/x","file:///private.png"]{assert!(skin_url(invalid).is_err());}
  let source=include_bytes!("../../../tests/fixtures/public-minecraft-skin.png");let head=skin_head(source).unwrap();assert_eq!(image::load_from_memory(&head).unwrap().width(),64);
  if let Ok(path)=std::env::var("SPUDZWARE_HEAD_EVIDENCE_PATH"){fs::write(path,&head).unwrap();}
  let root=tempfile::tempdir().unwrap();let id="854f224d9af848c6bd1d9ba5f1b82f19";let file=root.path().join("cache/account-artwork").join(format!("{}.png",hex::encode(Sha256::digest(id.as_bytes()))));atomic_write(&file,&head).unwrap();atomic_write(&file.with_extension("json"),&serde_json::to_vec(&json!({"url":secure})).unwrap()).unwrap();
  let cached=cached_profile_head(root.path(),id,Some(url)).await.unwrap();assert!(cached.starts_with("data:image/png;base64,"));assert_eq!(cached_profile_head(root.path(),id,Some("https://unapproved.example/skin")).await.unwrap(),cached);
 }
}
