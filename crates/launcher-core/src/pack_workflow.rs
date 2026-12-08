//! Reviewed, isolated pack staging; only approved game content can reach an instance.
use crate::{
    model::*,
    mods,
    packs::{PackFile, PackIndex},
    safe_archive::{self, Stage},
    security::*,
    tasks, Launcher,
};
use anyhow::{bail, ensure, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    collections::{BTreeMap, BTreeSet},
    fs,
    io::{Read, Write},
    path::{Path, PathBuf},
};
pub const CONTENT_DIRS: [&str; 9] = [
    "mods",
    "config",
    "defaultconfigs",
    "resourcepacks",
    "shaderpacks",
    "kubejs",
    "scripts",
    "patchouli_books",
    "resources",
];
pub fn approved(path: &str) -> Result<()> {
    safe_relative(path)?;
    ensure!(
        CONTENT_DIRS.contains(&path.split('/').next().unwrap_or("")) || path == "options.txt",
        "Pack content may only change mods, configuration, resource packs, shader packs, and options.txt"
    );
    ensure!(
        !safe_archive::executable(path),
        "Pack contains unexpected executable content: {path}"
    );
    Ok(())
}
#[derive(Default, Clone, Serialize, Deserialize)]
pub struct ImportOptions {
    #[serde(default)]
    pub instance_id: Option<String>,
    #[serde(skip)]
    pub stage_conflicts: bool,
    pub minecraft: Option<String>,
    pub loader: Option<Loader>,
    pub loader_version: Option<String>,
    pub sha256: Option<String>,
    #[serde(default)]
    pub confirmed: bool,
}
#[derive(Clone, Serialize, Deserialize)]
pub struct PackPreview {
    pub name: String,
    pub version: String,
    pub minecraft: Option<String>,
    pub loader: Option<Loader>,
    pub loader_version: Option<String>,
    pub format: String,
    pub files: usize,
    pub mods: usize,
    pub bytes: u64,
    pub sha256: String,
    pub warnings: Vec<String>,
    pub errors: Vec<String>,
    pub missing: Vec<String>,
    pub needs_minecraft_choice: bool,
    pub needs_loader_choice: bool,
    pub notice: String,
}
#[derive(Clone, Serialize, Deserialize)]
pub struct PackRecord {
    #[serde(default)]
    pub resolutions: Vec<crate::mods::ResolutionRemoval>,
    pub name: String,
    pub version: String,
    pub minecraft: String,
    pub loader: Loader,
    pub loader_version: Option<String>,
    pub files: BTreeMap<String, String>,
    #[serde(default)]
    pub launch_sha256: Option<String>,
}
pub struct Plan {
    pub preview: PackPreview,
    pub selected: BTreeMap<usize, String>,
    pub remote: Vec<PackFile>,
}
fn dependency_loader(dependencies: &BTreeMap<String, String>) -> Result<(Loader, Option<String>)> {
    let mut found = Vec::new();
    for (key, family) in [
        ("fabric-loader", Loader::Fabric),
        ("quilt-loader", Loader::Quilt),
        ("forge", Loader::Forge),
        ("neoforge", Loader::Neoforge),
    ] {
        if let Some(v) = dependencies.get(key) {
            crate::loaders::version_name(v)?;
            found.push((family, Some(v.clone())));
        }
    }
    ensure!(
        found.len() <= 1,
        "A pack cannot request multiple mod loaders"
    );
    Ok(found.pop().unwrap_or((Loader::Vanilla, None)))
}
fn manifest(path: &Path, entry: &safe_archive::Entry) -> Result<Value> {
    Ok(serde_json::from_slice(&safe_archive::metadata(
        path,
        entry.index,
        8 * 1024 * 1024,
    )?)?)
}
fn checksum(hash: &str, length: usize) -> bool {
    hash.len() == length && hash.bytes().all(|b| b.is_ascii_hexdigit())
}
pub fn inspect_pack(path: &Path, server: bool) -> Result<Plan> {
    tasks::stage("Inspecting modpack content and metadata")?;
    let entries = safe_archive::inspect(path)?;
    let mut preview=PackPreview{name:path.file_stem().and_then(|s|s.to_str()).unwrap_or("Uploaded modpack").into(),version:"Local upload".into(),minecraft:None,loader:None,loader_version:None,format:"generic ZIP".into(),files:0,mods:0,bytes:0,sha256:safe_archive::sha256(path)?,warnings:Vec::new(),errors:Vec::new(),missing:Vec::new(),needs_minecraft_choice:false,needs_loader_choice:false,notice:"The pack is installed into an isolated folder. Minecraft, Java, and loader downloads add to this size.".into()};
    let candidates: Vec<_> = entries
        .iter()
        .filter(|e| {
            !e.directory
                && [
                    "modrinth.index.json",
                    "manifest.json",
                    "spudzware.pack.json",
                ]
                .contains(&e.path.rsplit('/').next().unwrap_or(""))
        })
        .collect();
    let modrinth: Vec<_> = candidates
        .iter()
        .filter(|e| e.path.ends_with("modrinth.index.json"))
        .collect();
    let curse: Vec<_> = candidates
        .iter()
        .filter(|e| e.path.ends_with("manifest.json"))
        .collect();
    let custom: Vec<_> = candidates
        .iter()
        .filter(|e| e.path.ends_with("spudzware.pack.json"))
        .collect();
    ensure!(
        modrinth.len() <= 1 && curse.len() <= 1 && custom.len() <= 1,
        "Archive has multiple competing pack manifests"
    );
    let mut root = String::new();
    let mut override_folder = "overrides".to_string();
    let mut remote = Vec::new();
    let mut destinations = BTreeSet::new();
    let mut missing_custom = Vec::new();
    if let Some(entry) = modrinth.first() {
        preview.format = if path.extension().and_then(|s|s.to_str()).is_some_and(|s|s.eq_ignore_ascii_case("spw")){"SPUDZWARE .spw"}else{"Modrinth .mrpack"}.into();
        root = entry
            .path
            .strip_suffix("modrinth.index.json")
            .unwrap()
            .into();
        let index: PackIndex = serde_json::from_value(manifest(path, entry)?)?;
        ensure!(
            index.format == 1 && index.game == "minecraft" && index.files.len() <= 50_000,
            "Unsupported Modrinth pack format"
        );
        preview.name = index.name;
        preview.version = index.version;
        preview.minecraft = Some(
            index
                .dependencies
                .get("minecraft")
                .context("Pack has no Minecraft version")?
                .clone(),
        );
        let (family, version) = dependency_loader(&index.dependencies)?;
        preview.loader = Some(family);
        preview.loader_version = version;
        let mut identical_mods=BTreeMap::new();
        for file in index.files {
            approved(&file.path)?;
            ensure!(
                file.size <= safe_archive::MAX_FILE
                    && !file.downloads.is_empty()
                    && file.downloads.len() <= 8,
                "Pack file has an invalid size or source list: {}",
                file.path
            );
            ensure!(
                file.hashes
                    .get("sha1")
                    .map(|s| checksum(s, 40))
                    .unwrap_or(false)
                    && file
                        .hashes
                        .get("sha512")
                        .map(|s| checksum(s, 128))
                        .unwrap_or(false),
                "Pack file checksums are invalid: {}",
                file.path
            );
            for url in &file.downloads {
                allowed_url(url)?;
            }
            for value in file.env.values() {
                ensure!(
                    ["required", "optional", "unsupported"].contains(&value.as_str()),
                    "Invalid pack environment requirement"
                );
            }
            let role = if server { "server" } else { "client" };
            let support = file.env.get(role).map(String::as_str).unwrap_or("required");
            if support == "unsupported"
                || (server
                    && (file.path.starts_with("resourcepacks/")
                        || file.path.starts_with("shaderpacks/")
                        || file.path == "options.txt"))
            {
                preview.warnings.push(format!(
                    "Skipped {} for the {} environment.",
                    file.path, role
                ));
                continue;
            }
            ensure!(
                destinations.insert(file.path.to_lowercase()),
                "Pack has duplicate file targets: {}",
                file.path
            );
            if file.path.starts_with("mods/"){let signature=(file.hashes.clone(),file.size);if let Some(previous)=identical_mods.get(&signature){preview.warnings.push(format!("Exact duplicate file can be safely omitted: {} is identical to {}. Confirm to keep one copy.",file.path,previous));continue;}identical_mods.insert(signature,file.path.clone());}
            preview.bytes = preview
                .bytes
                .checked_add(file.size)
                .context("Pack size overflow")?;
            ensure!(
                preview.bytes <= safe_archive::MAX_TOTAL,
                "Pack downloads exceed 4 GB"
            );
            remote.push(file);
        }
    } else if let Some(entry) = curse.first() {
        let value = manifest(path, entry)?;
        if value["manifestType"].as_str() == Some("minecraftModpack") {
            ensure!(
                value["manifestVersion"].as_u64() == Some(1),
                "Unsupported CurseForge manifest version"
            );
            preview.format = "CurseForge-style ZIP".into();
            root = entry.path.strip_suffix("manifest.json").unwrap().into();
            preview.name = value["name"].as_str().unwrap_or(&preview.name).into();
            preview.version = value["version"].as_str().unwrap_or(&preview.version).into();
            preview.minecraft = Some(
                value["minecraft"]["version"]
                    .as_str()
                    .context("CurseForge pack has no Minecraft version")?
                    .into(),
            );
            override_folder = value["overrides"].as_str().unwrap_or("overrides").into();
            safe_relative(&override_folder)?;
            let loaders = value["minecraft"]["modLoaders"]
                .as_array()
                .context("CurseForge pack has no loader metadata")?;
            ensure!(
                loaders.len() <= 1,
                "CurseForge pack has conflicting loaders"
            );
            if let Some(id) = loaders.first().and_then(|l| l["id"].as_str()) {
                let (family, version) =
                    id.split_once('-').context("Invalid CurseForge loader ID")?;
                let family: Loader = serde_json::from_value(json!(family))?;
                crate::loaders::version_name(version)?;
                preview.loader = Some(family);
                preview.loader_version = Some(
                    version
                        .strip_prefix(&format!("{}-", preview.minecraft.as_deref().unwrap()))
                        .unwrap_or(version)
                        .into(),
                );
            } else {
                preview.loader = Some(Loader::Vanilla);
            }
            let files = value["files"]
                .as_array()
                .context("CurseForge manifest file list is missing")?;
            ensure!(
                files.len() <= 50_000,
                "CurseForge manifest has too many files"
            );
            for file in files {
                let project = file["projectID"]
                    .as_u64()
                    .filter(|n| *n > 0)
                    .context("Invalid CurseForge project ID")?;
                let id = file["fileID"]
                    .as_u64()
                    .filter(|n| *n > 0)
                    .context("Invalid CurseForge file ID")?;
                let reference = format!(
                    "CurseForge project {project}, file {id}: an authorized CurseForge download source is required"
                );
                if file["required"].as_bool().unwrap_or(true) {
                    preview.missing.push(reference);
                } else {
                    preview
                        .warnings
                        .push(format!("Skipped optional {reference}"));
                }
            }
        }
    }
    if let Some(entry) = custom.first() {
        let value = manifest(path, entry)?;
        ensure!(
            value["formatVersion"].as_u64() == Some(1),
            "Unsupported SPUDZWARE pack metadata version"
        );
        if modrinth.is_empty() {
            preview.format = "SPUDZWARE ZIP".into();
            root = entry
                .path
                .strip_suffix("spudzware.pack.json")
                .unwrap()
                .into();
            preview.name = value["name"].as_str().unwrap_or(&preview.name).into();
            preview.version = value["version"].as_str().unwrap_or(&preview.version).into();
            preview.minecraft = value["minecraft"].as_str().map(str::to_string);
            preview.loader = value
                .get("loader")
                .filter(|v| !v.is_null())
                .cloned()
                .map(serde_json::from_value)
                .transpose()?;
            preview.loader_version = value["loaderVersion"].as_str().map(str::to_string);
        }
        if let Some(missing) = value["missingFiles"].as_array() {
            ensure!(missing.len() <= 50_000, "Too many missing pack references");
            missing_custom = missing
                .iter()
                .filter_map(Value::as_str)
                .map(str::to_string)
                .collect();
        }
    }
    if preview.format == "generic ZIP" {
        let roots: Vec<_> = entries
            .iter()
            .filter_map(|e| e.path.split('/').next())
            .collect();
        if !roots
            .iter()
            .any(|r| CONTENT_DIRS.contains(r) || *r == "options.txt")
        {
            let first = entries
                .first()
                .and_then(|e| e.path.split('/').next())
                .unwrap_or("");
            if !first.is_empty()
                && entries.iter().any(|e| e.path.starts_with(&format!("{first}/")))
                && entries
                    .iter()
                    .all(|e| e.path == first || e.path.starts_with(&format!("{first}/")))
            {
                root = format!("{first}/");
            }
        }
    }
    let generic = preview.format == "generic ZIP" || preview.format == "SPUDZWARE ZIP";
    let mut selected: BTreeMap<usize, String> = BTreeMap::new();
    let mut descriptors = Vec::new();
    let mut families: BTreeMap<String, BTreeSet<String>> = BTreeMap::new();
    let mut owners: BTreeMap<String, String> = BTreeMap::new();
    let mut ignored = 0usize;
    for entry in &entries {
        if entry.directory {
            continue;
        }
        let Some(relative) = entry.path.strip_prefix(&root) else {
            ignored += 1;
            continue;
        };
        if [
            "modrinth.index.json",
            "manifest.json",
            "spudzware.pack.json",
        ]
        .contains(&relative)
        {
            continue;
        }
        if safe_archive::executable(relative) {
            if ["run.bat", "run.sh", "start.bat", "start.sh"]
                .contains(&relative.rsplit('/').next().unwrap_or(""))
            {
                preview.warnings.push(format!("Ignored uploaded start script {relative}; the launcher prepares the official server entry point."));
                continue;
            }
            bail!("Archive contains unexpected executable content: {relative}");
        }
        let target = if let Some(path) = relative.strip_prefix(&format!("{override_folder}/")) {
            Some(path)
        } else if let Some(path) = relative.strip_prefix("client-overrides/") {
            if server {
                None
            } else {
                Some(path)
            }
        } else if let Some(path) = relative.strip_prefix("server-overrides/") {
            if server {
                Some(path)
            } else {
                None
            }
        } else if generic {
            Some(relative)
        } else {
            None
        };
        let Some(target) = target else {
            ignored += 1;
            continue;
        };
        // A ZIP of downloaded mod JARs is a common local pack. Preserve the
        // normal content allowlist, but put root-level JARs in mods rather than
        // silently ignoring them. Nested arbitrary paths remain disallowed.
        let target_name = if generic && !target.contains('/') && target.to_ascii_lowercase().ends_with(".jar") {
            format!("mods/{target}")
        } else {
            target.to_string()
        };
        let target = target_name.as_str();
        if approved(target).is_err() {
            ignored += 1;
            continue;
        }
        if server
            && (target.starts_with("resourcepacks/")
                || target.starts_with("shaderpacks/")
                || target == "options.txt")
        {
            preview
                .warnings
                .push(format!("Skipped client content {target}."));
            continue;
        }
        if target.starts_with("mods/") && target.to_ascii_lowercase().ends_with(".jar") {
            match mods::archive_mod_descriptors_for(path, entry.index, target, preview.loader.as_ref()) {
                Ok(d) => {
                    if server && !d.is_empty() && d.iter().all(|d| d.client_only) {
                        preview
                            .warnings
                            .push(format!("Skipped client-only mod {target}."));
                        continue;
                    }
                    if d.is_empty() {
                        preview.warnings.push(format!(
                            "Loader and Minecraft compatibility are unknown for {target}."
                        ));
                    }
                    for descriptor in &d {
                        let choices = families.entry(target.into()).or_default();
                        choices.insert(descriptor.loader.clone());
                        if descriptor.loader == "fabric" {
                            choices.insert("quilt".into());
                        }
                        if let Some(other) = owners.insert(descriptor.id.clone(), target.into()) {
                            if other != target {
                                preview.errors.push(format!(
                                    "Mod ID {} appears in both {} and {}.",
                                    descriptor.id, other, target
                                ));
                            }
                        }
                    }
                    descriptors.extend(d);
                }
                Err(e) => preview.errors.push(format!("Unreadable mod {target}: {e}")),
            }
        }
        ensure!(
            destinations.insert(target.to_lowercase()),
            "Pack overrides conflict with another file: {target}"
        );
        preview.bytes = preview
            .bytes
            .checked_add(entry.size)
            .context("Pack size overflow")?;
        ensure!(
            preview.bytes <= safe_archive::MAX_TOTAL,
            "Pack expands beyond 4 GB"
        );
        selected.insert(entry.index, target.into());
    }
    if preview.loader.is_none() {
        let mut intersection: BTreeSet<String> = BTreeSet::from([
            "fabric".into(),
            "quilt".into(),
            "forge".into(),
            "neoforge".into(),
        ]);
        for choices in families.values() {
            intersection = intersection.intersection(choices).cloned().collect();
        }
        if !families.is_empty() && intersection.len() == 1 {
            preview.loader = Some(serde_json::from_value(json!(intersection
                .first()
                .unwrap()))?);
        } else if !families.is_empty() && intersection.is_empty() {
            preview
                .errors
                .push("Bundled mods require conflicting loader families.".into());
        }
    }
    if let Some(loader) = &preview.loader {
        for (path, choices) in &families {
            if !choices.contains(loader.key()) {
                preview.errors.push(format!(
                    "{path} does not support the {} loader.",
                    loader.key()
                ));
            }
        }
    }
    if preview.minecraft.is_none() {
        let mut exact = BTreeSet::new();
        for d in &descriptors {
            for req in &d.minecraft {
                let s = req.trim().trim_start_matches('=').trim();
                let exact_value = if s.starts_with('[') && s.ends_with(']') && !s.contains(',') {
                    &s[1..s.len() - 1]
                } else {
                    s
                };
                if crate::loaders::version_name(exact_value).is_ok()
                    && exact_value.bytes().all(|b| b.is_ascii_digit() || b == b'.')
                {
                    exact.insert(exact_value.to_string());
                }
            }
        }
        if exact.len() == 1 {
            preview.minecraft = exact.into_iter().next();
        } else if exact.len() > 1 {
            preview
                .errors
                .push("Bundled mods specify conflicting exact Minecraft versions.".into());
        }
    }
    for d in &descriptors {
        if let Some(mc) = &preview.minecraft {
            if !d.minecraft.is_empty()
                && d.minecraft
                    .iter()
                    .all(|r| mods::version_satisfies(mc, r) == Some(false))
            {
                preview
                    .errors
                    .push(format!("{} is incompatible with Minecraft {mc}.", d.id));
            }
        }
    }
    if ignored > 0 {
        preview.warnings.push(format!(
            "Ignored {ignored} files outside the approved game content."
        ));
    }
    if server {
        preview.warnings.push("Server mods without explicit environment metadata still need a compatibility check; client and server must use matching Minecraft, loader, and pack versions.".into());
    }
    preview.missing.extend(missing_custom);
    preview.files = remote.len() + selected.len();
    preview.mods = remote
        .iter()
        .filter(|f| f.path.starts_with("mods/"))
        .count()
        + selected
            .values()
            .filter(|p| p.starts_with("mods/") && p.ends_with(".jar"))
            .count();
    ensure!(
        preview.files > 0 || !preview.missing.is_empty(),
        "This archive contains no approved modpack content"
    );
    ensure!(
        preview.name.chars().count() <= 128
            && !preview.name.chars().any(char::is_control)
            && preview.version.len() <= 128,
        "Invalid pack name or version"
    );
    if let Some(mc) = &preview.minecraft {
        crate::loaders::version_name(mc)?;
    }
    if let Some(v) = &preview.loader_version {
        crate::loaders::version_name(v)?;
    }
    preview.needs_minecraft_choice = preview.minecraft.is_none();
    preview.needs_loader_choice = preview.loader.is_none();
    if generic {
        preview.warnings.push("This ZIP contains local files. Confirm that you trust the pack and have reviewed its Minecraft and loader choices.".into());
    }
    Ok(Plan {
        preview,
        selected,
        remote,
    })
}
pub struct StagedPack {
    pub stage: Stage,
    pub game: PathBuf,
    pub preview: PackPreview,
    pub minecraft: String,
    pub loader: Loader,
    pub loader_version: Option<String>,
    pub references: Vec<PackFile>,
}
pub async fn stage_pack(app: &Launcher, path: &Path, options: &ImportOptions, server: bool) -> Result<StagedPack> {
    stage_pack_for(app,path,options,server,None).await
}
pub(crate) async fn stage_pack_for(
    app: &Launcher, path: &Path, options: &ImportOptions, server: bool, instance: Option<&mut Instance>,
) -> Result<StagedPack> {
    ensure!(
        fs::symlink_metadata(path)?.is_file()
            && !fs::symlink_metadata(path)?.file_type().is_symlink()
            && fs::metadata(path)?.len() <= safe_archive::MAX_TOTAL,
        "Choose a regular pack archive under 4 GB"
    );
    let stage = Stage::new(&app.store.root, "pack")?;
    let input = stage.0.join("input.archive");
    let source = path.to_path_buf();
    let output = input.clone();
    tasks::blocking(move || atomic_copy(&source, &output)).await??;
    let inspected = input.clone();
    let plan = tasks::blocking(move || inspect_pack(&inspected, server)).await??;
    ensure!(
        options.sha256.as_deref() == Some(plan.preview.sha256.as_str()),
        "Review this modpack before installing; its checksum changed or the review is missing"
    );
    ensure!(
        plan.preview.errors.is_empty() || options.stage_conflicts,
        "Modpack validation failed: {}",
        plan.preview.errors.join("; ")
    );
    ensure!(
        plan.preview.missing.is_empty(),
        "Required pack files are unavailable: {}",
        plan.preview.missing.join("; ")
    );
    ensure!(
        plan.preview.warnings.is_empty() || options.confirmed,
        "Review and confirm the modpack warnings before installing"
    );
    if let (Some(known), Some(chosen)) = (&plan.preview.minecraft, &options.minecraft) {
        ensure!(
            known == chosen,
            "The selected Minecraft version conflicts with this pack"
        );
    }
    if let (Some(known), Some(chosen)) = (&plan.preview.loader, &options.loader) {
        ensure!(
            known == chosen,
            "The selected loader conflicts with this pack"
        );
    }
    let mc = plan
        .preview
        .minecraft
        .clone()
        .or(options.minecraft.clone())
        .context("Choose a Minecraft version for this generic pack")?;
    let family = plan
        .preview
        .loader
        .clone()
        .or(options.loader.clone())
        .context("Choose a loader for this generic pack")?;
    if let (Some(known), Some(chosen)) = (&plan.preview.loader_version, &options.loader_version) {
        ensure!(
            known == chosen,
            "The loader release conflicts with this pack"
        );
    }
    let version = crate::loaders::choose(
        app,
        &mc,
        &family,
        plan.preview
            .loader_version
            .as_deref()
            .or(options.loader_version.as_deref()),
    )
    .await?;
    let game = stage.0.join("instance/.minecraft");
    fs::create_dir_all(&game)?;
    if let Some(instance) = instance {
        instance.loader_version = version.clone();
        let metadata=app.metadata(&mc).await?;
        instance.java_major=metadata["javaVersion"]["majorVersion"].as_u64().unwrap_or(8) as u32;
        app.store.put_instance(instance)?;
        if let Some(t)=tasks::current(){t.installation(crate::install_state::Installation::runtime(crate::instance_flow::fingerprint(instance),false),&instance.id);}
        tasks::component_begin("prepare")?; tasks::component_complete("prepare",false)?;
        tasks::component_begin("java")?; let reused=app.java_for(instance).is_ok();
        if !reused {app.install_java(instance.java_major).await?;} app.java_for(instance)?;
        tasks::component_complete("java",reused)?;tasks::allow_cancel()?;
        app.install_files_into(instance,metadata,game.clone(),false).await?;
        app.pack_state(&instance.id,"downloading")?;
    }
    let archive = input.clone();
    let destination = game.clone();
    let selected = plan.selected;
    tasks::blocking(move || safe_archive::extract_selected(&archive, &destination, &selected))
        .await??;
    let mut failed = Vec::new();
    let mut references = Vec::new();
    for (n, file) in plan.remote.iter().enumerate() {
        tasks::progress(
            "Downloading verified pack files",
            n as u64,
            plan.remote.len() as u64,
            "files",
        )?;
        let target = safe_join(&game, &file.path)?;
        let mut last = None;
        for url in &file.downloads {
            match app
                .downloads
                .to(url, &file.hashes, &target, &file.path)
                .await
            {
                Ok(()) => {
                    last = None;
                    break;
                }
                Err(e) => last = Some(e),
            }
        }
        if let Some(e) = last {
            failed.push(format!("{}: {}", file.path, e));
            continue;
        }
        ensure!(
            fs::metadata(&target)?.len() == file.size,
            "Pack file size differs from its manifest: {}",
            file.path
        );
        if server && file.path.starts_with("mods/") && file.path.ends_with(".jar") {
            let local = target.clone();let loader=family.clone();
            let descriptor = tasks::blocking(move || mods::inspect_mod_for(&local,Some(&loader))).await??;
            if !descriptor.is_empty() && descriptor.iter().all(|d| d.client_only) {
                fs::remove_file(&target)?;
                continue;
            }
        }
        references.push(file.clone());
    }
    ensure!(
        failed.is_empty(),
        "Required modpack downloads failed: {}",
        failed.join("; ")
    );
    for directory in CONTENT_DIRS {
        fs::create_dir_all(game.join(directory))?;
    }
    Ok(StagedPack {
        stage,
        game,
        preview: plan.preview,
        minecraft: mc,
        loader: family,
        loader_version: version,
        references,
    })
}
pub fn inventory(game: &Path) -> Result<BTreeMap<String, String>> {
    let mut files = BTreeMap::new();
    let mut names = BTreeSet::new();
    let mut total = 0u64;
    for category in CONTENT_DIRS.into_iter().chain(["options.txt"]) {
        let path = game.join(category);
        if !path.exists() {
            continue;
        }
        for entry in walkdir::WalkDir::new(path).follow_links(false) {
            tasks::check()?;
            let entry = entry?;
            ensure!(
                !entry.file_type().is_symlink(),
                "Pack content contains a link"
            );
            if entry.file_type().is_file() {
                total = total
                    .checked_add(entry.metadata()?.len())
                    .context("Pack size overflow")?;
                ensure!(
                    files.len() < 50_000
                        && total <= safe_archive::MAX_TOTAL
                        && entry.metadata()?.len() <= safe_archive::MAX_FILE,
                    "Pack content exceeded its file or size limit"
                );
                let relative = entry
                    .path()
                    .strip_prefix(game)?
                    .to_str()
                    .context("Invalid pack filename")?
                    .replace('\\', "/");
                approved(&relative)?;
                ensure!(
                    names.insert(relative.to_lowercase()),
                    "Game content has case-conflicting filenames: {relative}"
                );
                files.insert(relative, safe_archive::sha256(entry.path())?);
            }
        }
    }
    Ok(files)
}
pub fn pack_mods(game: &Path, references: &[PackFile]) -> Result<Vec<InstalledMod>> {pack_mods_for(game,references,None)}
pub fn pack_mods_for(game:&Path,references:&[PackFile],loader:Option<&Loader>)->Result<Vec<InstalledMod>> {
    let mut result = Vec::new();
    for directory in ["mods", "resourcepacks", "shaderpacks"] {
        if !game.join(directory).exists() {
            continue;
        }
        for entry in fs::read_dir(game.join(directory))? {
            let entry = entry?;
            if !entry.file_type()?.is_file() {
                continue;
            }
            let filename = entry
                .file_name()
                .to_str()
                .context("Invalid pack filename")?
                .to_string();
            let relative = format!("{directory}/{filename}");
            let reference = references.iter().find(|f| f.path == relative);
            let kind = match directory {
                "mods" => "mod",
                "resourcepacks" => "resourcepack",
                _ => "shader",
            };
            let descriptors = if kind == "mod" {
                mods::inspect_mod_for(&entry.path(),loader)?
            } else {
                Vec::new()
            };
            result.push(InstalledMod {
                project_id: format!("pack-{}", uuid::Uuid::new_v4()),
                version_id: String::new(),
                name: descriptors
                    .first()
                    .map(|d| d.id.clone())
                    .unwrap_or_else(|| filename.clone()),
                version: descriptors
                    .first()
                    .map(|d| d.version.clone())
                    .unwrap_or_else(|| "Pack file".into()),
                filename,
                enabled: true,
                kind: kind.into(),
                hashes: reference
                    .map(|f| f.hashes.clone())
                    .unwrap_or(BTreeMap::from([(
                        "sha256".into(),
                        safe_archive::sha256(&entry.path())?,
                    )])),
                url: reference
                    .and_then(|f| f.downloads.first())
                    .cloned()
                    .unwrap_or_default(),
                published: String::new(),
            });
        }
    }
    Ok(result)
}
pub fn write_record(pack: &StagedPack) -> Result<PackRecord> {
    let record = PackRecord {
        resolutions: Vec::new(),
        name: pack.preview.name.clone(),
        version: pack.preview.version.clone(),
        minecraft: pack.minecraft.clone(),
        loader: pack.loader.clone(),
        loader_version: pack.loader_version.clone(),
        files: inventory(&pack.game)?,
        launch_sha256: if pack.game.join("launch.json").is_file() {
            Some(safe_archive::sha256(&pack.game.join("launch.json"))?)
        } else {
            None
        },
    };
    let bytes = serde_json::to_vec_pretty(&record)?;
    ensure!(
        bytes.len() <= 8 * 1024 * 1024,
        "Pack inventory exceeds the metadata size limit"
    );
    atomic_write(&pack.game.join("spudzware-pack.json"), &bytes)?;
    Ok(record)
}
impl Launcher {
    pub fn pack_preview(&self, path: &Path) -> Result<Value> {
        Ok(json!(inspect_pack(path, false)?.preview))
    }
    pub async fn pack_import(&self, path: &Path, name: Option<&str>) -> Result<Instance> {
        let preview = inspect_pack(path, false)?.preview;
        self.pack_import_options(
            path,
            name,
            ImportOptions {
                sha256: Some(preview.sha256),
                ..Default::default()
            },
        )
        .await
    }
    pub(crate) async fn pack_import_existing(&self,path:&Path,mut instance:Instance,mut options:ImportOptions)->Result<Instance> {
        options.stage_conflicts=true;
        let pack=stage_pack_for(self,path,&options,false,Some(&mut instance)).await?;
        self.apply_saved_pack_decisions(&instance.id,&pack.game)?;
        self.pack_state(&instance.id,"installing")?;
        tasks::component_begin("configure")?;
        instance.mods=pack_mods_for(&pack.game,&pack.references,Some(&instance.loader))?;
        self.cache_content_artwork(&instance.id,&pack.game,&mut instance.mods).await?;
        let checks = mods::scan(&pack.game, &instance)?;
        if checks.iter().any(|c|c.level=="error"){self.diagnostics.error("modpack-dependencies",&serde_json::to_string(&checks)?);}
        if checks.iter().any(|c|c.level=="error") {
            self.retain_pack_attention(&instance.id,&pack,&checks)?;
            let _=pack.stage.persist();
            return Err(anyhow::anyhow!("{}",mods::attention_summary(&checks)));
        }
        if let Some(t)=tasks::current(){t.refingerprint(crate::instance_flow::fingerprint(&instance));}
        instance.status = "installing".into();
        let mut record=write_record(&pack)?;
        record.resolutions=self.pack_job(&instance.id)?.resolutions;
        atomic_write(&pack.game.join("spudzware-pack.json"),&serde_json::to_vec_pretty(&record)?)?;
        tasks::component_complete("configure",false)?;
        self.pack_state(&instance.id,"validating")?;
        tasks::component_begin("validate")?;self.verify_staged_runtime(&instance,&pack.game)?;
        for directory in ["saves", "screenshots", "logs"] {
            fs::create_dir_all(pack.game.join(directory))?;
        }
        let destination=self.store.game(&instance.id)?;
        ensure!(!destination.exists(),"Existing instance/world data is preserved. Review this incomplete instance before promoting the new pack.");
        tasks::commit("Promoting the fully verified staged game into its existing instance")?;
        fs::rename(&pack.game,&destination)?;
        self.store.put_instance(&instance)?;
        if let Err(e)=self.verify_runtime(&instance,true){instance.status="repair_required".into();self.store.put_instance(&instance)?;self.changed();return Err(e);}
        tasks::component_complete("validate",false)?;
        instance.status="ready".into();self.store.put_instance(&instance)?;self.changed();
        Ok(instance)
    }
}
pub(crate) fn read_record(game: &Path, instance: &Instance) -> Result<PackRecord> {
    let record: PackRecord = serde_json::from_slice(&read_metadata(
        &game.join("spudzware-pack.json"),
    )?)
    .context(
        "This instance has no valid imported-pack inventory. Create a new instance from the upload",
    )?;
    ensure!(
        record.minecraft == instance.minecraft
            && record.loader == instance.loader
            && record.loader_version == instance.loader_version,
        "Pack inventory does not match this instance"
    );
    ensure!(record.files.len() <= 50_000, "Pack inventory is too large");
    for (path, hash) in &record.files {
        approved(path)?;
        ensure!(checksum(hash, 64), "Invalid pack inventory checksum");
    }
    Ok(record)
}
fn remove_owned(path: &Path) -> Result<()> {
    if path.is_dir() {
        fs::remove_dir_all(path)?;
    } else if path.exists() {
        fs::remove_file(path)?;
    }
    Ok(())
}
fn copy_content(from: &Path, to: &Path, files: &BTreeMap<String, String>) -> Result<()> {
    for (path, hash) in files {
        tasks::check()?;
        let src = safe_join(from, path)?;
        let dst = safe_join(to, path)?;
        fs::create_dir_all(dst.parent().unwrap())?;
        atomic_copy(&src, &dst)?;
        verify(&dst, &BTreeMap::from([("sha256".into(), hash.clone())]))?;
    }
    Ok(())
}
impl Launcher {
    pub fn pack_update_preview(&self, id: &str, path: &Path) -> Result<Value> {
        self.ensure_stopped(id)?;
        let i = self.store.instance(id)?;
        let game = self.store.game(id)?;
        let old = read_record(&game, &i)?;
        let plan = inspect_pack(path, false)?;
        ensure!(
            plan.preview
                .minecraft
                .as_deref()
                .map(|mc| mc == i.minecraft)
                .unwrap_or(true)
                && plan
                    .preview
                    .loader
                    .as_ref()
                    .map(|l| *l == i.loader)
                    .unwrap_or(true),
            "This pack changes Minecraft or loader family. Create a new instance"
        );
        let targets: BTreeSet<_> = plan
            .selected
            .values()
            .map(String::as_str)
            .chain(plan.remote.iter().map(|f| f.path.as_str()))
            .collect();
        let removed: Vec<_> = old
            .files
            .keys()
            .filter(|p| !targets.contains(p.as_str()))
            .cloned()
            .collect();
        let configurations: Vec<_> = targets
            .iter()
            .filter(|p| {
                !p.starts_with("mods/") && safe_join(&game, p).map(|p| p.exists()).unwrap_or(false)
            })
            .copied()
            .collect();
        Ok(
            json!({"preview":plan.preview,"removed":removed,"configuration_changes":configurations,"notice":"A backup is made before committing. Modified removed files and unrelated content are retained. Worlds and screenshots stay in place."}),
        )
    }
    pub async fn pack_update(
        &self,
        id: &str,
        path: &Path,
        options: ImportOptions,
    ) -> Result<Instance> {
        ensure!(
            options.confirmed,
            "Confirm the pack update and configuration replacements"
        );
        let _lock = self.lock(id).await;
        self.ensure_stopped(id)?;
        let old_instance = self.store.instance(id)?;
        let game = self.store.game(id)?;
        let old_record = read_record(&game, &old_instance)?;
        let pack = stage_pack(self, path, &options, false).await?;
        for removal in &old_record.resolutions {
            let target=safe_join(&pack.game,&removal.path)?;
            if target.is_file()&&crate::safe_archive::sha256(&target)?==removal.sha256 {fs::remove_file(target)?;}
        }
        ensure!(
            pack.minecraft == old_instance.minecraft && pack.loader == old_instance.loader,
            "This pack changes Minecraft or loader family. Create a new instance"
        );
        let mut updated = old_instance.clone();
        updated.loader_version = pack.loader_version.clone();
        let metadata = self.metadata(&updated.minecraft).await?;
        if let Some(t)=tasks::current(){t.installation(crate::install_state::Installation::runtime(crate::instance_flow::fingerprint(&updated),false),id);}
        tasks::component_begin("prepare")?;tasks::component_complete("prepare",false)?;tasks::component_begin("java")?;
        let reused=self.java_for(&updated).is_ok();if !reused{self.install_java(updated.java_major).await?;}self.java_for(&updated)?;tasks::component_complete("java",reused)?;tasks::allow_cancel()?;
        self.install_files_into(&mut updated, metadata, pack.game.clone(), false)
            .await?;
        let mut new_record = write_record(&pack)?;
        new_record.resolutions=old_record.resolutions.clone();
        atomic_write(&pack.game.join("spudzware-pack.json"),&serde_json::to_vec_pretty(&new_record)?)?;
        let old_files = inventory(&game)?;
        let merged = pack.stage.0.join("merged");
        fs::create_dir_all(&merged)?;
        copy_content(&game, &merged, &old_files)?;
        for (path, old_hash) in &old_record.files {
            if !new_record.files.contains_key(path) && old_files.get(path) == Some(old_hash) {
                remove_owned(&safe_join(&merged, path)?)?;
            }
        }
        for (path, hash) in &new_record.files {
            if let Some((existing, _)) = old_files
                .iter()
                .find(|(p, _)| p.to_lowercase() == path.to_lowercase())
            {
                ensure!(
                    old_record.files.contains_key(existing),
                    "The update would replace an unrelated file: {existing}. Move it aside or create a new instance"
                );
                if existing != path {
                    remove_owned(&safe_join(&merged, existing)?)?;
                }
            }
            let target = safe_join(&merged, path)?;
            fs::create_dir_all(target.parent().unwrap())?;
            atomic_copy(&safe_join(&pack.game, path)?, &target)?;
            verify(&target, &BTreeMap::from([("sha256".into(), hash.clone())]))?;
        }
        for filename in ["launch.json", "spudzware-pack.json"] {
            atomic_copy(&pack.game.join(filename), &merged.join(filename))?;
        }
        tasks::component_begin("configure")?;
        let checks = mods::scan(&merged, &updated)?;
        if checks.iter().any(|c|c.level=="error"){self.diagnostics.error("modpack-dependencies",&serde_json::to_string(&checks)?);}
        ensure!(
            !checks.iter().any(|c| c.level == "error"),
            "{}", mods::attention_summary(&checks)
        );
        updated.mods = pack_mods_for(&merged, &pack.references,Some(&updated.loader))?;
        for entry in &mut updated.mods {
            if !pack
                .references
                .iter()
                .any(|r| r.path.ends_with(&format!("/{}", entry.filename)))
            {
                if let Some(old) = old_instance
                    .mods
                    .iter()
                    .find(|m| m.filename == entry.filename && m.kind == entry.kind)
                {
                    let directory = match entry.kind.as_str() {
                        "mod" => "mods",
                        "resourcepack" => "resourcepacks",
                        _ => "shaderpacks",
                    };
                    if !old.hashes.is_empty()
                        && verify(
                            &safe_join(&merged, &format!("{directory}/{}", entry.filename))?,
                            &old.hashes,
                        )
                        .is_ok()
                    {
                        *entry = old.clone();
                    }
                }
            }
        }
        if let Some(t)=tasks::current(){t.refingerprint(crate::instance_flow::fingerprint(&updated));}
        updated.status = "installing".into();tasks::component_complete("configure",false)?;tasks::component_begin("validate")?;self.verify_staged_runtime(&updated,&merged)?;
        tasks::stage("Backing up the current pack before its update")?;
        if crate::storage::size(&game.join("saves")) > 0 {
            self.backup_inner(id, None)?;
        }
        self.snapshot_inner(&old_instance, "Before imported modpack update")?;
        let receipt_path=self.store.instance_dir(id)?.join("runtime-integrity.json");let old_receipt=match fs::read(&receipt_path){Ok(v)=>Some(v),Err(e) if e.kind()==std::io::ErrorKind::NotFound=>None,Err(e)=>return Err(e.into())};
        let rollback = pack.stage.0.join("rollback");
        fs::create_dir_all(&rollback)?;
        let mut swapped = Vec::new();
        tasks::commit("Committing the reviewed modpack update")?;
        let result = (|| -> Result<()> {
            for category in CONTENT_DIRS.into_iter().chain([
                "options.txt",
                "launch.json",
                "spudzware-pack.json",
            ]) {
                let target = game.join(category);
                if target.exists() {
                    fs::rename(&target, rollback.join(category))?;
                }
                swapped.push(category);
                let incoming = merged.join(category);
                if incoming.exists() {
                    fs::rename(incoming, target)?;
                }
            }
            self.store.put_instance(&updated)?;self.verify_runtime(&updated,true)?;updated.status="ready".into();self.store.put_instance(&updated)?;tasks::component_complete("validate",false)?;
            Ok(())
        })();
        if let Err(error) = result {
            let mut failed = Vec::new();
            for category in swapped.into_iter().rev() {
                if let Err(e) = remove_owned(&game.join(category)) {
                    failed.push(e.to_string());
                }
                if rollback.join(category).exists() {
                    if let Err(e) = fs::rename(rollback.join(category), game.join(category)) {
                        failed.push(e.to_string());
                    }
                }
            }
            if let Some(bytes)=old_receipt{if let Err(e)=atomic_write(&receipt_path,&bytes){failed.push(e.to_string());}}else if receipt_path.exists(){if let Err(e)=fs::remove_file(&receipt_path){failed.push(e.to_string());}}
            if let Err(e) = self.store.put_instance(&old_instance) {
                failed.push(e.to_string());
            }
            if !failed.is_empty() {
                let recovery = self
                    .store
                    .root
                    .join("backups")
                    .join(format!("update-recovery-{}", uuid::Uuid::new_v4()));
                fs::create_dir_all(recovery.parent().unwrap())?;
                if fs::rename(&pack.stage.0, &recovery).is_ok() {
                    return Err(error.context(format!(
                        "Rollback needs attention; recover files from {}. {}",
                        recovery.display(),
                        failed.join("; ")
                    )));
                }
                std::mem::forget(pack);
                return Err(error.context(format!(
                    "Rollback needs attention; staged originals were retained. {}",
                    failed.join("; ")
                )));
            }
            return Err(error.context("The modpack update was rolled back"));
        }
        self.changed();
        Ok(updated)
    }
}
pub fn private_config(path: &str, bytes: &[u8]) -> bool {
    let lower = path.to_lowercase();
    if [
        "token",
        "secret",
        "session",
        "credential",
        "password",
        "account",
        ".env",
    ]
    .iter()
    .any(|key| lower.contains(key))
    {
        return true;
    }
    let Ok(text) = std::str::from_utf8(bytes) else {
        return true;
    };
    static SECRET: std::sync::OnceLock<regex::Regex> = std::sync::OnceLock::new();
    SECRET.get_or_init(||regex::Regex::new(r#"(?i)(?:access[_-]?token|refresh[_-]?token|session[_-]?token|api[_-]?key|client[_-]?secret|password|credential|authorization)\s*["']?\s*[:=]|Bearer\s+[A-Za-z0-9._-]+|\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+\b"#).unwrap()).is_match(text)
}
impl Launcher {
    pub fn pack_export_options(
        &self,
        id: &str,
        destination: &Path,
        include_files: bool,
    ) -> Result<Value> {
        self.ensure_stopped(id)?;
        ensure!(!destination.exists(), "Choose a new export filename");
        let extension = destination
            .extension()
            .and_then(|s| s.to_str())
            .unwrap_or("")
            .to_ascii_lowercase();
        ensure!(
            extension == "zip" || extension == "mrpack" || extension == "spw",
            "Export as .spw, .mrpack, or ZIP"
        );
        ensure!(
            !include_files || extension == "zip" || extension == "spw",
            "Bundled local files require ZIP mode and redistribution permission"
        );
        let instance = self.store.instance(id)?;
        let game = self.store.game(id)?;
        let all = inventory(&game)?;
        let mut references = Vec::new();
        let mut bundled = Vec::new();
        let mut excluded = Vec::new();
        let mut missing = Vec::new();
        let mut configurations = Vec::new();
        for (path, _) in all {
            tasks::check()?;
            if path.ends_with(".disabled") {
                continue;
            }
            let binary = ["mods/", "resourcepacks/", "shaderpacks/"]
                .iter()
                .any(|prefix| path.starts_with(prefix));
            let local = safe_join(&game, &path)?;
            if binary {
                let tracked = instance
                    .mods
                    .iter()
                    .find(|m| m.enabled && path.ends_with(&format!("/{}", m.filename)));
                if let Some(m) = tracked.filter(|m| {
                    !m.url.is_empty()
                        && m.hashes
                            .get("sha1")
                            .map(|s| checksum(s, 40))
                            .unwrap_or(false)
                        && m.hashes
                            .get("sha512")
                            .map(|s| checksum(s, 128))
                            .unwrap_or(false)
                }) {
                    let url = allowed_url(&m.url)?;
                    if url.query().is_none() && url.fragment().is_none() {
                        verify(&local, &m.hashes)?;
                        references.push(PackFile {
                            path,
                            hashes: m.hashes.clone(),
                            downloads: vec![m.url.clone()],
                            size: fs::metadata(local)?.len(),
                            env: BTreeMap::from([
                                ("client".into(), "required".into()),
                                ("server".into(), "optional".into()),
                            ]),
                        });
                        continue;
                    }
                }
                if include_files {
                    bundled.push((local, path));
                } else {
                    missing.push(path);
                }
                continue;
            }
            if fs::metadata(&local)?.len() > 8 * 1024 * 1024 {
                excluded.push(path);
                continue;
            }
            let bytes = fs::read(local)?;
            if private_config(&path, &bytes) {
                excluded.push(path);
            } else {
                configurations.push((path, bytes));
            }
        }
        ensure!(
            (extension != "mrpack" && extension != "spw") || missing.is_empty(),
            "Reference-only exports cannot include local or untracked files: {}. Enable permitted local files for SPUDZWARE .spw, or choose ZIP and review redistribution permission",
            missing.join(", ")
        );
        let mut dependencies = BTreeMap::from([("minecraft".into(), instance.minecraft.clone())]);
        if let Some(version) = &instance.loader_version {
            let key = match instance.loader {
                Loader::Fabric => "fabric-loader",
                Loader::Quilt => "quilt-loader",
                Loader::Forge => "forge",
                Loader::Neoforge => "neoforge",
                Loader::Vanilla => bail!("Vanilla cannot specify a loader release"),
            };
            dependencies.insert(key.into(), version.clone());
        }
        let version = format!("spudzware-{}", now());
        let index = PackIndex {
            format: 1,
            game: "minecraft".into(),
            version: version.clone(),
            name: instance.name.clone(),
            files: references,
            dependencies,
        };
        let metadata = json!({"formatVersion":1,"name":instance.name,"version":version,"minecraft":instance.minecraft,"loader":instance.loader,"loaderVersion":instance.loader_version,"missingFiles":missing,"excludedPrivateFiles":excluded,"bundledFilesRequireRedistributionPermission":include_files});
        let temporary = destination.with_extension(format!("{}.tmp", uuid::Uuid::new_v4()));
        fs::create_dir_all(destination.parent().context("Missing export directory")?)?;
        let result = (|| -> Result<()> {
            let file = fs::OpenOptions::new()
                .create_new(true)
                .write(true)
                .open(&temporary)?;
            let mut zip = zip::ZipWriter::new(file);
            let options = zip::write::SimpleFileOptions::default()
                .compression_method(zip::CompressionMethod::Deflated);
            zip.start_file("modrinth.index.json", options)?;
            zip.write_all(&serde_json::to_vec_pretty(&index)?)?;
            zip.start_file("spudzware.pack.json", options)?;
            zip.write_all(&serde_json::to_vec_pretty(&metadata)?)?;
            for (path, bytes) in &configurations {
                tasks::check()?;
                zip.start_file(format!("overrides/{path}"), options)?;
                zip.write_all(bytes)?;
            }
            for (n, (local, path)) in bundled.iter().enumerate() {
                tasks::progress(
                    "Exporting permitted local pack files",
                    n as u64,
                    bundled.len() as u64,
                    "files",
                )?;
                zip.start_file(format!("overrides/{path}"), options)?;
                let mut source = fs::File::open(local)?;
                let mut total = 0u64;
                loop {
                    tasks::check()?;
                    let mut buf = [0; 64 * 1024];
                    let count = source.read(&mut buf)?;
                    if count == 0 {
                        break;
                    }
                    total += count as u64;
                    ensure!(
                        total <= safe_archive::MAX_FILE,
                        "Export file exceeded its size limit"
                    );
                    zip.write_all(&buf[..count])?;
                }
            }
            zip.finish()?.sync_all()?;
            let mut verify = zip::ZipArchive::new(fs::File::open(&temporary)?)?;
            for n in 0..verify.len() {
                tasks::check()?;
                std::io::copy(&mut verify.by_index(n)?, &mut std::io::sink())?;
            }
            drop(verify);
            ensure!(
                !destination.exists(),
                "The export destination now exists; choose another filename"
            );
            tasks::commit("Saving the verified modpack export")?;
            fs::rename(&temporary, destination)?;
            Ok(())
        })();
        if result.is_err() {
            let _ = fs::remove_file(&temporary);
        }
        result?;
        Ok(
            json!({"path":destination,"excluded_private_files":excluded,"missing_files":missing,"bundled_files":bundled.len(),"references":index.files.len()}),
        )
    }
}
