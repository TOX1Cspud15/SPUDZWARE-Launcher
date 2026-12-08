from pathlib import Path
import hashlib,json
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-modpacks114'
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
files=['crates/launcher-core/src/minecraft.rs','crates/launcher-core/src/launch.rs','crates/launcher-core/src/pack_workflow.rs','crates/launcher-core/src/pack_jobs.rs','crates/launcher-core/src/loaders.rs','crates/launcher-core/src/provider.rs','src-tauri/src/updater.rs',
       'Output/desktop-ready-1.1.3/SPUDZWARE-setup.exe','Output/desktop-ready-1.1.3/SPUDZWARE-setup.exe.sig','Output/Mobile-4043/SPUDZWARE Launcher Mobile.apk','Output/Meta-4113/SPUDZWARE Launcher Meta.apk']
files=[p for p in files if (root/p).is_file()]
for folder in ('native','serverpc/updater'):
    files.extend(p.relative_to(root).as_posix() for p in (root/folder).rglob('*') if p.is_file() and not any(part in ('build','.gradle','node_modules') for part in p.relative_to(root/folder).parts))
target=report/'PRESERVED.json'
if target.exists():
    previous=json.loads(target.read_text());assert all(sha(root/p)==v for p,v in previous.items());print('Preservation checks passed:',len(previous))
else:
    values={p:sha(root/p) for p in sorted(set(files))};target.write_text(json.dumps(values,indent=2),encoding='utf-8');print('Recorded unchanged launch/runtime/updater/native files and prior deliveries:',len(values))
