from pathlib import Path
import shutil
r=Path(__file__).resolve().parents[2];p=r/'crates/launcher-core/src/mods.rs'
before=r/'Reports/desktop-wide116/before/crates/launcher-core/src/mods.rs';before.parent.mkdir(parents=True,exist_ok=True)
assert not before.exists(),'Already applied; inspect current source first'
shutil.copy2(p,before);s=p.read_text()
helper='''// Every recursively opened entry shares the same size/depth budget.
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
    let text=std::str::from_utf8(&bytes)?.replace('\\r',"");let mut key=String::new();
    for line in text.lines(){
        if line.is_empty(){break;}
        if let Some(rest)=line.strip_prefix(' '){if let Some(value)=entries.get_mut(&key){let value:&mut String=value;value.push_str(rest);}else{bail!("Orphaned manifest continuation");}}
        else if let Some((k,v))=line.split_once(": "){key=k.to_ascii_lowercase();ensure!(entries.insert(key.clone(),v.to_string()).is_none(),"Repeated manifest attribute");}
    }Ok(entries)
}
'''
anchor='fn read_metadata_budget<R: Read + std::io::Seek>('
assert s.count(anchor)==1;s=s.replace(anchor,helper+anchor,1)
anchor='    let present: BTreeMap<_,_> = '
assert s.count(anchor)==1;s=s.replace(anchor,'    let first_row=out.len();\n    let manifest=mod_manifest(mod_entry(&mut archive,"META-INF/MANIFEST.MF",budget,1024*1024)?)?;\n'+anchor,1)
a='''                let version = m
                    .get("version")
                    .and_then(toml::Value::as_str)
                    .unwrap_or("unknown");'''
b=a+'''
                let version=if version=="${file.jarVersion}"{manifest.get("implementation-version").map(String::as_str).unwrap_or("unknown")}else{version};'''
assert s.count(a)==1;s=s.replace(a,b,1)
anchor='''    Ok(())
}
fn matching(loader: &str, target: &Loader) -> bool {'''
nested='''    // Forge/NeoForge resolve declared jar-in-jar entries even when their outer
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
fn matching(loader: &str, target: &Loader) -> bool {'''
assert s.count(anchor)==1;s=s.replace(anchor,nested,1)
s=s.replace('fn requirement_matches(version:&str, requirement:&Value)->bool {','fn requirement_matches(version:&str, requirement:&Value,loader:&str)->bool {')
s=s.replace('version_satisfies(version,s)!=Some(false)','version_satisfies_for(version,s,loader)!=Some(false)')
s=s.replace('requirement_matches(v,r)','requirement_matches(v,r,&m.loader)')
s=s.replace('requirement_result(found,requirement)','requirement_result(found,requirement,&m.loader)')
s=s.replace('version_satisfies(found, r) == Some(false)','version_satisfies_for(found, r,&m.loader) == Some(false)')
s=s.replace('fn requirement_result(version:&str,requirement:&Value)->Option<bool>{','fn requirement_result(version:&str,requirement:&Value,loader:&str)->Option<bool>{')
s=s.replace('return version_satisfies(version,s);','return version_satisfies_for(version,s,loader);')
s=s.replace('.map(|s|version_satisfies(version,s)).collect()', '.map(|s|version_satisfies_for(version,s,loader)).collect()')
s=s.replace('requirement_result(version,requirement)','requirement_result(version,requirement,&m.loader)')
s=s.replace('version_satisfies(&instance.minecraft, r)','version_satisfies_for(&instance.minecraft, r,&d.loader)')
anchor='pub fn version_satisfies(version: &str, predicate: &str) -> Option<bool> {'
assert s.count(anchor)==1;s=s.replace(anchor,'''fn version_satisfies_for(version:&str,predicate:&str,loader:&str)->Option<bool>{
    let p=predicate.trim();
    // Maven's unbracketed version is a recommendation (unbounded), whereas
    // Fabric/Quilt literals are exact. Keep the declared text for review.
    if ["forge","neoforge"].contains(&loader)&&!p.is_empty()&&!p.starts_with(['[','('])&&p.len()<=1024&&!p.chars().any(|c|c.is_whitespace()||"<>=^~*|,".contains(c)) {return Some(true);}
    version_satisfies(version,p)
}
'''+anchor,1)
p.write_text(s,encoding='utf-8')
print('Bounded Forge jar-in-jar discovery, manifest version substitution and loader-specific Maven constraints applied.')
