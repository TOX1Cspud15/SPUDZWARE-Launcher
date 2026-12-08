use super::*;
use std::io::Write;

fn zip(entries:&[(&str,Vec<u8>)])->Vec<u8>{
    let mut z=zip::ZipWriter::new(Cursor::new(Vec::new()));
    for (name,data) in entries {z.start_file(*name,zip::write::SimpleFileOptions::default()).unwrap();z.write_all(data).unwrap();}
    z.finish().unwrap().into_inner()
}
fn fixture_jar(row:&Value)->Vec<u8>{
    let mut entries:Vec<(&str,Vec<u8>)>=row["entries"].as_object().unwrap().iter().map(|(k,v)|(k.as_str(),v.as_str().unwrap().as_bytes().to_vec())).collect();
    entries.extend(row["nested"].as_object().unwrap().iter().map(|(k,v)|(k.as_str(),fixture_jar(v))));zip(&entries)
}
fn fixture()->(tempfile::TempDir,Instance){
    let t=tempfile::tempdir().unwrap();fs::create_dir(t.path().join("mods")).unwrap();
    let rows:Value=serde_json::from_str(include_str!("../../../../tests/fixtures/forge-pack116.json")).unwrap();
    for row in rows.as_array().unwrap(){fs::write(t.path().join("mods").join(row["file"].as_str().unwrap()),fixture_jar(&row["jar"])).unwrap();}
    let mut i=crate::model::test_instance();i.minecraft="1.20.1".into();i.java_major=17;i.loader=Loader::Forge;i.loader_version=Some("47.4.20".into());(t,i)
}
#[test] fn all_eight_screenshot_dependency_edges_use_real_bundled_metadata(){
    let(t,i)=fixture();let facts=dependency_facts(t.path(),&i).unwrap();
    for (consumer,provider) in [("amendments","moonlight"),("continuity","connectormod"),("eatinganimation","gml"),("fzzy_config","kotlinforforge"),("netherchested","puzzlesapi"),("particle_core","kotlinforforge"),("puzzleslib","puzzlesaccessapi")]{
        let f=facts.iter().find(|f|f.mod_id==consumer&&f.dependency==provider&&f.kind=="REQUIRED").unwrap();
        assert!(["PROVIDED AS NESTED","PROVIDED BY PACK"].contains(&f.status.as_str()),"{consumer} -> {provider}: {}",f.status);
    }
    assert_eq!(version_satisfies_for("1.0.4+1.20.1+forge","1.0.0+1.20.1+forge","forge"),Some(true));
    let connector=facts.iter().find(|f|f.mod_id=="connectormod"&&f.kind=="PROVIDED").unwrap();assert_eq!(connector.installed.as_deref(),Some("1.0.0-beta.46+1.20.1"));
    let checks=scan(t.path(),&i).unwrap();assert!(!checks.iter().any(|c|c.title=="Unreadable mod"),"{:?}",checks.iter().map(|c|&c.detail).collect::<Vec<_>>());
}
#[test] fn removing_an_actual_bundled_provider_still_reports_missing(){
    let(t,i)=fixture();fs::remove_file(t.path().join("mods/kotlinforforge-4.12.0-all.jar")).unwrap();
    assert!(scan(t.path(),&i).unwrap().iter().any(|c|c.title=="Missing dependency"&&c.detail=="fzzy_config requires kotlinforforge"));
}
#[test] fn forge_recommended_version_does_not_weaken_exact_fabric_or_bracketed_ranges(){
    for loader in ["forge","neoforge"]{assert_eq!(version_satisfies_for("1.20-2.16.36","1.20-2.16.0",loader),Some(true));assert_eq!(version_satisfies_for("1.3.0","[1.0,1.2]",loader),Some(false));assert_eq!(version_satisfies_for("1.3.0","[1.2]",loader),Some(false));}
    for loader in ["fabric","quilt"]{assert_eq!(version_satisfies_for("1.2.1","1.2.0",loader),Some(false));}
}
#[test] fn declared_paths_only_and_same_limits_apply_to_nested_forge(){
    let hidden=zip(&[("META-INF/mods.toml",b"[[mods]]\nmodId='hidden'\nversion='1.0'\n".to_vec())]);
    let data=zip(&[("unreferenced.jar",hidden)]);let mut out=Vec::new();read_metadata_for(Cursor::new(data),"container.jar",0,&mut out,Some(&Loader::Forge)).unwrap();assert!(out.is_empty());
    for path in ["../escape.jar","/absolute.jar","C:/escape.jar","META-INF/missing.jar"]{
        let data=zip(&[("META-INF/jarjar/metadata.json",serde_json::to_vec(&json!({"jars":[{"path":path}]})).unwrap())]);
        assert!(read_metadata_for(Cursor::new(data),"unsafe.jar",0,&mut Vec::new(),Some(&Loader::Forge)).is_err(),"{path}");
    }
}
#[test] fn nested_depth_and_manifest_byte_limits_remain_enforced(){
    let mut data=zip(&[("META-INF/mods.toml",b"[[mods]]\nmodId='inner'\nversion='1.0'\n".to_vec())]);
    for _ in 0..5{data=zip(&[("META-INF/jarjar/metadata.json",br#"{"jars":[{"path":"inner.jar"}]}"#.to_vec()),("inner.jar",data)]);}
    assert!(read_metadata_for(Cursor::new(data),"deep.jar",0,&mut Vec::new(),Some(&Loader::Forge)).is_err());
    let data=zip(&[("META-INF/MANIFEST.MF",vec![b'x';1024*1024+1])]);assert!(read_metadata_for(Cursor::new(data),"large.jar",0,&mut Vec::new(),Some(&Loader::Forge)).is_err());
}
#[test] fn a_manifest_claim_without_its_registered_locator_cannot_invent_a_mod(){
    let nested=zip(&[("META-INF/mods.toml",b"[[mods]]\nmodId='ghost'\nversion='${file.jarVersion}'\n".to_vec()),("META-INF/MANIFEST.MF",b"Implementation-Version: 1.2.3\r\n\r\n".to_vec())]);
    let data=zip(&[("META-INF/MANIFEST.MF",b"Embedded-Dependencies-Mod: declared.jar\r\n\r\n".to_vec()),("declared.jar",nested)]);
    let mut out=Vec::new();read_metadata_for(Cursor::new(data),"library.jar",0,&mut out,Some(&Loader::Forge)).unwrap();assert!(out.is_empty());
}
#[test] fn large_signed_jar_digests_do_not_hide_its_small_main_manifest(){
    let mut manifest=b"Manifest-Version: 1.0\r\nImplementation-Version: 3.4.5\r\n\r\n".to_vec();manifest.extend(vec![b'x';2*1024*1024]);
    let data=zip(&[("META-INF/MANIFEST.MF",manifest),("META-INF/mods.toml",b"[[mods]]\nmodId='signedmod'\nversion='${file.jarVersion}'\n".to_vec())]);let mut out=Vec::new();
    read_metadata_for(Cursor::new(data),"signed.jar",0,&mut out,Some(&Loader::Forge)).unwrap();assert_eq!(out[0].version,"3.4.5");
    let data=zip(&[("META-INF/MANIFEST.MF",vec![b'x';2*1024*1024]),("fabric.mod.json",br#"{"id":"fabricmod","version":"1.0"}"#.to_vec())]);
    let mut out=Vec::new();read_metadata_for(Cursor::new(data),"fabric.jar",0,&mut out,Some(&Loader::Fabric)).unwrap();assert_eq!(out[0].id,"fabricmod");
}
