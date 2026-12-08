//! Full receipt verification with bounded I/O overlap, never cached launch permission.
use crate::{readiness::Budget, security::{safe_join, verify}, tasks};
use anyhow::{Context, Result};
use serde_json::Value;
use std::{collections::BTreeMap, path::Path, sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering}, time::Instant};

#[derive(Default)]
pub(crate) struct Verification {pub reused:usize,pub hashed:usize,pub asset_worker_ms:u64,pub runtime_worker_ms:u64}
#[derive(Default)]
struct WorkTimes {assets:u64,runtime:u64}
pub(crate) fn check(root: &Path, rows: &[Value]) -> Result<Verification> {
    let assets=crate::launch_assets::Assets::load(root);
    let workers=worker_count(rows.len(),std::thread::available_parallelism().map_or(1,|n|n.get()),assets.known_count(),cfg!(windows));
    let times=check_with_options(root, rows, workers,Some(&assets))?;
    assets.finish();
    let (reused,hashed)=assets.counts();
    Ok(Verification{reused,hashed,asset_worker_ms:times.assets,runtime_worker_ms:times.runtime})
}
fn worker_count(rows:usize,cores:usize,known:usize,windows:bool)->usize{
    // Only metadata-heavy repeat checks use four small workers on larger CPUs.
    // Initial/full checks and lower-core machines retain the existing I/O bound.
    if windows&&rows>=512&&known>=512&&cores>=8 {4}
    else if rows>=64 {cores.clamp(1,2)}else{1}
}

pub(crate) fn check_full(root:&Path,rows:&[Value])->Result<()>{check_with_options(root,rows,2,None).map(|_|())}
#[cfg(test)] fn check_with_workers(root: &Path, rows: &[Value], workers: usize) -> Result<()> {
    check_with_options(root,rows,workers,None).map(|_|())
}
fn check_with_options(root: &Path, rows: &[Value], workers: usize, assets:Option<&crate::launch_assets::Assets>) -> Result<WorkTimes> {
    let next = AtomicUsize::new(0);
    let completed = AtomicUsize::new(0);
    let stopped = AtomicBool::new(false);
    let progress_at = AtomicU64::new(0);
    let asset_ns=AtomicU64::new(0);let runtime_ns=AtomicU64::new(0);
    let started = Instant::now();
    let context = tasks::current();
    let deadline = Budget::deadline();
    let work = || -> Result<()> {
        let _budget = Budget::until(deadline);
        while !stopped.load(Ordering::Relaxed) {
            tasks::check()?;
            let at = next.fetch_add(1, Ordering::Relaxed);
            let Some(row) = rows.get(at) else { break };
            let relative=row["path"].as_str().context("Managed path missing")?;
            let expected=row["sha256"].as_str().context("Managed hash missing")?;
            let file_started=Instant::now();
            let held_path=assets.and_then(|cache|cache.checked_path(relative));
            let ancestors_held=held_path.is_some();
            let file=match held_path {Some(file)=>file,None=>safe_join(root,relative)?};
            let reused=match assets {Some(cache)=>cache.verify(&file,relative,expected)?,None=>false};
            if !reused {let file=if ancestors_held{safe_join(root,relative)?}else{file};
                verify(&file, &BTreeMap::from([("sha256".into(), expected.into())]))
                .with_context(|| format!("Managed component needs repair: {}", file.file_name().unwrap_or_default().to_string_lossy()))?;
            }
            let timer=if relative.starts_with("downloads/assets/"){&asset_ns}else{&runtime_ns};
            timer.fetch_add(file_started.elapsed().as_nanos().min(u64::MAX as u128) as u64,Ordering::Relaxed);
            let done = completed.fetch_add(1, Ordering::Relaxed) + 1;
            let ms = started.elapsed().as_millis() as u64;
            let previous = progress_at.load(Ordering::Relaxed);
            if ms.saturating_sub(previous) >= 250 && progress_at.compare_exchange(previous, ms, Ordering::Relaxed, Ordering::Relaxed).is_ok() {
                tasks::progress("Checking installed files", done as u64, rows.len() as u64, "files")?;
            }
        }
        Ok(())
    };
    // Both workers finish before returning; no checker is left running after failure/cancel.
    std::thread::scope(|scope| -> Result<()> {
        let handles: Vec<_> = (0..workers.clamp(1, 4)).map(|_| {
            let context = context.clone();
            let work = &work;
            let stopped = &stopped;
            scope.spawn(move || tasks::on_blocking_thread(context, || {
                let result = work();
                if result.is_err() { stopped.store(true, Ordering::Relaxed); }
                result
            }))
        }).collect();
        let mut failure = None;
        for handle in handles {
            let result = handle.join().map_err(|_| anyhow::anyhow!("Runtime file checker stopped unexpectedly")).and_then(|r| r);
            if let Err(error) = result { failure.get_or_insert(error); }
        }
        if let Some(error) = failure { return Err(error); }
        tasks::progress("Checking installed files", rows.len() as u64, rows.len() as u64, "files")
    })?;
    Ok(WorkTimes{assets:asset_ns.load(Ordering::Relaxed)/1_000_000,runtime:runtime_ns.load(Ordering::Relaxed)/1_000_000})
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::fs;
    fn fixture() -> (tempfile::TempDir, Vec<Value>) {
        let dir = tempfile::tempdir().unwrap();
        fs::create_dir_all(dir.path().join("shared/assets")).unwrap();
        let rows = (0..130).map(|i| {
            let path = format!("shared/assets/{i}.bin");
            let file = dir.path().join(&path);
            fs::write(&file, format!("verified content {i}")).unwrap();
            json!({"path":path,"sha256":crate::safe_archive::sha256(&file).unwrap()})
        }).collect();
        (dir, rows)
    }
    #[test] fn extra_workers_are_limited_to_large_repeat_checks_on_larger_windows_cpus(){
        assert_eq!(worker_count(5224,12,5147,true),4);
        for (rows,cores,known,windows,expected) in [(5224,12,0,true,2),(5224,4,5147,true,2),(5224,12,5147,false,2),(20,12,5147,true,1),(5224,1,5147,true,1)]{assert_eq!(worker_count(rows,cores,known,windows),expected);}
    }
    #[test] fn both_workers_recheck_all_bytes_and_never_reseal_or_modify_files() {
        let (dir, rows) = fixture();
        check_with_workers(dir.path(), &rows, 2).unwrap();
        // Corrupt a file after a successful pass with the SAME length, then try again.
        let file = dir.path().join(rows[91]["path"].as_str().unwrap());
        let before = fs::read(&file).unwrap(); let mut changed = before.clone(); changed[0] ^= 1;
        fs::write(&file, &changed).unwrap();
        assert!(check_with_workers(dir.path(), &rows, 2).is_err());
        assert_eq!(fs::read(&file).unwrap(), changed);
        fs::write(&file, before).unwrap(); check_with_workers(dir.path(), &rows, 2).unwrap();
    }
    #[test] fn missing_files_bad_receipts_and_path_escapes_still_fail() {
        let (dir, rows) = fixture();
        for bad in [json!({"path":"../escape","sha256":"00"}), json!({"path":"shared/missing","sha256":"00"}), json!({"path":"shared/assets/0.bin"}), json!({"sha256":"00"})] {
            let mut changed = rows.clone(); changed[67] = bad;
            assert!(check_with_workers(dir.path(), &changed, 2).is_err());
        }
    }
    #[test] fn workers_inherit_the_original_deadline_and_leave_no_context() {
        let (dir, rows) = fixture();
        { let _budget = Budget::start(std::time::Duration::ZERO);
          assert!(check_with_workers(dir.path(), &rows, 2).unwrap_err().downcast_ref::<crate::readiness::Problem>().is_some()); }
        check_with_workers(dir.path(), &rows, 2).unwrap();
    }
    #[tokio::test] async fn workers_inherit_cancel_and_do_not_report_success() {
        let (dir, rows) = fixture(); let app = crate::Launcher::new(dir.path().join("launcher")).unwrap();
        let task = app.tasks.begin("launch", &json!({"id":"fixture"})).unwrap();
        app.tasks.cancel(&task.id).unwrap();
        tasks::scope(task, async { for workers in [2,4]{assert!(check_with_workers(dir.path(), &rows, workers).is_err());} }).await;
    }
    #[test] #[ignore = "Explicit read-only local benchmark; set SPUDZWARE_BENCH_ROOT and SPUDZWARE_BENCH_RECEIPT"]
    fn benchmark_existing_receipt_read_only() {
        let root = std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_ROOT").expect("root"));
        let receipt = std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_RECEIPT").expect("receipt"));
        let saved: Value = serde_json::from_slice(&crate::security::read_metadata(&receipt).unwrap()).unwrap();
        let rows = saved["files"].as_array().unwrap();
        for workers in [1, 2, 2, 1, 1, 2] {
            let start = Instant::now(); check_with_workers(&root, rows, workers).unwrap();
            println!("BENCH {}", json!({"workers":workers,"files":rows.len(),"verificationMs":start.elapsed().as_millis(),"fullHashes":true,"readOnly":true}));
        }
    }
    #[test] #[ignore = "Explicit read-only benchmark with an in-memory asset proof; never touches accounts or receipts"]
    fn benchmark_cached_assets_read_only(){
        let root=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_ROOT").expect("root"));
        let receipt=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_RECEIPT").expect("receipt"));
        let saved:Value=serde_json::from_slice(&crate::security::read_metadata(&receipt).unwrap()).unwrap();
        let rows=saved["files"].as_array().unwrap();let assets=crate::launch_assets::Assets::memory(&root);
        for mode in ["seed","full","fast","fast","full","fast"]{
            let before=assets.counts();let start=Instant::now();
            check_with_options(&root,rows,2,if mode=="full"{None}else{Some(&assets)}).unwrap();
            let after=assets.counts();println!("ASSETBENCH {}",json!({"mode":mode,"files":rows.len(),"ms":start.elapsed().as_millis(),"reusedAssets":after.0-before.0,"hashedAssets":after.1-before.1,"readOnly":true}));
        }
    }
    #[test] #[ignore = "Read-only existing saved asset proof; creates fresh handles each pass and never writes the proof"]
    fn benchmark_saved_assets_read_only(){
        let root=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_ROOT").expect("root"));
        let receipt=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_RECEIPT").expect("receipt"));
        let saved:Value=serde_json::from_slice(&crate::security::read_metadata(&receipt).unwrap()).unwrap();
        let rows=saved["files"].as_array().unwrap();
        for mode in ["fresh-saved","full","fresh-saved","full","fresh-saved"]{
            let start=Instant::now();let assets=crate::launch_assets::Assets::load(&root);
            let times=check_with_options(&root,rows,2,if mode=="full"{None}else{Some(&assets)}).unwrap();
            let counts=assets.counts();
            println!("SAVEDBENCH {}",json!({"mode":mode,"files":rows.len(),"ms":start.elapsed().as_millis(),"reusedAssets":counts.0,"hashedAssets":counts.1,"assetWorkerMs":times.assets,"runtimeWorkerMs":times.runtime,"readOnly":true}));
        }
    }
    #[test] #[ignore = "Read-only fresh saved-proof comparison, no cache writes or accounts"]
    fn benchmark_saved_parallel_read_only(){
        let root=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_ROOT").expect("root"));
        let receipt=std::path::PathBuf::from(std::env::var_os("SPUDZWARE_BENCH_RECEIPT").expect("receipt"));
        let saved:Value=serde_json::from_slice(&crate::security::read_metadata(&receipt).unwrap()).unwrap();
        let rows=saved["files"].as_array().unwrap();
        for workers in [2,4,4,2,2,4]{
            let start=Instant::now();let assets=crate::launch_assets::Assets::load(&root);
            let times=check_with_options(&root,rows,workers,Some(&assets)).unwrap();let counts=assets.counts();
            println!("PARALLELBENCH {}",json!({"workers":workers,"files":rows.len(),"ms":start.elapsed().as_millis(),"reusedAssets":counts.0,"hashedAssets":counts.1,"assetWorkerMs":times.assets,"runtimeWorkerMs":times.runtime,"readOnly":true}));
        }
    }
    #[test] fn four_workers_preserve_corruption_detection_and_deadline(){
        let (dir,rows)=fixture();check_with_workers(dir.path(),&rows,4).unwrap();
        let file=dir.path().join(rows[20]["path"].as_str().unwrap());fs::write(file,b"changed").unwrap();
        assert!(check_with_workers(dir.path(),&rows,4).is_err());
        let _budget=Budget::start(std::time::Duration::ZERO);
        assert!(check_with_workers(dir.path(),&rows,4).unwrap_err().downcast_ref::<crate::readiness::Problem>().is_some());
    }
}
