"""Single-worker local checks/build, using the existing Windows toolchain/cache."""
from pathlib import Path
import json, os, shutil, subprocess, sys, time

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-ready0412'
report.mkdir(exist_ok=True)
mode = sys.argv[1]
assert mode in ('test', 'update-test', 'mod-test', 'integrity-test', 'real-mod-test', 'build')
base = Path(r'D:\SPUDZWARE\TOOLS\desktop-rust')
msvc = base / 'msvc/VC/Tools/MSVC/14.44.35207'
sdk = base / 'sdk/microsoft.windows.sdk.cpp/c'
sdk_lib = base / 'sdk/microsoft.windows.sdk.cpp.x64/c'
env = os.environ.copy()
env['PATH'] = os.pathsep.join(map(str, [base/'rust/bin', msvc/'bin/Hostx64/x64', sdk/'bin/10.0.26100.0/x64'])) + os.pathsep + env['PATH']
env['CARGO_HOME'] = str(base/'cargo-cache')
env['CARGO_TARGET_DIR'] = str(root/'Build/desktop-launch-fix/cargo')
env['CARGO_BUILD_JOBS'] = '1'
env['CARGO_NET_OFFLINE'] = 'true'
env['INCLUDE'] = ';'.join(map(str, [msvc/'include', sdk/'Include/10.0.26100.0/ucrt', sdk/'Include/10.0.26100.0/shared', sdk/'Include/10.0.26100.0/um']))
env['LIB'] = ';'.join(map(str, [msvc/'lib/x64', msvc/'lib/onecore/x64', sdk_lib/'ucrt/x64', sdk_lib/'um/x64']))
cargo = str(base/'rust/bin/cargo.exe')
commands = {
 'test': [cargo,'test','--offline','-p','launcher-core','--lib','readiness::','--jobs','1'],
 'update-test': [cargo,'test','--offline','-p','launcher-core','--lib','launcher_update::','--jobs','1'],
 'mod-test': [cargo,'test','--offline','-p','launcher-core','--lib','mods::','--jobs','1'],
 'integrity-test': [cargo,'test','--offline','-p','launcher-core','--lib','mod_integrity::','--jobs','1'],
 'real-mod-test': [cargo,'test','--offline','-p','launcher-core','--test','pack_workflow','real_uploaded_jar_in_disposable_instance','--jobs','1','--','--ignored','--nocapture'],
 'build': ['node','node_modules/@tauri-apps/cli/tauri.js','build','--bundles','nsis','--no-sign'],
}
command=commands[mode]
env['SPUDZWARE_TEST_JAVA']=str(Path(r'D:\SPUDZWARE\TOOLS\jdk21\bin\java.exe'))
if mode=='real-mod-test':
    env['SPUDZWARE_MOD_PROBE']=str(Path.home()/'Downloads/RealWorldMC-1.0.3-mc1.21.1.jar')
    env['SPUDZWARE_MOD_LIVE_METADATA']='1'

assert shutil.disk_usage(root).free > 3 * 1024**3, 'Insufficient space for a safe build'
start = time.monotonic()
reason = None
with (report/(mode+'.log')).open('w', encoding='utf-8') as log:
    process = subprocess.Popen(command, cwd=root, env=env, stdout=log, stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW)
    (report/(mode+'-process.json')).write_text(json.dumps({'pid':process.pid, 'command':command, 'jobs':1}), encoding='utf-8')
    while process.poll() is None:
        if shutil.disk_usage(root).free < 768*1024**2:
            reason = 'Free disk space fell below 768 MiB; stopping only this owned build tree'
            subprocess.run(['taskkill', '/PID', str(process.pid), '/T', '/F'], capture_output=True)
            break
        time.sleep(3)
    code = process.wait()
result = {'exitCode': code, 'elapsedSeconds': round(time.monotonic()-start,1), 'stopReason': reason, 'jobs':1, 'installed':False}
(report/(mode+'.json')).write_text(json.dumps(result, indent=2), encoding='utf-8')
print(json.dumps(result))
sys.exit(code or int(reason is not None))
