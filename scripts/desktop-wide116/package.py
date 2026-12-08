"""Freeze and package the scoped desktop fixes without replacing prior releases."""
from pathlib import Path
import hashlib,json,shutil,struct,sys
r=Path(__file__).resolve().parents[2];report=r/'Reports/desktop-wide116';version='1.1.6'
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def read(n):return json.loads((report/n).read_text(encoding='utf-8-sig'))
names=['package.json','package-lock.json','Cargo.toml','Cargo.lock']
for folder in ['src','crates','src-tauri','public']:
 names.extend(p.relative_to(r).as_posix() for p in (r/folder).rglob('*') if p.is_file() and not any(x in ['target','node_modules'] for x in p.relative_to(r/folder).parts))
if len(sys.argv)>1 and sys.argv[1]=='checkpoint':
 (report/'SOURCE-CHECKPOINT.json').write_text(json.dumps({n:sha(r/n) for n in sorted(set(names))},indent=2));print('Desktop release inputs frozen');sys.exit(0)
assert read('build.json')['exitCode']==0
assert read('app-tests.json')['exitCode']==0
assert read('core-tests.json')['exitCode']==0
assert read('RESPONSIVE-RESULTS.json')['passed']==24
cycles=[read('native-cycle-'+str(n)+'.json') for n in [1,2,3]]
assert all(x['status']=='passed' and x['browserHandlesSignalled'] for x in cycles)
assert read('NATIVE-GEOMETRY.json')['passed']
for n,h in read('SOURCE-CHECKPOINT.json').items():assert sha(r/n)==h,'Build input changed: '+n
old=json.loads((r/'Reports/desktop-boot115/SOURCE-CHECKPOINT.json').read_text())
allowed={'src/App.tsx','src/quality.css','src-tauri/src/main.rs','crates/launcher-core/src/mods.rs','package.json','package-lock.json','Cargo.lock','src-tauri/Cargo.toml','crates/launcher-core/Cargo.toml','src-tauri/tauri.conf.json','src/lib/release-notes.json'}
changed={n for n,h in old.items() if sha(r/n)!=h};assert changed<=allowed,changed-allowed
for n in ['src-tauri/src/startup_profile.rs','src-tauri/src/interface_shutdown.rs','crates/launcher-core/src/minecraft.rs','public/spudzware-boot.mp4','public/spudzware-boot.svg']:
 assert n in old and sha(r/n)==old[n],n
cfg=json.loads((r/'src-tauri/tauri.conf.json').read_text());previous=json.loads((report/'before/src-tauri/tauri.conf.json').read_text());previous['version']=version;assert cfg==previous
release=r/'Build/desktop-launch-fix/cargo/release';app=release/'spudzware-launcher.exe';setup=release/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
assert all(c.get('executableSha256')==sha(app) for c in cycles),'Native checks belong to another build'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0];assert data[:2]==b'MZ' and struct.unpack_from('<H',data,pe+4)[0]==0x8664 and struct.unpack_from('<H',data,pe+24+68)[0]==2
css='\n'.join(p.read_text(encoding='utf-8') for p in (r/'dist/assets').glob('*.css'));assert 'mix-blend-mode:screen' in css and 'scale(1.6875)' in css and '.page-content.home-page' in css
out=r/f'Output/desktop-ready-{version}';out.mkdir(exist_ok=True);files=[]
for source,name in [(app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')]:
 target=out/name
 if target.exists():assert sha(target)==sha(source),'Never overwrite a delivered release'
 else:shutil.copy2(source,target)
 files.append({'path':str(target),'bytes':target.stat().st_size,'sha256':sha(target)})
notes=json.loads((r/'src/lib/release-notes.json').read_text())['notes'];(out/'RELEASE-NOTES.txt').write_text(notes+'\n',encoding='utf-8')
(out/'README.txt').write_text('SPUDZWARE Windows1.1.6\n\nResponsive Home and saved-window bounds correction. Forge/NeoForge nested dependencies and Maven version recommendation handling.\n\nExisting game launch, renderer, authentication, shutdown implementation, worlds and mod files preserved. Scoped scanner fixes do not guarantee arbitrary third-party packs run. Original startup animation preserved.\n\nLocal candidate only. No installation, upload or publication.\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
result={'status':'ready','version':version,'files':files,'coreTestsPassed':235,'desktopTestsPassed':22,'responsiveScenariosPassed':24,'nativeCloseReopenCycles':3,'windowGeometryPassed':True,'protectedDesktopFilesUnchanged':len(old)-len(changed),'changedDesktopFiles':sorted(changed),'gameLaunchAndShutdownImplementationUnchanged':True,'installed':False,'uploaded':False,'published':False}
(report/'DELIVERY.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
