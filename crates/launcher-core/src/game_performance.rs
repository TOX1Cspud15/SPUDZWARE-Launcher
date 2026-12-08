//! Opt-in desktop launch policy. No graphics edits, mod installation or OS tuning.
use crate::{model::{Instance, Loader, Settings}, Launcher};
use serde::Serialize;

#[derive(Debug, Serialize)]
pub struct MemoryPlan {
    pub enabled: bool,
    pub automatic_memory: bool,
    pub configured_limit_mb: u64,
    pub initial_heap_mb: u64,
    pub maximum_heap_mb: u64,
    pub recommendation_mb: u64,
    pub available_system_mb: Option<u64>,
    pub graphics_preserved: bool,
    pub detail: String,
    pub warnings: Vec<String>,
}

fn custom_heap(args: &[String]) -> bool {
    args.iter().any(|s| ["-Xms", "-Xmx", "-Xmn", "-XX:MinHeapSize=", "-XX:InitialHeapSize=", "-XX:MaxHeapSize=",
        "-XX:NewSize=", "-XX:MaxNewSize=",
        "-XX:SoftMaxHeapSize=", "-XX:MaxRAM=", "-XX:MaxRAMPercentage=",
        "-XX:InitialRAMPercentage=", "-XX:MinRAMPercentage="].iter().any(|prefix| s.starts_with(prefix)))
}
pub fn memory_plan(instance: &Instance, settings: &Settings, available_mb: Option<u64>) -> MemoryPlan {
    let mods = instance.mods.iter().filter(|m| m.enabled && m.kind == "mod").count();
    let recommendation = if mods >= 200 { 8192 } else if mods >= 100 { 6144 }
        else if mods >= 25 || matches!(instance.loader, Loader::Forge | Loader::Neoforge) { 4096 }
        else if instance.java_major >= 21 { 3072 } else if instance.java_major >= 17 { 2048 } else { 1536 };
    let enabled = settings.experimental_game_optimization;
    let automatic = enabled && settings.automatic_game_memory && !instance.vr && !custom_heap(&instance.jvm_args);
    let maximum = if automatic { instance.ram_mb.min(recommendation) } else { instance.ram_mb };
    let initial = if enabled && !instance.vr && !custom_heap(&instance.jvm_args) {
        maximum.min(if maximum <= 1536 { 256 } else { 512 })
    } else { instance.ram_mb.min(1024) };
    let detail = if !enabled { "Experimental optimization is off. Normal launch memory is preserved." }
        else if instance.vr { "Desktop VR keeps its selected heap. Launcher background work is still reduced." }
        else if custom_heap(&instance.jvm_args) { "Custom heap arguments are present. Your existing memory policy takes priority." }
        else if automatic { "Automatic memory uses a conservative starting target within your saved RAM limit. Large packs may need a higher manual limit." }
        else { "Java starts with a smaller heap and can grow to your saved RAM limit. Graphics, shaders, mods and Java's collector are preserved." };
    let mut warnings = Vec::new();
    if enabled && instance.ram_mb < recommendation {
        warnings.push(format!("The selected {} MB limit is below the {} MB starting recommendation for this instance. It has not been raised automatically.", instance.ram_mb, recommendation));
    }
    if let Some(free) = available_mb {
        if enabled && free < maximum.saturating_add(1536) {
            warnings.push("Other applications are using memory. The Java heap limit does not include Minecraft's native memory or Windows; close unneeded applications if gameplay stutters.".into());
        }
    }
    MemoryPlan { enabled, automatic_memory: automatic, configured_limit_mb: instance.ram_mb,
        initial_heap_mb: initial, maximum_heap_mb: maximum, recommendation_mb: recommendation,
        available_system_mb: available_mb, graphics_preserved: true, detail: detail.into(), warnings }
}
impl Launcher {
    pub(crate) fn launch_memory_plan(&self, instance: &Instance) -> anyhow::Result<MemoryPlan> {
        Ok(memory_plan(instance, &self.store.settings()?, None))
    }
    pub(crate) fn performance_preview(&self, payload: &serde_json::Value) -> anyhow::Result<MemoryPlan> {
        let instance = self.store.instance(crate::text(payload, "id")?)?;
        let mut settings = self.store.settings()?;
        if let Some(enabled) = payload["enabled"].as_bool() { settings.experimental_game_optimization = enabled; }
        if let Some(automatic) = payload["automatic_memory"].as_bool() { settings.automatic_game_memory = automatic; }
        let mut system = sysinfo::System::new(); system.refresh_memory();
        Ok(memory_plan(&instance, &settings, Some(system.available_memory() / 1024 / 1024)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::test_instance;
    fn instance() -> Instance { let mut i=test_instance();i.ram_mb=4096;i.java_major=25;i }
    #[test] fn old_settings_keep_the_experiment_off_and_the_exact_heap_policy() {
        let settings:Settings=serde_json::from_str("{\"default_ram_mb\":6144,\"discord_presence\":false}").unwrap();
        assert!(!settings.experimental_game_optimization);assert!(!settings.automatic_game_memory);
        let i=instance();let p=memory_plan(&i,&settings,None);assert_eq!((p.initial_heap_mb,p.maximum_heap_mb),(1024,4096));
        assert_eq!(settings.default_ram_mb,6144);assert!(!settings.discord_presence);
    }
    #[test] fn enabled_mode_keeps_the_ram_ceiling_and_all_game_settings() {
        let i=instance();let original=serde_json::to_value(&i).unwrap();let mut settings=Settings::default();settings.experimental_game_optimization=true;
        let p=memory_plan(&i,&settings,None);assert_eq!((p.initial_heap_mb,p.maximum_heap_mb),(512,4096));assert!(!p.automatic_memory);assert!(p.graphics_preserved);
        assert_eq!(original,serde_json::to_value(&i).unwrap());
    }
    #[test] fn automatic_memory_is_a_separate_opt_in_and_never_exceeds_the_saved_limit() {
        let mut i=instance();let mut settings=Settings::default();settings.automatic_game_memory=true;
        assert_eq!(memory_plan(&i,&settings,None).maximum_heap_mb,4096);
        settings.experimental_game_optimization=true;assert_eq!(memory_plan(&i,&settings,None).maximum_heap_mb,3072);
        i.ram_mb=2048;let plan=memory_plan(&i,&settings,None);assert_eq!(plan.maximum_heap_mb,2048);assert!(!plan.warnings.is_empty());
    }
    #[test] fn custom_heap_and_vr_are_not_retuned() {
        let mut i=instance();let mut s=Settings::default();s.experimental_game_optimization=true;s.automatic_game_memory=true;
        for flag in ["-Xmn2G","-XX:MinHeapSize=2147483648","-XX:NewSize=2147483648","-XX:MaxNewSize=2147483648","-XX:MaxHeapSize=4294967296","-XX:InitialRAMPercentage=25","-XX:SoftMaxHeapSize=3072M"] {
            i.jvm_args=vec![flag.into()];let p=memory_plan(&i,&s,None);assert!(!p.automatic_memory);assert_eq!((p.initial_heap_mb,p.maximum_heap_mb),(1024,4096));
        }
        i.jvm_args.clear();i.vr=true;let p=memory_plan(&i,&s,None);assert_eq!((p.initial_heap_mb,p.maximum_heap_mb),(1024,4096));assert!(!p.automatic_memory);
    }
    #[test] fn memory_pressure_warns_instead_of_changing_flags_or_allocating_more_memory() {
        let i=instance();let mut s=Settings::default();s.experimental_game_optimization=true;
        let p=memory_plan(&i,&s,Some(600));assert_eq!(p.maximum_heap_mb,4096);assert!(!p.warnings.is_empty());
        let off=memory_plan(&i,&Settings::default(),Some(600));assert!(off.warnings.is_empty());
    }
    #[test] fn every_supported_java_keeps_a_bounded_initial_heap() {
        let mut i=instance();let mut s=Settings::default();s.experimental_game_optimization=true;
        for java in [8,17,21,25] { for cap in [512,1024,1536,2048,4096,8192,32768] {
            i.java_major=java;i.ram_mb=cap;let p=memory_plan(&i,&s,None);assert!(p.initial_heap_mb<=p.maximum_heap_mb&&p.maximum_heap_mb==cap);
        }}
    }
    #[test] fn automatic_target_counts_enabled_game_mods_and_preserves_loader_headroom() {
        let mut i=instance();i.ram_mb=16384;
        let mut s=Settings::default();s.experimental_game_optimization=true;s.automatic_game_memory=true;
        for (count, expected) in [(24,3072),(25,4096),(100,6144),(200,8192)] {
            i.mods=(0..count).map(|n| crate::model::InstalledMod {project_id:n.to_string(),version_id:"fixture".into(),name:"Fixture".into(),version:"1".into(),filename:format!("{n}.jar"),enabled:true,kind:"mod".into(),hashes:Default::default(),url:String::new(),published:String::new()}).collect();
            assert_eq!(memory_plan(&i,&s,None).maximum_heap_mb,expected);
        }
        for m in &mut i.mods { m.enabled=false; }
        assert_eq!(memory_plan(&i,&s,None).maximum_heap_mb,3072);
        for m in &mut i.mods { m.enabled=true;m.kind="shader".into(); }
        assert_eq!(memory_plan(&i,&s,None).maximum_heap_mb,3072);
        i.mods.clear();
        for loader in [Loader::Forge,Loader::Neoforge] {i.loader=loader;assert_eq!(memory_plan(&i,&s,None).maximum_heap_mb,4096);}
    }
    #[test] fn real_argument_builder_only_changes_the_opted_in_heap_and_reverts_exactly() {
        use crate::{model::Account, security::atomic_write};
        let root=tempfile::tempdir().unwrap();let app=Launcher::new(root.path().into()).unwrap();let mut i=instance();i.minecraft="26.3".into();
        app.store.put_instance(&i).unwrap();let game=app.store.game(&i.id).unwrap();std::fs::create_dir_all(&game).unwrap();
        let client=root.path().join("downloads/versions/26.3/client.jar");std::fs::create_dir_all(client.parent().unwrap()).unwrap();std::fs::write(client,b"fixture").unwrap();
        let metadata=serde_json::json!({"mainClass":"fixture.Main","libraries":[],"arguments":{"jvm":["-Dquality=preserved","-cp","${classpath}"],"game":["--username","${auth_player_name}","--accessToken","${auth_access_token}"]}});
        atomic_write(&game.join("launch.json"),serde_json::to_vec(&metadata).unwrap().as_slice()).unwrap();
        let account:Account=serde_json::from_value(serde_json::json!({"id":"fixture","username":"Fixture","expires_at":u64::MAX,"last_used":1,"minecraft_profile_id":"0".repeat(32)})).unwrap();
        let original=app.launch_arguments(&i,&account,"fixture-token",None).unwrap();assert_eq!(original.0[0],"-Xms1024M");assert_eq!(original.0[1],"-Xmx4096M");
        let mut settings=app.store.settings().unwrap();settings.experimental_game_optimization=true;app.store.put_settings(&settings).unwrap();
        let enabled=app.launch_arguments(&i,&account,"fixture-token",None).unwrap();assert_eq!(enabled.0[0],"-Xms512M");assert_eq!(&enabled.0[1..],&original.0[1..]);assert_eq!(enabled.1,original.1);
        settings.automatic_game_memory=true;app.store.put_settings(&settings).unwrap();let automatic=app.launch_arguments(&i,&account,"fixture-token",None).unwrap();assert_eq!(automatic.0[1],"-Xmx3072M");assert_eq!(&automatic.0[2..],&original.0[2..]);assert_eq!(automatic.1,original.1);
        settings.experimental_game_optimization=false;app.store.put_settings(&settings).unwrap();assert_eq!(app.launch_arguments(&i,&account,"fixture-token",None).unwrap(),original);
        assert_eq!(std::fs::read(game.join("launch.json")).unwrap(),serde_json::to_vec(&metadata).unwrap());assert!(!game.join("options.txt").exists());
    }
}
