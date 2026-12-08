use crate::{
    model::*,
    provider::{select_version, ModVersion},
    security::*,
    Launcher,
};
use anyhow::{bail, ensure, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    collections::{BTreeMap, HashSet, VecDeque},
    fs,
    io::{Cursor, Read},
    path::Path,
};

#[derive(Clone, Serialize, Deserialize)]
pub struct PlannedMod {
    pub version: ModVersion,
    pub name: String,
    pub kind: String,
    pub dependency: bool,
}
#[derive(Clone, Serialize, Deserialize)]
pub struct ModPlan {
    pub instance_id: String,
    pub root_project: String,
    pub root_version: String,
    pub items: Vec<PlannedMod>,
    pub warnings: Vec<String>,
    pub bytes: u64,
}
fn folder(kind: &str) -> Result<&'static str> {
    match kind {
        "mod" => Ok("mods"),
        "resourcepack" => Ok("resourcepacks"),
        "shader" => Ok("shaderpacks"),
        _ => bail!("Use the modpack installer for this project"),
    }
}
impl Launcher {
    pub async fn mod_plan(
        &self,
        id: &str,
        project: &str,
        version: Option<&str>,
    ) -> Result<ModPlan> {
        let i = self.store.instance(id)?;
        let mut queue = VecDeque::from([(project.to_string(), version.map(String::from), false)]);
        let mut chosen: BTreeMap<String, PlannedMod> = BTreeMap::new();
        let mut warnings = Vec::new();
        let mut root_id = String::new();
        let mut root_version = String::new();
        while let Some((project, exact, dependency)) = queue.pop_front() {
            crate::tasks::stage(&format!(
                "Resolving dependency metadata · {} projects checked",
                chosen.len()
            ))?;
            ensure!(
                chosen.len() < 200,
                "This dependency graph exceeds the review limit"
            );
            if let Some(existing) = chosen.get(&project) {
                if let Some(exact) = exact {
                    ensure!(
                        existing.version.id == exact,
                        "Dependencies require conflicting versions of {}",
                        existing.name
                    );
                }
                continue;
            }
            let info = self.provider.project(&project).await?;
            let kind = info["project_type"]
                .as_str()
                .context("Project type missing")?;
            folder(kind)?;
            let v = if let Some(exact) = exact {
                self.provider.version(&exact).await?
            } else {
                select_version(
                    self.provider
                        .versions(
                            &project,
                            Some(&i.minecraft),
                            if kind == "mod" {
                                Some(i.loader.key())
                            } else {
                                None
                            },
                        )
                        .await?,
                )?
            };
            ensure!(
                v.project_id == info["id"].as_str().unwrap_or(&project),
                "The selected release belongs to another project"
            );
            ensure!(
                v.compatible(&i, kind),
                "{} {} is incompatible with Minecraft {} / {}",
                info["title"].as_str().unwrap_or("This project"),
                v.version_number,
                i.minecraft,
                i.loader.key()
            );
            let key = v.project_id.clone();
            if let Some(existing) = chosen.get(&key) {
                ensure!(
                    existing.version.id == v.id,
                    "Dependencies require conflicting releases of {}",
                    existing.name
                );
                continue;
            }
            let f = v.primary()?;
            safe_relative(&f.filename)?;
            ensure!(
                !f.filename.contains('/'),
                "A mod filename must be a basename"
            );
            ensure!(
                f.filename.ends_with(".jar") || f.filename.ends_with(".zip"),
                "Unsupported mod file type"
            );
            ensure!(
                f.hashes.contains_key("sha512") || f.hashes.contains_key("sha1"),
                "This file has no verifiable checksum"
            );
            allowed_url(&f.url)?;
            if !dependency {
                root_id = key.clone();
                root_version = v.id.clone();
            }
            for d in &v.dependencies {
                if d.dependency_type == "optional" {
                    warnings.push(format!("{} offers an optional dependency. Review its project page if you need additional features.",info["title"].as_str().unwrap_or(&project)));
                }
                if d.dependency_type != "required" {
                    continue;
                }
                let dep_project = if let Some(p) = &d.project_id {
                    p.clone()
                } else if let Some(ver) = &d.version_id {
                    self.provider.version(ver).await?.project_id
                } else {
                    bail!("A required dependency has no project or release identifier");
                };
                queue.push_back((dep_project, d.version_id.clone(), true));
            }
            let name = info["title"].as_str().unwrap_or(&project).to_string();
            chosen.insert(
                key,
                PlannedMod {
                    version: v,
                    name,
                    kind: kind.into(),
                    dependency,
                },
            );
        }
        let items: Vec<_> = chosen.into_values().collect();
        let planned_ids: HashSet<_> = items
            .iter()
            .map(|p| p.version.project_id.as_str())
            .collect();
        let planned_versions: HashSet<_> = items.iter().map(|p| p.version.id.as_str()).collect();
        let mut names = HashSet::new();
        for p in &items {
            let f = p.version.primary()?;
            ensure!(
                names.insert(format!("{}/{}", folder(&p.kind)?, f.filename)),
                "Two releases use the same filename"
            );
            for installed in &i.mods {
                if installed.project_id != p.version.project_id
                    && installed.filename == f.filename
                    && installed.kind == p.kind
                {
                    bail!(
                        "{} would overwrite a file belonging to {}",
                        p.name,
                        installed.name
                    );
                }
            }
            for d in &p.version.dependencies {
                if d.dependency_type == "incompatible" {
                    let conflicting_project = d
                        .project_id
                        .as_deref()
                        .map(|id| {
                            planned_ids.contains(id)
                                || i.mods.iter().any(|m| m.enabled && m.project_id == id)
                        })
                        .unwrap_or(false);
                    let conflicting_version = d
                        .version_id
                        .as_deref()
                        .map(|id| {
                            planned_versions.contains(id)
                                || i.mods.iter().any(|m| m.enabled && m.version_id == id)
                        })
                        .unwrap_or(false);
                    if conflicting_project || conflicting_version {
                        let message = format!("{} declares an incompatibility with another installed or planned mod", p.name);
                        ensure!(self.installed_modpack(&i)?, "{message}");
                        warnings.push(message);
                    }
                }
            }
        }
        let bytes = items
            .iter()
            .filter_map(|p| p.version.primary().ok())
            .map(|f| f.size)
            .sum();
        Ok(ModPlan {
            instance_id: id.into(),
            root_project: root_id,
            root_version,
            items,
            warnings,
            bytes,
        })
    }
    pub async fn install_mod_plan(&self, review: ModPlan) -> Result<Instance> {
        let _lock=self.lock(&review.instance_id).await; self.install_mod_plan_locked(review).await
    }
    pub(crate) async fn install_mod_plan_locked(&self, review: ModPlan) -> Result<Instance> {
        let id = &review.instance_id;
        self.ensure_stopped(id)?;
        let mut i = self.store.instance(id)?;
        let before = i.clone();
        let plan = self
            .mod_plan(id, &review.root_project, Some(&review.root_version))
            .await?;
        let expected: HashSet<_> = review.items.iter().map(|p| p.version.id.as_str()).collect();
        let current: HashSet<_> = plan.items.iter().map(|p| p.version.id.as_str()).collect();
        ensure!(
            expected == current,
            "The dependency plan changed. Review it again before installation."
        );
        for item in &review.items {
            let fresh = plan.items.iter().find(|p|p.version.id==item.version.id).context("Reviewed release missing")?;
            let reviewed_file=item.version.primary()?;
            let fresh_file=fresh.version.primary()?;
            ensure!(reviewed_file.hashes==fresh_file.hashes && reviewed_file.filename==fresh_file.filename && reviewed_file.size==fresh_file.size,
                "The reviewed mod file changed. Review the installation again.");
        }
        let stage = self
            .store
            .root
            .join("downloads")
            .join(format!("mod-stage-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&stage)?;
        let result = async {
            crate::tasks::progress(
                "Downloading reviewed mods and dependencies",
                0,
                plan.items.len() as u64,
                "files",
            )?;
            for (n, item) in plan.items.iter().enumerate() {
                let f = item.version.primary()?;
                let target = safe_join(&stage, &format!("{}/{}", folder(&item.kind)?, f.filename))?;
                self.downloads
                    .to(&f.url, &f.hashes, &target, &item.name)
                    .await?;
                zip::ZipArchive::new(fs::File::open(target)?)
                    .context("The downloaded mod is not a readable JAR/ZIP")?;
                crate::tasks::progress(
                    "Downloading reviewed mods and dependencies",
                    n as u64 + 1,
                    plan.items.len() as u64,
                    "files",
                )?;
            }
            let mut art_records:Vec<InstalledMod>=plan.items.iter().map(|item|{let file=item.version.primary()?;Ok(InstalledMod{project_id:item.version.project_id.clone(),version_id:item.version.id.clone(),name:item.name.clone(),version:item.version.version_number.clone(),filename:file.filename.clone(),enabled:true,kind:item.kind.clone(),hashes:file.hashes.clone(),url:file.url.clone(),published:item.version.date_published.clone()})}).collect::<Result<_>>()?;
            self.cache_content_artwork(id,&stage,&mut art_records).await?;
            crate::tasks::stage("Creating a rollback snapshot before installing mods")?;
            let snapshot = self.snapshot_inner(&i, "Before mod installation")?;
            crate::tasks::commit("Installing verified files and checking compatibility")?;
            let mutation = (|| -> Result<()> {
                for item in &plan.items {
                    let f = item.version.primary()?;
                    let dir = folder(&item.kind)?;
                    let game = self.store.game(id)?;
                    let old: Vec<_> = i
                        .mods
                        .iter()
                        .filter(|m| m.project_id == item.version.project_id)
                        .cloned()
                        .collect();
                    for m in old {
                        let path = safe_join(
                            &game,
                            &format!(
                                "{}/{}{}",
                                folder(&m.kind)?,
                                m.filename,
                                if m.enabled { "" } else { ".disabled" }
                            ),
                        )?;
                        if path.exists() {
                            fs::remove_file(path)?;
                        }
                    }
                    let target = safe_join(&game, &format!("{dir}/{}", f.filename))?;
                    ensure!(
                        !target.exists(),
                        "An unmanaged file already has the name {}. Move or import it first.",
                        f.filename
                    );
                    fs::create_dir_all(target.parent().context("Missing destination directory")?)?;
                    fs::copy(safe_join(&stage, &format!("{dir}/{}", f.filename))?, target)?;
                    i.mods.retain(|m| m.project_id != item.version.project_id);
                    i.mods.push(InstalledMod {
                        project_id: item.version.project_id.clone(),
                        version_id: item.version.id.clone(),
                        name: item.name.clone(),
                        version: item.version.version_number.clone(),
                        filename: f.filename.clone(),
                        enabled: true,
                        kind: item.kind.clone(),
                        hashes: f.hashes.clone(),
                        url: f.url.clone(),
                        published: item.version.date_published.clone(),
                    });
                }
                let editable_pack = self.installed_modpack(&i)?;
                for check in scan(&self.store.game(id)?, &i)? {
                    if check.level == "error" {
                        ensure!(editable_pack, "{}: {}", check.title, check.detail);
                    }
                }
                self.commit_mod_state(&before, &i)?;
                Ok(())
            })();
            if let Err(error) = mutation {
                self.restore_snapshot_inner(id, &snapshot)?;
                return Err(error.context("Mod installation was rolled back to its snapshot"));
            }
            self.changed();
            Ok(i)
        }
        .await;
        let _ = fs::remove_dir_all(stage);
        result
    }
    pub async fn mod_action(&self, id: &str, project: &str, action: &str) -> Result<Instance> {
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        let mut i = self.store.instance(id)?;
        let before = i.clone();
        let index = i
            .mods
            .iter()
            .position(|m| m.project_id == project)
            .context("Mod was not found")?;
        let m = i.mods[index].clone();
        let root = self.store.game(id)?;
        let original = safe_join(
            &root,
            &format!(
                "{}/{}{}",
                folder(&m.kind)?,
                m.filename,
                if m.enabled { "" } else { ".disabled" }
            ),
        )?;
        let snapshot = self.snapshot_inner(&i, &format!("Before {action}: {}", m.name))?;
        let mutation = (|| -> Result<()> {
        match action {
            "enable" | "disable" => {
                let enabled = action == "enable";
                if m.enabled != enabled {
                    let dest = safe_join(
                        &root,
                        &format!(
                            "{}/{}{}",
                            folder(&m.kind)?,
                            m.filename,
                            if enabled { "" } else { ".disabled" }
                        ),
                    )?;
                    ensure!(!dest.exists(), "The target file already exists");
                    fs::rename(original, dest)?;
                    i.mods[index].enabled = enabled;
                }
            }
            "remove" => {
                if original.exists() {
                    fs::remove_file(original)?;
                }
                i.mods.remove(index);
            }
            _ => bail!("Unknown mod action"),
        };
        self.commit_mod_state(&before, &i)?;
        Ok(())
        })();
        if let Err(error)=mutation {self.restore_snapshot_inner(id,&snapshot)?;return Err(error.context("Mod change was rolled back"));}
        self.changed();
        Ok(i)
    }
    pub async fn mod_updates(&self, id: &str) -> Result<Value> {
        let i = self.store.instance(id)?;
        let mut updates = Vec::new();
        for m in &i.mods {
            if m.project_id.starts_with("local-") || m.project_id.starts_with("pack-") {
                continue;
            }
            let versions = self
                .provider
                .versions(
                    &m.project_id,
                    Some(&i.minecraft),
                    if m.kind == "mod" {
                        Some(i.loader.key())
                    } else {
                        None
                    },
                )
                .await?;
            if let Ok(v) = select_version(versions) {
                let published = if m.published.is_empty() {
                    self.provider
                        .version(&m.version_id)
                        .await
                        .ok()
                        .map(|v| v.date_published)
                        .unwrap_or_default()
                } else {
                    m.published.clone()
                };
                if v.id != m.version_id && !published.is_empty() && v.date_published > published {
                    updates.push(serde_json::json!({"project_id":m.project_id,"name":m.name,"from":m.version,"to":v.version_number,"version_id":v.id}));
                }
            }
        }
        Ok(serde_json::json!(updates))
    }
    pub async fn import_file(&self, id: &str, path: &Path, kind: &str) -> Result<Instance> {
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        ensure!(
            kind != "mod",
            "Review the uploaded mod before installing it"
        );
        let dir = folder(kind)?;
        let mut i = self.store.instance(id)?;
        let before = i.clone();
        let name = path
            .file_name()
            .context("File has no name")?
            .to_string_lossy()
            .into_owned();
        safe_relative(&name)?;
        ensure!(
            path.is_file() && !fs::symlink_metadata(path)?.file_type().is_symlink(),
            "Choose a regular file"
        );
        ensure!(
            name.ends_with(if kind == "mod" { ".jar" } else { ".zip" }),
            "Unsupported file extension"
        );
        crate::safe_archive::inspect(path)?;
        zip::ZipArchive::new(fs::File::open(path)?)
            .context("The file is not a readable JAR/ZIP")?;
        let dest = safe_join(&self.store.game(id)?, &format!("{dir}/{name}"))?;
        ensure!(!dest.exists(), "A file with this name is already installed");
        let snapshot = self.snapshot_inner(&i, "Before local file import")?;
        fs::copy(path, &dest)?;
        i.mods.push(InstalledMod {
            project_id: format!("local-{}", uuid::Uuid::new_v4()),
            version_id: String::new(),
            name: name.clone(),
            version: "Local file".into(),
            filename: name,
            enabled: true,
            kind: kind.into(),
            hashes: BTreeMap::new(),
            url: String::new(),
            published: String::new(),
        });
        if let Err(error)=self.commit_mod_state(&before, &i){self.restore_snapshot_inner(id,&snapshot)?;return Err(error.context("File import was rolled back"));}
        if kind == "mod" {
            let checks = scan(&self.store.game(id)?, &i)?;
            if let Some(error) = checks.iter().find(|c| c.level == "error") {
                self.restore_snapshot_inner(id, &snapshot)?;
                bail!("Import was rolled back: {} — {}", error.title, error.detail);
            }
        }
        self.changed();
        Ok(i)
    }
}

#[derive(Clone)]
struct Metadata {
    alias: bool,
    optional: Value,
    checked_optional: Value,
    breaks: Value,
    conflicts: Value,
    server_optional: Option<Value>,
    server_breaks: Option<Value>,
    nested: bool,
    parents: Vec<(String,String)>,
    id: String,
    version: String,
    depends: Value,
    file: String,
    loader: String,
    client_only: bool,
    server_depends: Option<Value>,
}
fn normalize_declarations(value:&Value,quilt:bool,skip_optional:bool)->Result<Value>{
 if !quilt || !value.is_array(){return Ok(value.clone());}
 let mut out=serde_json::Map::new();
 for row in value.as_array().unwrap(){
  let (id,requirement,optional)=if let Some(id)=row.as_str(){(id,Value::String("*".into()),false)}else{ensure!(row.get("unless").is_none(),"Conditional Quilt dependency needs manual loader review");let id=row["id"].as_str().context("Quilt dependency group needs manual loader review")?;(id,row.get("versions").cloned().unwrap_or(json!("*")),row["optional"].as_bool().unwrap_or(false))};
  if skip_optional&&optional{continue;}ensure!(out.insert(id.into(),requirement).is_none(),"Repeated Quilt constraints need manual loader review");
 }Ok(Value::Object(out))
}
fn normalize_quilt_optional(q:&Value,quilt:bool)->Result<Value>{
 let mut optional=q["recommends"].as_object().cloned().unwrap_or_default();
 if let Some(suggests)=q["suggests"].as_object(){for (id,r) in suggests{optional.entry(id.clone()).or_insert_with(||r.clone());}}
 if quilt {if let Some(rows)=q["depends"].as_array(){for row in rows{if row["optional"].as_bool()==Some(true){ensure!(row.get("unless").is_none(),"Conditional Quilt dependency needs manual loader review");let id=row["id"].as_str().context("Quilt optional dependency group needs manual review")?;ensure!(optional.insert(id.into(),row.get("versions").cloned().unwrap_or(json!("*"))).is_none(),"Repeated Quilt constraints need manual loader review");}}}}
 Ok(Value::Object(optional))
}
#[cfg(test)]
fn read_metadata<R: Read + std::io::Seek>(
    reader: R,
    file: &str,
    depth: u8,
    out: &mut Vec<Metadata>,
) -> Result<()> {
    read_metadata_for(reader, file, depth, out, None)
}
fn read_metadata_for<R: Read + std::io::Seek>(reader:R,file:&str,depth:u8,out:&mut Vec<Metadata>,loader:Option<&Loader>)->Result<()> {
    read_metadata_budget(reader, file, depth, out, &mut 0, &[], loader)
}
// Every recursively opened entry shares the same size/depth budget.
fn mod_entry<R:Read+std::io::Seek>(archive:&mut zip::ZipArchive<R>,name:&str,budget:&mut u64,limit:u64)->Result<Option<Vec<u8>>>{
    let f=match archive.by_name(name){Ok(f)=>f,Err(zip::result::ZipError::FileNotFound)=>return Ok(None),Err(e)=>return Err(e.into())};
    ensure!(f.size()<=limit,"Nested mod entry is too large");
    *budget=budget.checked_add(f.size()).context("Nested mod byte count overflow")?;
    ensure!(*budget<=128*1024*1024,"Nested mod metadata exceeds its byte limit");
    let mut data=Vec::new();f.take(limit+1).read_to_end(&mut data)?;
    ensure!(data.len() as u64<=limit,"Nested mod entry is too large");Ok(Some(data))
}
fn mod_manifest(bytes:Option<Vec<u8>>)->Result<BTreeMap<String,String>>{
    let mut entries=BTreeMap::new();let Some(bytes)=bytes else{return Ok(entries)};
    let text=std::str::from_utf8(&bytes)?.replace('\r',"");let mut key=String::new();
    for line in text.lines(){
        if line.is_empty(){break;}
        if let Some(rest)=line.strip_prefix(' '){if let Some(value)=entries.get_mut(&key){let value:&mut String=value;value.push_str(rest);}else{bail!("Orphaned manifest continuation");}}
        else if let Some((k,v))=line.split_once(": "){key=k.to_ascii_lowercase();ensure!(entries.insert(key.clone(),v.to_string()).is_none(),"Repeated manifest attribute");}
    }Ok(entries)
}
fn mod_manifest_entry<R:Read+std::io::Seek>(archive:&mut zip::ZipArchive<R>,budget:&mut u64)->Result<BTreeMap<String,String>>{
    let f=match archive.by_name("META-INF/MANIFEST.MF"){Ok(f)=>f,Err(zip::result::ZipError::FileNotFound)=>return Ok(BTreeMap::new()),Err(e)=>return Err(e.into())};
    // Signed JARs may have megabytes of per-class digests. Only the bounded
    // main section contains implementation versions and embedded-mod paths.
    let mut bytes=Vec::new();f.take(64*1024+1).read_to_end(&mut bytes)?;
    *budget+=bytes.len() as u64;ensure!(*budget<=128*1024*1024,"Nested mod metadata exceeds its byte limit");
    bytes.retain(|b|*b!=b'\r');
    if let Some(end)=bytes.windows(2).position(|p|p==b"\n\n"){bytes.truncate(end);}else{ensure!(bytes.len()<=64*1024,"Manifest main section is too large");}
    mod_manifest(Some(bytes))
}
fn read_metadata_budget<R: Read + std::io::Seek>(
    reader: R,
    file: &str,
    depth: u8,
    out: &mut Vec<Metadata>,
    budget: &mut u64,
    parents: &[(String,String)],
    loader: Option<&Loader>,
) -> Result<()> {
    ensure!(
        depth <= 4 && out.len() < 2048,
        "Nested mod metadata exceeds its inspection limit"
    );
    let mut archive = zip::ZipArchive::new(reader)?;
    ensure!(archive.len() <= 50_000, "Mod archive has too many entries");
    let first_row=out.len();
    let manifest=if matches!(loader,Some(Loader::Fabric|Loader::Quilt)){BTreeMap::new()}else{mod_manifest_entry(&mut archive,budget)?};
    let present: BTreeMap<_,_> = ["fabric.mod.json","quilt.mod.json","META-INF/mods.toml","META-INF/neoforge.mods.toml"].into_iter().map(|name|(name,archive.file_names().any(|entry|entry==name))).collect();
    let primary=match loader {
        Some(Loader::Fabric) if present["fabric.mod.json"]=>Some("fabric.mod.json"),
        Some(Loader::Quilt) if present["quilt.mod.json"]=>Some("quilt.mod.json"),
        Some(Loader::Quilt) if present["fabric.mod.json"]=>Some("fabric.mod.json"),
        Some(Loader::Forge) if present["META-INF/mods.toml"]=>Some("META-INF/mods.toml"),
        Some(Loader::Neoforge) if present["META-INF/neoforge.mods.toml"]=>Some("META-INF/neoforge.mods.toml"),
        Some(Loader::Neoforge) if present["META-INF/mods.toml"]=>Some("META-INF/mods.toml"),
        _=>None,
    };
    for name in ["fabric.mod.json", "quilt.mod.json"] {
        if primary.is_some_and(|selected|selected!=name){continue;}
        let value = if let Ok(f) = archive.by_name(name) {
            ensure!(f.size() <= 1024 * 1024, "Mod metadata is too large");
            *budget += f.size();
            ensure!(
                *budget <= 128 * 1024 * 1024,
                "Nested mod metadata exceeds its byte limit"
            );
            let mut bytes = Vec::new();
            f.take(1024 * 1024 + 1).read_to_end(&mut bytes)?;
            ensure!(bytes.len() <= 1024 * 1024, "Mod metadata is too large");
            Some(crate::fabric_json::parse(&bytes)?)
        } else {
            None
        };
        if let Some(v) = value {
            let quilt = name.starts_with("quilt");
            let q = if quilt { &v["quilt_loader"] } else { &v };
            let id = q["id"].as_str().context("Mod ID is missing")?;
            ensure!(
                !id.is_empty() && id.len() <= 128 && !id.chars().any(char::is_control),
                "Invalid mod ID"
            );
            let version = q["version"].as_str().unwrap_or("unknown");
            let client_only = if quilt {
                v["minecraft"]["environment"].as_str() == Some("client")
            } else {
                v["environment"].as_str() == Some("client")
            };
            out.push(Metadata {
                alias: false, optional: normalize_quilt_optional(q, quilt)?, checked_optional: Value::Null, breaks: normalize_declarations(&q["breaks"], quilt, false)?, conflicts: normalize_declarations(&q["conflicts"], quilt, false)?, server_optional: None, server_breaks: None,
                nested: depth > 0, parents:parents.to_vec(),
                id: id.into(),
                version: version.into(),
                depends: normalize_declarations(&q["depends"], quilt, true)?,
                file: file.into(),
                loader: if quilt { "quilt" } else { "fabric" }.into(),
                client_only,
                server_depends: None,
            });
            if let Some(provides) = q["provides"].as_array() {
                ensure!(provides.len() <= 128, "Too many mod aliases");
                for alias in provides {
                    let provided_version=alias["version"].as_str().unwrap_or(version);let mut alias_parents=parents.to_vec();alias_parents.push((id.into(),version.into()));
                    if let Some(alias) = alias.as_str().or_else(|| alias["id"].as_str()) {
                        out.push(Metadata {
                alias: true, optional: Value::Null, checked_optional: Value::Null, breaks: Value::Null, conflicts: Value::Null, server_optional: None, server_breaks: None,
                            nested: depth > 0, parents:alias_parents,
                            id: alias.into(),
                            version: provided_version.into(),
                            depends: Value::Null,
                            file: file.into(),
                            loader: if quilt { "quilt" } else { "fabric" }.into(),
                            client_only,
                            server_depends: None,
                        });
                    }
                }
            }
            if let Some(jars) = v["jars"].as_array() {
                ensure!(jars.len() <= 64, "Too many nested mod JARs");
                for jar in jars {
                    if let Some(name) = jar["file"].as_str() {
                        safe_relative(name)?;
                        let f = archive.by_name(name)?;
                        ensure!(f.size() <= 64 * 1024 * 1024, "Nested mod JAR is too large");
                        *budget += f.size();
                        ensure!(
                            *budget <= 128 * 1024 * 1024,
                            "Nested mod JARs exceed 128 MB"
                        );
                        let mut bytes = Vec::new();
                        f.take(64 * 1024 * 1024 + 1).read_to_end(&mut bytes)?;
                        ensure!(
                            bytes.len() <= 64 * 1024 * 1024,
                            "Nested mod JAR is too large"
                        );
                        let mut chain=parents.to_vec();chain.push((id.into(),version.into()));
                        read_metadata_budget(Cursor::new(bytes), file, depth + 1, out, budget, &chain, loader)?;
                    }
                }
            }
        }
    }
    for name in ["META-INF/mods.toml", "META-INF/neoforge.mods.toml"] {
        if primary.is_some_and(|selected|selected!=name){continue;}
        let document = if let Ok(f) = archive.by_name(name) {
            ensure!(f.size() <= 1024 * 1024, "Mod TOML metadata is too large");
            let mut text = String::new();
            f.take(1024 * 1024 + 1).read_to_string(&mut text)?;
            ensure!(text.len() <= 1024 * 1024, "Mod TOML metadata is too large");
            match toml::from_str::<toml::Value>(&text) {
                Ok(value)=>Some(value),
                // A generic inspection may discover a usable Fabric mod in a universal JAR.
                // A selected Forge/NeoForge load still parses its own metadata strictly.
                Err(_) if loader.is_none()&&out.iter().any(|m|m.file==file&&m.parents.as_slice()==parents&&["fabric","quilt"].contains(&m.loader.as_str()))=>None,
                Err(error)=>return Err(error.into()),
            }
        } else {
            None
        };
        if let Some(v) = document {
            let mods = v
                .get("mods")
                .and_then(toml::Value::as_array)
                .context("Mod TOML has no mod records")?;
            ensure!(mods.len() <= 128, "Too many TOML mod records");
            for m in mods {
                let id = m
                    .get("modId")
                    .and_then(toml::Value::as_str)
                    .context("TOML mod ID is missing")?;
                ensure!(
                    !id.is_empty() && id.len() <= 128 && !id.chars().any(char::is_control),
                    "Invalid TOML mod ID"
                );
                let dependencies = v
                    .get("dependencies")
                    .and_then(|d| d.get(id))
                    .and_then(toml::Value::as_array);
                let neo = name.contains("neoforge")
                    || dependencies
                        .map(|d| {
                            d.iter().any(|d| {
                                d.get("modId").and_then(toml::Value::as_str) == Some("neoforge")
                            })
                        })
                        .unwrap_or(false);
                let mut depends = serde_json::Map::new();
                let mut server_depends = serde_json::Map::new();
                let mut optional=serde_json::Map::new();let mut server_optional=serde_json::Map::new();let mut breaks=serde_json::Map::new();let mut server_breaks=serde_json::Map::new();let mut conflicts=serde_json::Map::new();
                if let Some(dependencies) = dependencies {
                    for d in dependencies {
                        if let Some(key) = d.get("modId").and_then(toml::Value::as_str) {
                            let requirement = json!(d
                                .get("versionRange")
                                .and_then(toml::Value::as_str)
                                .unwrap_or("*"));
                            let side = d
                                .get("side")
                                .and_then(toml::Value::as_str)
                                .unwrap_or("BOTH");
                            let kind=d.get("type").and_then(toml::Value::as_str).unwrap_or(if d.get("mandatory").and_then(toml::Value::as_bool)==Some(false){"optional"}else{"required"});
                            ensure!(["required","optional","incompatible","discouraged"].contains(&kind),"Unsupported dependency type requires manual review");
                            if side != "SERVER" {match kind{"optional"=>{optional.insert(key.into(),requirement.clone());},"incompatible"=>{breaks.insert(key.into(),requirement.clone());},"discouraged"=>{conflicts.insert(key.into(),requirement.clone());},_=>{depends.insert(key.into(),requirement.clone());}}}
                            if side != "CLIENT" {match kind{"optional"=>{server_optional.insert(key.into(),requirement);},"incompatible"=>{server_breaks.insert(key.into(),requirement);},"discouraged"=>{},_=>{server_depends.insert(key.into(),requirement);}}}

                        }
                    }
                }
                let version = m
                    .get("version")
                    .and_then(toml::Value::as_str)
                    .unwrap_or("unknown");
                let version=if version=="${file.jarVersion}"{manifest.get("implementation-version").map(String::as_str).unwrap_or("unknown")}else{version};
                out.push(Metadata {
                nested: depth > 0, parents:parents.to_vec(),
                    id: id.into(),
                    version: version.into(),
                    alias: false, optional: Value::Object(optional.clone()), checked_optional: Value::Object(optional), breaks: Value::Object(breaks), conflicts: Value::Object(conflicts), server_optional: Some(Value::Object(server_optional)), server_breaks: Some(Value::Object(server_breaks)),
                    depends: Value::Object(depends),
                    file: file.into(),
                    loader: if neo { "neoforge" } else { "forge" }.into(),
                    client_only: false,
                    server_depends: Some(Value::Object(server_depends)),
                });
            }
        }
    }
    // Forge/NeoForge resolve declared jar-in-jar entries even when their outer
    // container is a language/library JAR without its own mods.toml.
    if loader.is_none()||matches!(loader,Some(Loader::Forge|Loader::Neoforge)){
        let mut paths=std::collections::BTreeSet::new();
        if let Some(bytes)=mod_entry(&mut archive,"META-INF/jarjar/metadata.json",budget,1024*1024)?{
            let metadata:Value=serde_json::from_slice(&bytes)?;
            let jars=metadata["jars"].as_array().context("Jar-in-jar metadata has no entries")?;
            ensure!(jars.len()<=64,"Too many nested mod JARs");
            for jar in jars {let path=jar["path"].as_str().context("Jar-in-jar path is missing")?;safe_relative(path)?;ensure!(path.ends_with(".jar"),"Nested mod entry is not a JAR");paths.insert(path.to_string());}
        }
        // Connector declares its real mod JAR in the manifest instead of Forge's
        // jarjar JSON. Follow it only with the corresponding registered locator.
        if let Some(path)=manifest.get("embedded-dependencies-mod"){
            let locator=mod_entry(&mut archive,"META-INF/services/net.minecraftforge.forgespi.locating.IModLocator",budget,64*1024)?;
            let registered=locator.as_ref().and_then(|b|std::str::from_utf8(b).ok()).is_some_and(|s|s.lines().any(|l|l.split('#').next().unwrap_or("").trim()=="org.sinytra.connector.locator.ConnectorEarlyLocator"));
            if registered {safe_relative(path)?;ensure!(path.ends_with(".jar"),"Embedded mod entry is not a JAR");paths.insert(path.clone());}
        }
        ensure!(paths.len()<=64,"Too many nested mod JARs");
        let mut chain=parents.to_vec();
        for parent in &out[first_row..] {if parent.parents==parents&&!parent.alias&&["forge","neoforge"].contains(&parent.loader.as_str()){chain.push((parent.id.clone(),parent.version.clone()));}}
        for path in paths {
            let bytes=mod_entry(&mut archive,&path,budget,64*1024*1024)?.context("Declared nested mod JAR is missing")?;
            read_metadata_budget(Cursor::new(bytes),file,depth+1,out,budget,&chain,loader)?;
        }
    }
    Ok(())
}
fn matching(loader: &str, target: &Loader) -> bool {
    loader == target.key() || (loader == "fabric" && *target == Loader::Quilt)
}
#[derive(serde::Serialize)]
pub struct ModDescriptor {
    pub id: String,
    pub version: String,
    pub loader: String,
    pub minecraft: Vec<String>,
    pub client_only: bool,
}
fn descriptor(m: Metadata) -> ModDescriptor {
    let minecraft = if let Some(d) = m.depends.as_object() {
        match d.get("minecraft").unwrap_or(&Value::Null) {
            Value::String(s) => vec![s.clone()],
            Value::Array(a) => a
                .iter()
                .filter_map(Value::as_str)
                .map(str::to_string)
                .collect(),
            _ => Vec::new(),
        }
    } else if let Some(d) = m.depends.as_array() {
        d.iter()
            .filter(|d| d["id"].as_str() == Some("minecraft"))
            .flat_map(|d| match &d["versions"] {
                Value::String(s) => vec![s.clone()],
                Value::Array(a) => a
                    .iter()
                    .filter_map(Value::as_str)
                    .map(str::to_string)
                    .collect(),
                _ => Vec::new(),
            })
            .collect()
    } else {
        Vec::new()
    };
    ModDescriptor {
        id: m.id,
        version: m.version,
        loader: m.loader,
        minecraft,
        client_only: m.client_only,
    }
}
pub fn inspect_mod(path: &Path) -> Result<Vec<ModDescriptor>> {inspect_mod_for(path,None)}
pub fn inspect_mod_for(path: &Path,loader:Option<&Loader>) -> Result<Vec<ModDescriptor>> {
    ensure!(
        fs::metadata(path)?.len() <= 512 * 1024 * 1024,
        "Mod JAR exceeds 512 MB"
    );
    crate::safe_archive::inspect(path)?;
    let mut metadata = Vec::new();
    read_metadata_for(
        fs::File::open(path)?,
        path.file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("mod.jar"),
        0,
        &mut metadata,
        loader,
    )?;
    Ok(metadata.into_iter().map(descriptor).collect())
}
pub fn archive_mod_descriptors(
    path: &Path,
    index: usize,
    name: &str,
) -> Result<Vec<ModDescriptor>> {
    archive_mod_descriptors_for(path,index,name,None)
}
pub fn archive_mod_descriptors_for(path:&Path,index:usize,name:&str,loader:Option<&Loader>)->Result<Vec<ModDescriptor>> {
    let bytes = crate::safe_archive::metadata(path, index, 64 * 1024 * 1024)?;
    let mut metadata = Vec::new();
    read_metadata_for(Cursor::new(bytes), name, 0, &mut metadata,loader)?;
    Ok(metadata.into_iter().map(descriptor).collect())
}
fn requirement_matches(version:&str, requirement:&Value,loader:&str)->bool {
    if let Some(s)=requirement.as_str(){return version_satisfies_for(version,s,loader)!=Some(false);}
    if let Some(a)=requirement.as_array(){return a.iter().filter_map(Value::as_str).any(|s|version_satisfies_for(version,s,loader)!=Some(false));}true
}
fn effective_metadata(metadata:Vec<Metadata>, builtins:&BTreeMap<String,String>)->Vec<Metadata>{
    let mut groups:BTreeMap<String,Vec<Metadata>>=BTreeMap::new();
    for m in metadata {groups.entry(m.id.clone()).or_default().push(m);}
    let mut selected=Vec::new();let mut choices=Vec::new();
    for (_,mut candidates) in groups {
        let roots:Vec<_>=candidates.iter().filter(|m|!m.nested&&!m.alias).cloned().collect();
        if !roots.is_empty(){selected.extend(roots);continue;}
        candidates.sort_by(|a,b|{let av=semver::Version::parse(&a.version);let bv=semver::Version::parse(&b.version);match(av,bv){(Ok(a),Ok(b))=>b.cmp(&a),_=>b.version.cmp(&a.version)}});
        candidates.dedup_by(|a,b|a.version==b.version&&a.depends==b.depends);choices.push(candidates);
    }
    let available:std::collections::BTreeSet<_>=selected.iter().chain(choices.iter().flatten()).map(|m|m.id.clone()).collect();
    fn active(m:&Metadata,rows:&[Metadata])->bool{m.parents.iter().all(|(id,v)|rows.iter().any(|r|r.id==*id&&r.version==*v))}
    fn valid(rows:&[Metadata],builtins:&BTreeMap<String,String>,available:&std::collections::BTreeSet<String>,final_pass:bool)->bool {
        let mut versions=builtins.clone();for m in rows.iter().filter(|m|active(m,rows)){versions.insert(m.id.clone(),m.version.clone());}
        rows.iter().filter(|m|active(m,rows)).all(|m|m.depends.as_object().map(|deps|deps.iter().all(|(id,r)|versions.get(id).map(|v|requirement_matches(v,r,&m.loader)).unwrap_or(!final_pass||!available.contains(id)))).unwrap_or(true))
    }
    fn search(at:usize,choices:&[Vec<Metadata>],rows:&mut Vec<Metadata>,builtins:&BTreeMap<String,String>,available:&std::collections::BTreeSet<String>,budget:&mut usize)->bool{
        if *budget==0{return false;}*budget-=1;
        if at==choices.len(){return valid(rows,builtins,available,true);}
        for candidate in &choices[at]{rows.push(candidate.clone());if valid(rows,builtins,available,false)&&search(at+1,choices,rows,builtins,available,budget){return true;}rows.pop();}false
    }
    let original=selected.clone();let mut budget=10000;
    if !search(0,&choices,&mut selected,builtins,&available,&mut budget){selected=original;for group in choices{if let Some(first)=group.into_iter().next(){selected.push(first);}}}
    let selection=selected.clone();selected.retain(|m|active(m,&selection));
    selected
}
pub fn attention_summary(checks:&[Check])->String {
    let errors:Vec<_>=checks.iter().filter(|c|c.level=="error").collect();
    let mut text=format!("MODPACK NEEDS ATTENTION — {} issue(s).",errors.len());
    for error in errors.iter().take(8){text.push_str(&format!("\n{}: {}",error.title,error.detail));}
    if errors.len()>8{text.push_str("\nReview technical details for the remaining issues.");}text
}
pub fn scan(game: &Path, i: &Instance) -> Result<Vec<Check>> {
    scan_for(game, i, false)
}
pub fn scan_for(game: &Path, i: &Instance, server: bool) -> Result<Vec<Check>> {
    scan_excluding(game,i,server,&std::collections::BTreeSet::new())
}
pub fn scan_excluding(game:&Path,i:&Instance,server:bool,excluded:&std::collections::BTreeSet<String>)->Result<Vec<Check>> {
    crate::tasks::check()?;
    let mods = safe_join(game, "mods")?;
    let mut metadata = Vec::new();
    let mut checks = Vec::new();
    if !mods.exists() {
        return Ok(checks);
    }
    for entry in fs::read_dir(&mods)? {
        let entry = entry?;
        let path = entry.path();
        if path.extension().and_then(|s| s.to_str()) != Some("jar") {
            continue;
        }
        ensure!(
            !entry.file_type()?.is_symlink(),
            "Mod files cannot be symbolic links"
        );
        let name = entry.file_name().to_string_lossy().into_owned();
        safe_join(&mods, &name)?;
        if excluded.contains(&name){continue;}
        match crate::safe_archive::inspect(&path)
            .and_then(|_| read_metadata_for(fs::File::open(&path)?, &name, 0, &mut metadata,Some(&i.loader)))
        {
            Ok(()) => {}
            Err(e) => {
                // A user pause/cancel is control flow, not evidence of a broken JAR.
                crate::tasks::check()?;
                checks.push(Check::new("error","Unreadable mod",format!("{name}: {e}")));
            },
        }
    }
    if server {
        metadata.retain(|m| !m.client_only);
        for m in &mut metadata {
            if let Some(depends) = &m.server_depends {
                m.depends = depends.clone();
                m.checked_optional=m.server_optional.clone().unwrap_or(Value::Null);m.optional=m.checked_optional.clone();m.breaks=m.server_breaks.clone().unwrap_or(Value::Null);
            }
        }
    }
    let mut ids = BTreeMap::from([
        ("minecraft".into(), i.minecraft.clone()),
        ("java".into(), i.java_major.to_string()),
    ]);
    if i.loader != Loader::Vanilla {
        let key = match i.loader {
            Loader::Fabric => "fabricloader",
            Loader::Quilt => "quilt_loader",
            Loader::Forge => "forge",
            Loader::Neoforge => "neoforge",
            _ => unreachable!(),
        };
        ids.insert(key.into(), i.loader_version.clone().unwrap_or_default());
        if i.loader == Loader::Quilt {
            ids.insert(
                "fabricloader".into(),
                i.loader_version.clone().unwrap_or_default(),
            );
        }
    }
    let mut roots: BTreeMap<String,String> = BTreeMap::new();
    for m in metadata.iter().filter(|m|!m.nested&&!m.alias) {
        if let Some(other)=roots.insert(m.id.clone(),m.file.clone()) {if other!=m.file {
            checks.push(Check::new("error","MOD CONFLICT",format!("{} is included twice: {} and {}",m.id,other,m.file)));
        }}
        if !metadata.iter().any(|other|other.file==m.file&&matching(&other.loader,&i.loader)) {
            checks.push(Check::new("error","Wrong mod loader",format!("{} requires {}; selected {}",m.file,m.loader,i.loader.key())));
        }
    }
    let candidates:Vec<_>=metadata.into_iter().filter(|m|matching(&m.loader,&i.loader)).collect();
    let metadata=effective_metadata(candidates,&ids);
    for m in &metadata {ids.insert(m.id.clone(),m.version.clone());}
    for m in &metadata {
        if !matching(&m.loader, &i.loader) {
            continue;
        }
        for (kind,declarations,hard) in [("Optional dependency",&m.checked_optional,true),("Incompatible mods",&m.breaks,true),("Discouraged mods",&m.conflicts,false)] {
            if let Some(deps)=declarations.as_object(){for (id,requirement) in deps {
                if let Some(found)=ids.get(id){let matched=requirement_result(found,requirement,&m.loader);let bad=if kind=="Optional dependency"{matched==Some(false)}else{matched==Some(true)};
                    if bad{checks.push(Check::new(if hard{"error"}else{"warning"},kind,format!("{} conflicts with {} {}; installed {}",m.id,id,requirement,found)));}
                    else if matched.is_none(){checks.push(Check::new("warning","Unverified dependency",format!("{} has an unverified constraint for {}",m.id,id)));}
                }
            }}
        }
        if let Some(depends) = m.depends.as_object() {
            for (id, requirement) in depends {
                let Some(found) = ids.get(id) else {
                    checks.push(Check::new(
                        "error",
                        "Missing dependency",
                        format!("{} requires {}", m.id, id),
                    ));
                    continue;
                };
                let predicates: Vec<_> = if let Some(s) = requirement.as_str() {
                    vec![s]
                } else {
                    requirement
                        .as_array()
                        .map(|a| a.iter().filter_map(Value::as_str).collect())
                        .unwrap_or_default()
                };
                if !predicates.is_empty()
                    && predicates
                        .iter()
                        .all(|r| version_satisfies_for(found, r,&m.loader) == Some(false))
                {
                    checks.push(Check::new(
                        "error",
                        "Incompatible dependency",
                        format!(
                            "{} requires {} {}; installed {}",
                            m.id,
                            id,
                            predicates.join(" or "),
                            found
                        ),
                    ));
                }
            }
        } else if let Some(depends) = m.depends.as_array() {
            for d in depends {
                if d["optional"].as_bool() == Some(true) {
                    continue;
                }
                if let Some(id) = d["id"].as_str() {
                    if !ids.contains_key(id) {
                        checks.push(Check::new(
                            "error",
                            "Missing Quilt dependency",
                            format!("{} requires {id}", m.id),
                        ));
                    }
                }
            }
        }
    }
    Ok(checks)
}
fn requirement_result(version:&str,requirement:&Value,loader:&str)->Option<bool>{
 if let Some(s)=requirement.as_str(){return version_satisfies_for(version,s,loader);}
 if let Some(rows)=requirement.as_array(){let results:Vec<_>=rows.iter().filter_map(Value::as_str).map(|s|version_satisfies_for(version,s,loader)).collect();if results.iter().any(|r|*r==Some(true)){return Some(true);}if !results.is_empty()&&results.iter().all(Option::is_some){return Some(false);}}
 None
}
#[derive(Clone,Serialize,Deserialize)]
pub struct DependencyFact {pub mod_id:String,pub file:String,pub dependency:String,pub kind:String,pub status:String,pub requested:Value,pub installed:Option<String>}
pub fn dependency_facts(game:&Path,instance:&Instance)->Result<Vec<DependencyFact>>{
 let mut metadata=Vec::new();let mut facts=Vec::new();let folder=game.join("mods");if !folder.exists(){return Ok(facts);}
 for entry in fs::read_dir(folder)?{let entry=entry?;let name=entry.file_name().to_string_lossy().into_owned();if !name.ends_with(".jar"){continue;}ensure!(!entry.file_type()?.is_symlink(),"Mod links are not allowed");read_metadata_for(fs::File::open(entry.path())?,&name,0,&mut metadata,Some(&instance.loader))?;}
 let mut versions=BTreeMap::from([("minecraft".into(),instance.minecraft.clone()),("java".into(),instance.java_major.to_string())]);
 if instance.loader!=Loader::Vanilla{let key=match instance.loader{Loader::Fabric=>"fabricloader",Loader::Quilt=>"quilt_loader",Loader::Forge=>"forge",Loader::Neoforge=>"neoforge",_=>unreachable!()};versions.insert(key.into(),instance.loader_version.clone().unwrap_or_default());if instance.loader==Loader::Quilt{versions.insert("fabricloader".into(),instance.loader_version.clone().unwrap_or_default());}}
 let builtin=versions.clone();
 for m in metadata.iter().filter(|m|!m.nested&&!m.alias&&!matching(&m.loader,&instance.loader)){facts.push(DependencyFact{mod_id:m.id.clone(),file:m.file.clone(),dependency:m.id.clone(),kind:"WRONG LOADER".into(),status:"CONFLICTING".into(),requested:json!(m.loader),installed:Some(instance.loader.key().into())});}
 let selected=effective_metadata(metadata.into_iter().filter(|m|matching(&m.loader,&instance.loader)).collect(),&versions);
 for m in &selected{versions.insert(m.id.clone(),m.version.clone());}
 for m in &selected{if !m.alias{facts.push(DependencyFact{mod_id:m.id.clone(),file:m.file.clone(),dependency:m.id.clone(),kind:"PROVIDED".into(),status:if m.nested{"PROVIDED AS NESTED"}else{"PROVIDED BY PACK"}.into(),requested:Value::Null,installed:Some(m.version.clone())});}
  for (kind,declarations) in [("REQUIRED",&m.depends),("OPTIONAL",&m.optional),("INCOMPATIBLE",&m.breaks)]{if let Some(rows)=declarations.as_object(){for (id,requirement) in rows{
   let installed=versions.get(id).cloned();let status=if let Some(ref version)=installed{let matches=requirement_result(version,requirement,&m.loader);if matches.is_none(){"UNVERIFIED"}else if kind=="INCOMPATIBLE"&&matches==Some(true){"CONFLICTING"}else if kind!="INCOMPATIBLE"&&matches==Some(false){if id=="minecraft"{"WRONG MINECRAFT VERSION"}else{"CONFLICTING"}}else if builtin.contains_key(id){"BUILTIN"}else if selected.iter().any(|provider|provider.id==*id&&provider.nested){"PROVIDED AS NESTED"}else{"PROVIDED BY PACK"}}else if kind=="REQUIRED"{"MISSING"}else{"NOT PRESENT"};
   facts.push(DependencyFact{mod_id:m.id.clone(),file:m.file.clone(),dependency:id.clone(),kind:kind.into(),status:status.into(),requested:requirement.clone(),installed});
  }}}
 }Ok(facts)
}
#[derive(Clone,Serialize,Deserialize)]
pub struct ResolutionRemoval {
 pub path:String,pub mod_id:String,pub version:String,pub project_id:Option<String>,pub version_id:Option<String>,
 pub sha256:String,pub reason:String,pub timestamp:u64,
}
#[derive(Clone,Serialize,Deserialize)]
pub struct Resolution {pub recommended:bool,pub removals:Vec<ResolutionRemoval>,pub remaining:usize,pub notice:String,#[serde(default)]pub facts:Vec<DependencyFact>}
/// Read-only bounded breadth-first search. Every candidate is checked by the existing
/// nested-aware full graph scanner; no filename-based compatibility decisions.
pub fn resolution(game:&Path,instance:&Instance)->Result<Resolution>{
 use std::collections::{BTreeSet,VecDeque};
 let mut metadata=Vec::new();let mut files=BTreeSet::new();
 for entry in fs::read_dir(game.join("mods"))?{let entry=entry?;let name=entry.file_name().to_string_lossy().into_owned();if !name.ends_with(".jar"){continue;}ensure!(!entry.file_type()?.is_symlink(),"Mod links are not allowed");crate::safe_archive::inspect(&entry.path())?;read_metadata_for(fs::File::open(entry.path())?,&name,0,&mut metadata,Some(&instance.loader))?;files.insert(name);}
 let facts=dependency_facts(game,instance)?;let unverified=facts.iter().any(|f|f.kind!="OPTIONAL"&&f.status=="UNVERIFIED");
 let mut queue=VecDeque::from([BTreeSet::<String>::new()]);let mut visited=BTreeSet::new();let mut budget=128;
 while let Some(excluded)=queue.pop_front(){crate::tasks::check()?;if budget==0{break;}budget-=1;if !visited.insert(excluded.clone()){continue;}
  let checks=scan_excluding(game,instance,false,&excluded)?;let errors:Vec<_>=checks.iter().filter(|c|c.level=="error").collect();
  if errors.is_empty(){
   let core=excluded.iter().any(|file|metadata.iter().any(|m|!m.nested&&m.file==*file&&["fabric-api","quilted_fabric_api","forge","neoforge","minecraft"].contains(&m.id.as_str())));
   let too_large=excluded.len()>8 || excluded.len()>1&&excluded.len()*2>=files.len() || !excluded.is_empty()&&excluded.len()==files.len();
   let mut removals=Vec::new();
   for file in &excluded{let root=metadata.iter().find(|m|!m.nested&&m.file==*file).context("Root mod metadata missing")?;
    let wrong_loader=!metadata.iter().any(|m|m.file==*file&&matching(&m.loader,&instance.loader));
    let reason=if wrong_loader{format!("This file does not support {} {}.",instance.loader.key(),instance.loader_version.as_deref().unwrap_or(""))}else{"Required by the smallest graph-validated solution; keeping this file leaves a dependency/version conflict.".into()};
    removals.push(ResolutionRemoval{path:format!("mods/{file}"),mod_id:root.id.clone(),version:root.version.clone(),project_id:None,version_id:None,sha256:crate::safe_archive::sha256(&game.join("mods").join(file))?,reason,timestamp:0});
   }
   return Ok(Resolution{recommended:!core&&!too_large&&!unverified&&!removals.is_empty(),remaining:files.len()-removals.len(),removals,facts,notice:if core||too_large||unverified{"AUTOMATIC RESOLUTION NOT RECOMMENDED — a core or large part of this pack would be removed. Manual review is required."}else{"Only APPLY RESOLUTION changes staging. All remaining mods passed the complete dependency/loader scan."}.into()});
  }
  if excluded.len()>=8{continue;}
  let error=errors[0];let mut candidates=BTreeSet::new();
  match error.title.as_str(){
   "Wrong mod loader"=>for m in &metadata{if !m.nested&&!excluded.contains(&m.file)&&!metadata.iter().any(|other|other.file==m.file&&matching(&other.loader,&instance.loader)){candidates.insert(m.file.clone());}},
   "MOD CONFLICT"=>{let id=error.detail.split_whitespace().next().unwrap_or("");for m in metadata.iter().filter(|m|!m.nested&&m.id==id&&!excluded.contains(&m.file)){candidates.insert(m.file.clone());}},
   "Incompatible mods"|"Optional dependency"=>{let ids:Vec<_>=error.detail.split_whitespace().collect();let affected=[ids.first().copied().unwrap_or(""),ids.get(3).copied().unwrap_or("")];for m in metadata.iter().filter(|m|affected.contains(&m.id.as_str())&&!excluded.contains(&m.file)){candidates.insert(m.file.clone());}},
   "Missing dependency"|"Missing Quilt dependency"|"Incompatible dependency"=>{let id=error.detail.split_whitespace().next().unwrap_or("");for m in metadata.iter().filter(|m|m.id==id&&!excluded.contains(&m.file)){candidates.insert(m.file.clone());}},
   _=>{}
  }
  for candidate in candidates{let mut next=excluded.clone();next.insert(candidate);queue.push_back(next);}
 }
 Ok(Resolution{recommended:false,removals:Vec::new(),remaining:files.len(),facts,notice:"AUTOMATIC RESOLUTION NOT RECOMMENDED — no small, fully validated removal-only solution was found. Review the pack manually.".into()})
}

fn numeric(s: &str) -> Option<Vec<u64>> {
    let clean = s.split(['-', '+']).next()?;
    let mut parts = Vec::new();
    for part in clean.split('.') {
        parts.push(part.parse().ok()?);
    }
    if parts.is_empty() {
        return None;
    }
    parts.resize(4, 0);
    Some(parts)
}
fn version_order(a:&str,b:&str)->Option<std::cmp::Ordering>{
 fn semantic(s:&str)->Option<semver::Version>{let (core,suffix)=s.split_once('-').map(|(a,b)|(a,format!("-{b}"))).unwrap_or((s,String::new()));let core=core.split('+').next()?;let mut components:Vec<_>=core.split('.').collect();if components.len()>3||components.iter().any(|x|x.parse::<u64>().is_err()){return None;}while components.len()<3{components.push("0");}let mut v=semver::Version::parse(&format!("{}{suffix}",components.join("."))).ok()?;v.build=semver::BuildMetadata::EMPTY;Some(v)}
 if let (Some(a),Some(b))=(semantic(a),semantic(b)){return Some(a.cmp(&b));}
 if a.contains('-')||b.contains('-'){return None;}Some(numeric(a)?.cmp(&numeric(b)?))
}
fn version_satisfies_for(version:&str,predicate:&str,loader:&str)->Option<bool>{
    let p=predicate.trim();
    // Maven's unbracketed version is a recommendation (unbounded), whereas
    // Fabric/Quilt literals are exact. Keep the declared text for review.
    if ["forge","neoforge"].contains(&loader)&&!p.is_empty()&&!p.starts_with(['[','('])&&p.len()<=1024&&!p.chars().any(|c|c.is_whitespace()||"<>=^~*|,".contains(c)) {return Some(true);}
    version_satisfies(version,p)
}
pub fn version_satisfies(version: &str, predicate: &str) -> Option<bool> {
    let predicate = predicate.trim();
    if predicate.starts_with('[')||predicate.starts_with('(') {
        let ranges=regex::Regex::new(r"[\[(][^\]\)]*[\])]").ok()?;
        let parts:Vec<_>=ranges.find_iter(predicate).map(|m|m.as_str()).collect();
        if parts.len()>1 {let results:Vec<_>=parts.into_iter().map(|p|version_satisfies(version,p)).collect();return if results.contains(&Some(true)){Some(true)}else if results.iter().all(Option::is_some){Some(false)}else{None};}
    }
    if (predicate.starts_with('[') || predicate.starts_with('('))
        && (predicate.ends_with(']') || predicate.ends_with(')'))
    {
        let inside = &predicate[1..predicate.len() - 1];
        let actual = version;
        if let Some((low, high)) = inside.split_once(',') {
            let lower = if low.trim().is_empty() {
                true
            } else {
                let comparison = version_order(actual,low.trim())?;
                if predicate.starts_with('[') {
                    comparison != std::cmp::Ordering::Less
                } else {
                    comparison == std::cmp::Ordering::Greater
                }
            };
            let upper = if high.trim().is_empty() {
                true
            } else {
                let comparison = version_order(actual,high.trim())?;
                if predicate.ends_with(']') {
                    comparison != std::cmp::Ordering::Greater
                } else {
                    comparison == std::cmp::Ordering::Less
                }
            };
            return Some(lower && upper);
        }
        if predicate.starts_with('[') && predicate.ends_with(']') {
            return Some(version_order(actual,inside)?==std::cmp::Ordering::Equal);
        }
        return None;
    }
    if predicate == "*" || predicate.is_empty() {
        return Some(true);
    }
    if predicate.contains("||") {
        let results: Vec<_> = predicate
            .split("||")
            .map(|p| version_satisfies(version, p))
            .collect();
        return if results.iter().any(|r| *r == Some(true)) {
            Some(true)
        } else if results.iter().all(Option::is_some) {
            Some(false)
        } else {
            None
        };
    }
    if predicate.split_whitespace().count() > 1 {
        let mut valid = true;
        for p in predicate.split_whitespace() {
            valid &= version_satisfies(version, p)?;
        }
        return Some(valid);
    }
    let (op, target) = for_operator(predicate);
    if target.contains('*') || target.ends_with(".x") || target.ends_with(".X") {
        let prefix = target.trim_end_matches(['*', 'x', 'X']).trim_end_matches('.');
        return Some(version == prefix || version.starts_with(&format!("{prefix}.")));
    }
    if version==target&&op=="="{return Some(true);}
    let comparison=version_order(version,target)?;
    let a = numeric(version)?;
    let b = numeric(target)?;
    Some(match op {
        ">=" => comparison!=std::cmp::Ordering::Less,
        "<=" => comparison!=std::cmp::Ordering::Greater,
        ">" => comparison==std::cmp::Ordering::Greater,
        "<" => comparison==std::cmp::Ordering::Less,
        "^" => {
            let fixed = b.iter().position(|n| *n != 0).unwrap_or(2).min(2);
            comparison!=std::cmp::Ordering::Less && a[..=fixed] == b[..=fixed]
        }
        "~" => comparison!=std::cmp::Ordering::Less && a[0] == b[0] && (!target.contains('.') || a[1] == b[1]),
        _ => comparison==std::cmp::Ordering::Equal,
    })
}
fn for_operator(p: &str) -> (&str, &str) {
    for op in [">=", "<=", ">", "<", "=", "^", "~"] {
        if let Some(rest) = p.strip_prefix(op) {
            return (op, rest);
        }
    }
    ("=", p)
}

#[cfg(test)]
mod posttest_dependency_graph_tests {
 use super::*;use std::io::Write;
 fn jar(game:&Path,name:&str,metadata:&str,value:Value,nested:Option<Vec<u8>>){fs::create_dir_all(game.join("mods")).unwrap();let file=fs::File::create(game.join("mods").join(name)).unwrap();let mut zip=zip::ZipWriter::new(file);let options=zip::write::SimpleFileOptions::default();zip.start_file(metadata,options).unwrap();zip.write_all(if metadata.ends_with("toml"){value.as_str().unwrap().as_bytes().to_vec()}else{serde_json::to_vec(&value).unwrap()}.as_slice()).unwrap();if let Some(bytes)=nested{zip.start_file("META-INF/jars/module.jar",options).unwrap();zip.write_all(&bytes).unwrap();}zip.finish().unwrap();}
 fn fabric(id:&str)->Value {json!({"schemaVersion":1,"id":id,"version":"1.0.0"})}
 fn instance(loader:Loader)->Instance {let mut i=crate::model::test_instance();i.minecraft="1.20.1".into();i.loader=loader;i.loader_version=Some(if i.loader==Loader::Forge{"47.4.10"}else if i.loader==Loader::Neoforge{"20.1.0"}else{"0.15.11"}.into());i}
 fn keep(game:&Path,loader:&str,n:usize){for x in 0..n {if loader=="fabric"{jar(game,&format!("keep{x}.jar"),"fabric.mod.json",fabric(&format!("keep{x}")),None);}else{jar(game,&format!("keep{x}.jar"),"META-INF/neoforge.mods.toml",json!(format!("[[mods]]\nmodId='keep{x}'\nversion='1.0.0'\n")),None);}}}
 #[test] fn hard_breaks_include_actual_alias_provider_and_propose_a_minimal_file(){let t=tempfile::tempdir().unwrap();let g=t.path();let mut a=fabric("consumer");a["breaks"]=json!({"provided":"*"});let mut b=fabric("provider");b["provides"]=json!([{"id":"provided","version":"2.0.0"}]);jar(g,"consumer.jar","fabric.mod.json",a,None);jar(g,"provider.jar","fabric.mod.json",b,None);keep(g,"fabric",3);let i=instance(Loader::Fabric);assert!(scan(g,&i).unwrap().iter().any(|c|c.title=="Incompatible mods"));let proposal=resolution(g,&i).unwrap();assert!(proposal.recommended,"{}",proposal.notice);assert_eq!(proposal.removals.len(),1);assert!(proposal.facts.iter().any(|f|f.kind=="INCOMPATIBLE"&&f.status=="CONFLICTING"));assert!(g.join("mods/consumer.jar").exists()&&g.join("mods/provider.jar").exists());}
 #[test] fn neo_optional_absent_is_allowed_present_wrong_version_is_checked(){let t=tempfile::tempdir().unwrap();let g=t.path();jar(g,"consumer.jar","META-INF/neoforge.mods.toml",json!("[[mods]] # comment\nmodId='consumer'\nversion='1.0.0'\n[[dependencies.consumer]]\nmodId='provider'\ntype='optional'\nversionRange='[2.0,)'\nside='CLIENT'\n"),None);let i=instance(Loader::Neoforge);assert!(!scan(g,&i).unwrap().iter().any(|c|c.level=="error"));jar(g,"provider.jar","META-INF/neoforge.mods.toml",json!("[[mods]]\nmodId='provider'\nversion='1.0.0'\n"),None);assert!(scan(g,&i).unwrap().iter().any(|c|c.title=="Optional dependency"));assert!(dependency_facts(g,&i).unwrap().iter().any(|f|f.kind=="OPTIONAL"&&f.status=="CONFLICTING"));}
 #[test] fn quilt_array_versions_and_complex_groups_are_not_presence_only(){let t=tempfile::tempdir().unwrap();let g=t.path();jar(g,"consumer.jar","quilt.mod.json",json!({"quilt_loader":{"id":"consumer","version":"1.0.0","depends":[{"id":"minecraft","versions":">=1.21"},{"id":"optional","versions":"*","optional":true}]}}),None);let i=instance(Loader::Quilt);assert!(scan(g,&i).unwrap().iter().any(|c|c.title=="Incompatible dependency"));let facts=dependency_facts(g,&i).unwrap();assert!(facts.iter().any(|f|f.status=="WRONG MINECRAFT VERSION"));assert!(facts.iter().any(|f|f.kind=="OPTIONAL"&&f.status=="NOT PRESENT"));jar(g,"consumer.jar","quilt.mod.json",json!({"quilt_loader":{"id":"consumer","version":"1.0.0","depends":[{"any":["a","b"]}]}}),None);assert!(scan(g,&i).unwrap().iter().any(|c|c.title=="Unreadable mod"));assert!(resolution(g,&i).is_err());}
 #[test] fn provided_aliases_and_embedded_modules_are_not_root_duplicates(){let t=tempfile::tempdir().unwrap();let g=t.path();let temp=tempfile::tempdir().unwrap();jar(temp.path(),"module.jar","fabric.mod.json",fabric("module"),None);let module=fs::read(temp.path().join("mods/module.jar")).unwrap();let mut a=fabric("a");a["provides"]=json!(["shared-alias"]);a["jars"]=json!([{"file":"META-INF/jars/module.jar"}]);let mut b=fabric("b");b["provides"]=json!(["shared-alias"]);b["jars"]=json!([{"file":"META-INF/jars/module.jar"}]);b["depends"]=json!({"module":">=1.0.0"});jar(g,"a.jar","fabric.mod.json",a,None.or(Some(module.clone())));jar(g,"b.jar","fabric.mod.json",b,Some(module));let i=instance(Loader::Fabric);assert!(!scan(g,&i).unwrap().iter().any(|c|c.level=="error"));assert!(dependency_facts(g,&i).unwrap().iter().any(|f|f.status=="PROVIDED AS NESTED"));jar(g,"copy.jar","fabric.mod.json",fabric("b"),None);assert!(scan(g,&i).unwrap().iter().any(|c|c.title=="MOD CONFLICT"));}
 #[test] fn removing_a_majority_is_manual_even_when_the_result_is_clean(){let t=tempfile::tempdir().unwrap();let g=t.path();jar(g,"wrong.jar","META-INF/mods.toml",json!("[[mods]]\nmodId='wrong'\nversion='1.0.0'\n"),None);let mut a=fabric("dependent");a["depends"]=json!({"wrong":"*"});jar(g,"dependent.jar","fabric.mod.json",a,None);keep(g,"fabric",1);let plan=resolution(g,&instance(Loader::Fabric)).unwrap();assert_eq!(plan.removals.len(),2);assert!(!plan.recommended);assert!(plan.notice.contains("Manual review"));}
 #[test] fn prerelease_and_maven_ranges_use_declared_versions(){assert_eq!(version_satisfies("1.2.3-beta.2",">=1.2.3"),Some(false));assert_eq!(version_satisfies("1.2.3-beta.10",">1.2.3-beta.2 <1.2.3"),Some(true));assert_eq!(version_satisfies("1.2.3+build",">=1.2.3"),Some(true));assert_eq!(version_satisfies("2.1.0","[1.0,1.5),[2.0,3.0)"),Some(true));assert_eq!(version_satisfies("1.9.0","[1.0,1.5)"),Some(false));assert_eq!(version_satisfies("2.1.0","<1.0 || >=2.0"),Some(true));assert_eq!(version_satisfies("1.2.3","1.2.X"),Some(true));}
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn version_predicates() {
        assert_eq!(version_satisfies("1.21.2", ">=1.21 <1.22"), Some(true));
        assert_eq!(version_satisfies("26.3", "26.2.*"), Some(false));
        assert_eq!(version_satisfies("0.16.14", "^0.16.0"), Some(true));
        assert_eq!(version_satisfies("0.17.0", "^0.16.0"), Some(false));
        assert_eq!(version_satisfies("26.3", "~26"), Some(true));
        assert_eq!(version_satisfies("26w14a", ">=1.21"), None);
    }
    #[test]
    fn nested_mods_supply_dependencies() {
        let mut child = zip::ZipWriter::new(Cursor::new(Vec::new()));
        child
            .start_file("fabric.mod.json", zip::write::SimpleFileOptions::default())
            .unwrap();
        std::io::Write::write_all(
            &mut child,
            br#"{"id":"api-submodule","version":"1.0","depends":{}}"#,
        )
        .unwrap();
        let child = child.finish().unwrap().into_inner();
        let mut root = zip::ZipWriter::new(Cursor::new(Vec::new()));
        root.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default())
            .unwrap();
        std::io::Write::write_all(
            &mut root,
            br#"{"id":"api","version":"1.0","jars":[{"file":"META-INF/jars/part.jar"}]}"#,
        )
        .unwrap();
        root.start_file(
            "META-INF/jars/part.jar",
            zip::write::SimpleFileOptions::default(),
        )
        .unwrap();
        std::io::Write::write_all(&mut root, &child).unwrap();
        let bytes = root.finish().unwrap().into_inner();
        let mut out = Vec::new();
        read_metadata(Cursor::new(bytes), "api.jar", 0, &mut out).unwrap();
        assert!(out.iter().any(|m| m.id == "api-submodule"));
    }
}
impl Launcher {
    pub fn mod_upload_preview(&self, id: &str, path: &Path) -> Result<Value> {
        let instance = self.store.instance(id)?;
        let game = self.store.game(id)?;
        ensure!(game.is_dir(), "The instance folder is missing. Check its drive or repair this instance before importing files.");
        safe_join(&game, "mods")?;
        let name = path
            .file_name()
            .and_then(|s| s.to_str())
            .context("Invalid uploaded filename")?;
        safe_relative(name)?;
        ensure!(
            name.to_ascii_lowercase().ends_with(".jar"),
            "Upload a mod JAR"
        );
        ensure!(fs::metadata(path)?.len() <= 512 * 1024 * 1024, "Choose a mod JAR under 512 MB");
        crate::safe_archive::inspect(path)?;
        let mut errors: Vec<String> = Vec::new();
        let mut warnings: Vec<String> = Vec::new();
        let mut uncertain = false;
        // A readable local JAR can be copied even when its loader metadata is
        // unsupported. Import is not an assertion that Minecraft can run it.
        let mut uploaded_metadata = Vec::new();
        let descriptors = match read_metadata_for(fs::File::open(path)?, name, 0, &mut uploaded_metadata, Some(&instance.loader)) {
            Ok(()) => uploaded_metadata.iter().filter(|m|!m.alias&&!m.nested).cloned().map(descriptor).collect::<Vec<_>>(),
            Err(error) => {
                crate::tasks::check()?;
                uploaded_metadata.clear();
                warnings.push(format!("Could not read this mod's compatibility metadata: {error}. The file can still be installed."));
                uncertain = true;
                Vec::new()
            }
        };
        let suggested_profile = descriptors.iter().find_map(|d| {
            let version = d.minecraft.first()?.trim().trim_start_matches('=');
            (d.minecraft.len() == 1 && version.split('.').count() >= 2
                && version.chars().all(|c| c.is_ascii_digit() || c == '.')
                && ["fabric", "quilt", "forge", "neoforge"].contains(&d.loader.as_str())
                && (version != instance.minecraft || !matching(&d.loader, &instance.loader)))
                .then(|| json!({"minecraft":version,"loader":d.loader,"name":d.id}))
        });
        let mut available = Vec::new();
        if game.join("mods").is_dir() {
            for entry in fs::read_dir(game.join("mods"))? {
                let entry = entry?;
                if entry.file_type()?.is_file() && entry.path().extension().and_then(|s|s.to_str()) == Some("jar") {
                    // Unreadable existing mods remain visible to the normal Play check.
                    let _ = read_metadata_for(fs::File::open(entry.path())?, &entry.file_name().to_string_lossy(), 0, &mut available, Some(&instance.loader));
                    crate::tasks::check()?;
                }
            }
        }
        available.extend(uploaded_metadata.iter().cloned());
        let versions: BTreeMap<_,_> = available.iter().filter(|m|matching(&m.loader,&instance.loader)).map(|m|(m.id.clone(),m.version.clone())).collect();
        let mut dependencies = BTreeMap::new();
        for m in uploaded_metadata.iter().filter(|m|matching(&m.loader,&instance.loader)) {
            if let Some(required) = m.depends.as_object() {
                for (id, requirement) in required {
                    if ["minecraft","java","fabricloader","quilt_loader","forge","neoforge"].contains(&id.as_str()) { continue; }
                    if versions.get(id).is_some_and(|version|requirement_result(version,requirement,&m.loader)==Some(true)) { continue; }
                    let project = match id.as_str() { "fabric-api" => Some("fabric-api"), _ => None };
                    dependencies.insert(id.clone(),json!({"id":id,"requirement":requirement,"project":project}));
                }
            }
        }
        let mut archive = zip::ZipArchive::new(fs::File::open(path)?)?;
        let plugin = ["plugin.yml", "paper-plugin.yml"].iter().any(|name|archive.by_name(name).is_ok());
        if plugin && descriptors.is_empty() {
            warnings.push("This is a server plugin. It needs a compatible Bukkit/Paper server's plugins folder; a client mod loader cannot run it.".into());
            uncertain = true;
        }
        if descriptors.is_empty() {
            warnings.push("No supported loader metadata was found. Compatibility is unknown; confirm only if you trust this mod.".to_string());
            uncertain = true;
        } else {
            let compatible: Vec<_> = descriptors
                .iter()
                .filter(|d| matching(&d.loader, &instance.loader))
                .collect();
            if compatible.is_empty() {
                warnings.push(format!(
                    "This mod does not target the selected {} loader.",
                    instance.loader.key()
                ));
                uncertain = true;
            }
            for d in compatible {
                if d.minecraft.is_empty()
                    || d.minecraft
                        .iter()
                        .all(|r| version_satisfies_for(&instance.minecraft, r,&d.loader).is_none() || r == "*")
                {
                    warnings.push(format!("Minecraft compatibility is unknown for {}.", d.id));
                    uncertain = true;
                } else if d
                    .minecraft
                    .iter()
                    .all(|r| version_satisfies_for(&instance.minecraft, r,&d.loader) == Some(false))
                {
                    warnings.push(format!(
                        "{} requires Minecraft {}; selected {}.",
                        d.id,
                        d.minecraft.join(" or "),
                        instance.minecraft
                    ));
                    uncertain = true;
                }
            }
        }
        if game.join("mods").exists() {
            for file in fs::read_dir(game.join("mods"))? {
                let file = file?;
                let existing = file.file_name().to_string_lossy().to_lowercase();
                if existing.trim_end_matches(".disabled") == name.to_lowercase() {
                    errors
                        .push("A mod with this filename is already installed or disabled.".into());
                }
                if file.file_type()?.is_file()
                    && existing.ends_with(".jar")
                {
                    if let Ok(other) = inspect_mod_for(&file.path(),Some(&instance.loader)) {
                        for d in &descriptors {
                            if other.iter().any(|e| e.id == d.id) {
                                warnings.push(format!(
                                    "Mod ID {} is already present in {}.",
                                    d.id, existing
                                ));
                                uncertain = true;
                            }
                        }
                    }
                }
            }
        }
        Ok(
            json!({"filename":name,"size":fs::metadata(path)?.len(),"sha256":crate::safe_archive::sha256(path)?,"descriptors":descriptors,"minecraft":instance.minecraft,"loader":instance.loader,"warnings":warnings,"errors":errors,"uncertain":uncertain,"suggested_profile":suggested_profile,"dependencies":dependencies.into_values().collect::<Vec<_>>()}),
        )
    }
    pub async fn mod_upload_dependency_plans(&self, id: &str, path: &Path, expected: &str) -> Result<Value> {
        let preview = self.mod_upload_preview(id,path)?;
        ensure!(preview["sha256"].as_str()==Some(expected),"The uploaded file changed. Review it again.");
        use sha2::{Digest,Sha512};
        let mut file=fs::File::open(path)?;
        let mut hash=Sha512::new();
        let mut buffer=vec![0u8;64*1024];
        loop { crate::tasks::check()?; let n=file.read(&mut buffer)?; if n==0 { break; } hash.update(&buffer[..n]); }
        let digest=hex::encode(hash.finalize());
        if let Some(version)=self.provider.version_by_file(&digest).await? {
            // Only substitute a managed install when the exact uploaded bytes
            // are the release's primary file, with this instance's composition.
            if version.compatible(&self.store.instance(id)?,"mod") && version.primary()?.hashes.get("sha512")==Some(&digest) {
                let plan=self.mod_plan(id,&version.project_id,Some(&version.id)).await?;
                let mut value=serde_json::to_value(plan)?;
                value["upload_sha256"]=json!(expected);
                return Ok(json!([value]));
            }
        }
        let mut plans = Vec::new();
        for dependency in preview["dependencies"].as_array().context("Missing dependency review")? {
            if let Some(project) = dependency["project"].as_str() {
                plans.push(self.mod_plan(id,project,None).await?);
            }
        }
        Ok(json!(plans))
    }
    pub async fn import_file_reviewed(
        &self,
        id: &str,
        path: &Path,
        kind: &str,
        confirmed: bool,
        expected: Option<&str>,
    ) -> Result<Instance> {
        if kind != "mod" {
            return self.import_file(id, path, kind).await;
        }
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        let mut instance = self.store.instance(id)?;
        let game = self.store.game(id)?;
        ensure!(game.is_dir(), "The instance folder is missing. Check its drive or repair this instance before importing files.");
        let stage = crate::safe_archive::Stage::new(&self.store.root, "mod-upload")?;
        ensure!(
            fs::symlink_metadata(path)?.is_file()
                && !fs::symlink_metadata(path)?.file_type().is_symlink()
                && fs::metadata(path)?.len() <= 512 * 1024 * 1024,
            "Choose a regular mod JAR under 512 MB"
        );
        let name = path
            .file_name()
            .and_then(|s| s.to_str())
            .context("Invalid mod filename")?;
        safe_relative(name)?;
        let source = stage.0.join(name);
        let original = path.to_path_buf();
        let output = source.clone();
        crate::tasks::blocking(move || atomic_copy(&original, &output)).await??;
        let preview = self.mod_upload_preview(id, &source)?;
        let actual = crate::safe_archive::sha256(&source)?;
        ensure!(
            expected.map(|e| e == actual).unwrap_or(false),
            "Review this upload before installing; its checksum changed or the review is missing"
        );
        ensure!(
            preview["errors"]
                .as_array()
                .map(|a| a.is_empty())
                .unwrap_or(false),
            "Uploaded mod failed compatibility review: {}",
            preview["errors"]
        );
        ensure!(
            !preview["uncertain"].as_bool().unwrap_or(true) || confirmed,
            "Confirm unknown mod compatibility before installing"
        );
        safe_relative(name)?;
        // Loader file discovery expects the .jar suffix; keep the original
        // upload untouched while normalizing this suffix in the instance.
        let installed_name = format!("{}.jar", &name[..name.len()-4]);
        let mods_dir = safe_join(&game, "mods")?;
        fs::create_dir_all(&mods_dir).context("Could not create this instance's mods folder")?;
        let target = safe_join(&game, &format!("mods/{installed_name}"))?;
        for e in fs::read_dir(&mods_dir)? {
            ensure!(
                e?.file_name()
                    .to_string_lossy()
                    .to_lowercase()
                    .trim_end_matches(".disabled")
                    != name.to_lowercase(),
                "A mod with this filename is already installed"
            );
        }
        ensure!(
            !target.exists(),
            "A mod with this filename is already installed"
        );
        let snapshot = self.snapshot_inner(&instance, "Before uploaded mod import")?;
        let before = instance.clone();
        let result = (|| -> Result<()> {
            let mut out = fs::OpenOptions::new()
                .create_new(true)
                .write(true)
                .open(&target)?;
            std::io::copy(&mut fs::File::open(&source)?, &mut out)?;
            out.sync_all()?;
            verify(
                &target,
                &BTreeMap::from([("sha256".into(), actual.clone())]),
            )?;
            let desc = preview["descriptors"].as_array().context("Mod review descriptors missing")?;
            instance.mods.push(InstalledMod {
                project_id: format!("local-{}", uuid::Uuid::new_v4()),
                version_id: String::new(),
                name: desc
                    .first()
                    .and_then(|d| d["id"].as_str()).map(str::to_string)
                    .unwrap_or_else(|| name.into()),
                version: desc
                    .first()
                    .and_then(|d| d["version"].as_str()).map(str::to_string)
                    .unwrap_or_else(|| "Unknown local version".into()),
                filename: installed_name,
                enabled: true,
                kind: "mod".into(),
                hashes: BTreeMap::from([("sha256".into(), actual)]),
                url: String::new(),
                published: String::new(),
            });
            // Keep the uploaded file so dependencies can be imported in any
            // order. Normal Play still runs the full mod compatibility scan.
            self.commit_mod_state(&before, &instance)?;
            Ok(())
        })();
        if let Err(e) = result {
            let rollback = self.restore_snapshot_inner(id, &snapshot);
            if let Err(rollback) = rollback {
                return Err(e.context(format!(
                    "Restore the pre-import backup manually: {rollback}"
                )));
            }
            return Err(e.context("Uploaded mod import was rolled back"));
        }
        self.changed();
        Ok(instance)
    }
}

#[cfg(test)] mod universal_metadata_tests {
 use super::*;use std::io::Write;
 fn jar(files:&[(&str,&[u8])])->(tempfile::TempDir,std::path::PathBuf){let root=tempfile::tempdir().unwrap();let p=root.path().join("universal.jar");let mut z=zip::ZipWriter::new(fs::File::create(&p).unwrap());for (name,bytes) in files{z.start_file(*name,zip::write::SimpleFileOptions::default()).unwrap();z.write_all(bytes).unwrap();}z.finish().unwrap();(root,p)}
 const FABRIC:&[u8]=br#"{"schemaVersion":1,"id":"universal","version":"1.0.0","depends":{"minecraft":"1.20.1"}}"#;
 const BAD_TOML:&[u8]=b"[[dependencies.${mod_id}]]\nmodId='minecraft'\n";
 const FORGE:&[u8]=b"[[mods]]\nmodId='universal'\nversion='1.0.0'\n";
 #[test] fn fabric_universal_jar_ignores_unused_broken_forge_template(){let (_r,p)=jar(&[("fabric.mod.json",FABRIC),("META-INF/mods.toml",BAD_TOML)]);let d=inspect_mod_for(&p,Some(&Loader::Fabric)).unwrap();assert_eq!(d.len(),1);assert_eq!(d[0].loader,"fabric");assert_eq!(inspect_mod(&p).unwrap()[0].loader,"fabric");let game=p.parent().unwrap().join("game");fs::create_dir_all(game.join("mods")).unwrap();fs::copy(&p,game.join("mods/universal.jar")).unwrap();let mut i=crate::model::test_instance();i.minecraft="1.20.1".into();i.loader=Loader::Fabric;i.loader_version=Some("0.19.5".into());assert!(!scan(&game,&i).unwrap().iter().any(|c|c.level=="error"));}
 #[test] fn real_modrinth_pack_preview_and_record_use_the_selected_loader(){let (root,p)=jar(&[("fabric.mod.json",FABRIC),("META-INF/mods.toml",BAD_TOML)]);let pack=root.path().join("universal.mrpack");let mut z=zip::ZipWriter::new(fs::File::create(&pack).unwrap());z.start_file("modrinth.index.json",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(json!({"formatVersion":1,"game":"minecraft","versionId":"fixture","name":"Universal fixture","files":[],"dependencies":{"minecraft":"1.20.1","fabric-loader":"0.19.5"}}).to_string().as_bytes()).unwrap();z.start_file("overrides/mods/universal.jar",zip::write::SimpleFileOptions::default()).unwrap();z.write_all(&fs::read(&p).unwrap()).unwrap();z.finish().unwrap();let inspection=crate::pack_workflow::inspect_pack(&pack,false).unwrap();assert!(inspection.preview.errors.is_empty(),"{:?}",inspection.preview.errors);assert_eq!(inspection.preview.loader,Some(Loader::Fabric));let game=root.path().join("game");fs::create_dir_all(game.join("mods")).unwrap();fs::copy(&p,game.join("mods/universal.jar")).unwrap();let records=crate::pack_workflow::pack_mods_for(&game,&[],Some(&Loader::Fabric)).unwrap();assert_eq!(records.len(),1);assert_eq!(records[0].name,"universal");assert!(crate::pack_workflow::pack_mods_for(&game,&[],Some(&Loader::Forge)).is_err());}
 #[test] fn forge_selected_metadata_still_rejects_its_broken_template(){let (_r,p)=jar(&[("fabric.mod.json",FABRIC),("META-INF/mods.toml",BAD_TOML)]);assert!(inspect_mod_for(&p,Some(&Loader::Forge)).is_err());}
 #[test] fn forge_universal_jar_ignores_unused_malformed_fabric_json(){let (_r,p)=jar(&[("fabric.mod.json",b"not json"),("META-INF/mods.toml",FORGE)]);assert_eq!(inspect_mod_for(&p,Some(&Loader::Forge)).unwrap()[0].loader,"forge");assert!(inspect_mod_for(&p,Some(&Loader::Fabric)).is_err());}
 #[test] fn quilt_metadata_takes_precedence_and_malformed_primary_is_not_bypassed(){let good=br#"{"quilt_loader":{"id":"quiltmod","version":"1.0.0"}}"#;let (_r,p)=jar(&[("fabric.mod.json",b"invalid"),("quilt.mod.json",good)]);assert_eq!(inspect_mod_for(&p,Some(&Loader::Quilt)).unwrap()[0].loader,"quilt");let (_r,p)=jar(&[("fabric.mod.json",FABRIC),("quilt.mod.json",b"invalid")]);assert!(inspect_mod_for(&p,Some(&Loader::Quilt)).is_err());}
 #[test] fn neoforge_uses_its_named_metadata(){let (_r,p)=jar(&[("META-INF/mods.toml",BAD_TOML),("META-INF/neoforge.mods.toml",FORGE)]);assert_eq!(inspect_mod_for(&p,Some(&Loader::Neoforge)).unwrap()[0].loader,"neoforge");}
 #[test] fn actual_wrong_loader_still_blocks_a_fabric_instance(){let (_r,p)=jar(&[("META-INF/mods.toml",FORGE)]);let game=p.parent().unwrap().join("game");fs::create_dir_all(game.join("mods")).unwrap();fs::copy(&p,game.join("mods/wrong.jar")).unwrap();let mut i=crate::model::test_instance();i.loader=Loader::Fabric;assert!(scan(&game,&i).unwrap().iter().any(|c|c.title=="Wrong mod loader"));}
}

#[cfg(test)] mod scan_cancellation_tests {
 use super::*;
 #[tokio::test] async fn paused_pack_scan_does_not_report_its_mods_as_unreadable(){let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().join("launcher")).unwrap();let i=crate::model::test_instance();let game=root.path().join("game");fs::create_dir_all(game.join("mods")).unwrap();fs::write(game.join("mods/a.jar"),b"not a jar").unwrap();let task=app.tasks.begin("pack_import_options",&json!({"id":i.id})).unwrap();app.tasks.pause(&task.id).unwrap();let result=crate::tasks::scope(task.clone(),async{scan(&game,&i)}).await;assert!(result.is_err());let terminal=result.map(|_|Value::Null);task.finish(&terminal);assert_eq!(app.tasks.list()[0].status,"paused");assert!(app.tasks.list()[0].error.as_deref().unwrap_or("").find("Unreadable mod").is_none());}
 #[test] fn genuinely_broken_archive_still_reports_an_error(){let root=tempfile::tempdir().unwrap();fs::create_dir_all(root.path().join("mods")).unwrap();fs::write(root.path().join("mods/broken.jar"),b"not a jar").unwrap();assert!(scan(root.path(),&crate::model::test_instance()).unwrap().iter().any(|c|c.level=="error"&&c.title=="Unreadable mod"));}
}

#[cfg(test)]
#[path="mods/jarjar116_tests.rs"]
mod jarjar116_tests;
