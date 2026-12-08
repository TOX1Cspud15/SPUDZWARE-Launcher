"""One-worker Windows hotfix build and bounded native profile-recovery checks."""
from pathlib import Path
import json, os, shutil, subprocess, sys, time

root = Path('D:/SPUDZWARE/New')
report = root/('Reports/serverpc-launcher-releases/windows' if '--release-catalog' in sys.argv else 'Reports/desktop-java119' if '--java-fallback' in sys.argv else 'Reports/cross-platform115/pc')
report.mkdir(parents=True,exist_ok=True)
work = root/'Build/desktop-modpacks114'
work.mkdir(exist_ok=True)
mode = sys.argv[1]
base = Path(r'D:\SPUDZWARE\TOOLS\desktop-rust')
msvc = base/'msvc/VC/Tools/MSVC/14.44.35207'
sdk = base/'sdk/microsoft.windows.sdk.cpp/c'
sdk_lib = base/'sdk/microsoft.windows.sdk.cpp.x64/c'
env = os.environ.copy()
env['PATH'] = os.pathsep.join(map(str,[base/'rust/bin',msvc/'bin/Hostx64/x64',sdk/'bin/10.0.26100.0/x64']))+os.pathsep+env['PATH']
env['CARGO_HOME']=str(base/'cargo-cache')
env['CARGO_TARGET_DIR']=r'C:\Users\dmcgu\AppData\Local\Temp\spudzware-windows-1.1.13-cargo'
if mode=='build':
    cached=Path(r'C:\Users\dmcgu\AppData\Local\Temp\spudzware-windows-1.1.13-cargo')
    assert cached.is_dir()
    env['CARGO_TARGET_DIR']=str(cached)
env['CARGO_BUILD_JOBS']='1'
env['CARGO_NET_OFFLINE']='true'
env['INCLUDE']=';'.join(map(str,[msvc/'include',sdk/'Include/10.0.26100.0/ucrt',sdk/'Include/10.0.26100.0/shared',sdk/'Include/10.0.26100.0/um']))
env['LIB']=';'.join(map(str,[msvc/'lib/x64',msvc/'lib/onecore/x64',sdk_lib/'ucrt/x64',sdk_lib/'um/x64']))
env['SPUDZWARE_TEST_JAVA']=str(Path(r'D:\SPUDZWARE\TOOLS\jdk21\bin\java.exe'))
env['SPUDZWARE_DEVELOPMENT_BUILD']='false'
env['CARGO_PROFILE_RELEASE_DEBUG_ASSERTIONS']='false'
env['SPUDZWARE_MICROSOFT_CLIENT_ID']='bc47c2df-bfa1-4ae4-8968-51e5a424ac21'
env['SPUDZWARE_MICROSOFT_AUTHORITY']='consumers'
env['NODE_ENV']='production'
env['SPUDZWARE_PROCESS_FIXTURE']=str(work/'process-fixture.exe')
cargo=str(base/'rust/bin/cargo.exe')
rustc=str(base/'rust/bin/rustc.exe')
commands={
 'file-open-tests':[rustc,'--edition=2021','--test',str(root/'src-tauri/src/pack_open.rs'),'-o',str(work/'file-open-tests.exe')],
 'spw-tests':[cargo,'test','--release','--offline','--locked','-p','launcher-core','--test','pack_workflow','--jobs','1','--','--test-threads=1'],
 'core-tests':[cargo,'test','--release','--offline','--locked','-p','launcher-core','--lib','--jobs','1','--','--test-threads=1'],
 'app-tests':[cargo,'test','--release','--offline','--locked','-p','spudzware-launcher','--bin','spudzware-launcher','--jobs','1','--','--test-threads=1'],
 'hosting-memory-test':[cargo,'test','--release','--offline','--locked','-p','launcher-core','--test','local_host','available_memory_refusal_reports_the_real_prestart_requirement','--jobs','1'],
 'build':['node','node_modules/@tauri-apps/cli/tauri.js','build','--bundles','nsis','--no-sign','--','--locked'],
 'focused-tests':[cargo,'test','--release','--offline','--locked','-p','launcher-core','--lib','packs::tests','--jobs','1','--','--test-threads=1'],
 'ui-build':['node','--max-old-space-size=512','node_modules/typescript/bin/tsc','-b'],
 'profile-tests':[rustc,'--edition=2021','--test',str(root/'src-tauri/src/startup_profile.rs'),'-o',str(work/'profile-tests.exe')],
 'profile-helper':[rustc,'--edition=2021',str(work/'recover-profile.rs'),'-o',str(work/'recover-profile.exe')],
 'profile-fixture':[rustc,'--edition=2021',str(root/'tests/profile_process_fixture.rs'),'-o',str(work/'process-fixture.exe')],
}
if mode=='profile-helper':
    module=root/'src-tauri/src/startup_profile.rs'
    (work/'recover-profile.rs').write_text('#[path = r"'+str(module)+'"]\nmod startup_profile;\nfn main(){let profile=startup_profile::default_profile("net.spudzware.launcher").expect("profile");let start=std::time::Instant::now();match startup_profile::recover(&profile){Ok(result)=>println!("stopped={:?} active_owner={} elapsed_ms={}",result.stopped,result.active_owner,start.elapsed().as_millis()),Err(error)=>{eprintln!("{error}");std::process::exit(1);}}}\n',encoding='utf-8')
assert mode in commands
if mode in ('core-tests','focused-tests','app-tests','hosting-memory-test','spw-tests'):
    # Bound compiler memory for tests only. The delivered release keeps its
    # existing thin-LTO / single-codegen-unit optimization policy.
    commands[mode][1:1]=['--config','profile.release.package.launcher-core.codegen-units=8']
if mode == 'build' and '--release-catalog-low-memory' in sys.argv:
    commands[mode] += ['--config', 'profile.release.package.launcher-core.codegen-units=8',
                       '--config', 'profile.release.package.spudzware-launcher.codegen-units=8',
                       '--config', 'profile.release.package.spudzware-launcher.opt-level=2']
assert shutil.disk_usage(root).free>3*1024**3
start=time.monotonic()
reason=None
if (report/(mode+'.json')).exists():
    suffix=str(time.time_ns())
    for ext in ('json','log'):
        old=report/(mode+'.'+ext)
        if old.exists():shutil.copy2(old,report/(mode+'-attempt-'+suffix+'.'+ext))
with (report/(mode+'.log')).open('w',encoding='utf-8') as log:
    process=subprocess.Popen(commands[mode],cwd=root,env=env,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    (report/(mode+'-process.json')).write_text(json.dumps({'pid':process.pid,'command':commands[mode],'jobs':1}),encoding='utf-8')
    while process.poll() is None:
        if min(shutil.disk_usage(root).free,shutil.disk_usage(env['CARGO_TARGET_DIR']).free)<768*1024**2:
            reason='Low storage: stopped this owned build only'
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True)
            break
        time.sleep(1)
    code=process.wait()
    if code==0 and mode in ('profile-tests','file-open-tests'):
        code=subprocess.run([str(work/('file-open-tests.exe' if mode=='file-open-tests' else 'profile-tests.exe')),'--test-threads=1'],cwd=root,env=env,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW).returncode
result={'exitCode':code,'elapsedSeconds':round(time.monotonic()-start,1),'stopReason':reason,'jobs':1,'installed':False}
(report/(mode+'.json')).write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result))
sys.exit(code or int(reason is not None))


