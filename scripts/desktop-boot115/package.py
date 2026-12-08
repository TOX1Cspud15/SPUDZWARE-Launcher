"""Package the UI-only logo correction without replacing the delivered1.1.4."""
from pathlib import Path
import hashlib,json,shutil,struct,sys
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-boot115';version='1.1.5'
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def read(name):return json.loads((report/name).read_text(encoding='utf-8-sig'))
names=['package.json','package-lock.json','Cargo.toml','Cargo.lock']
for folder in ('src','crates','src-tauri','public'):
    names.extend(p.relative_to(root).as_posix() for p in (root/folder).rglob('*') if p.is_file() and not any(part in ('target','node_modules') for part in p.relative_to(root/folder).parts))
if len(sys.argv)>1 and sys.argv[1]=='checkpoint':
    values={name:sha(root/name) for name in sorted(set(names))};(report/'SOURCE-CHECKPOINT.json').write_text(json.dumps(values,indent=2),encoding='utf-8');print('Frozen inputs:',len(values));sys.exit(0)
assert read('build.json')['exitCode']==0
assert read('BOOT-UI.json')['status']=='passed'
for name,digest in read('SOURCE-CHECKPOINT.json').items():assert sha(root/name)==digest,name
for manifest in (report/'PRESERVED.json',root/'Reports/desktop-modpacks114/PRESERVED.json'):
    for name,digest in json.loads(manifest.read_text()).items():assert sha(root/name)==digest,'Preserved file changed: '+name
config=json.loads((root/'src-tauri/tauri.conf.json').read_text());old=json.loads((report/'before/src-tauri/tauri.conf.json').read_text());old['version']=version;assert old==config
for name in ('package.json','package-lock.json','src/lib/release-notes.json'):assert json.loads((root/name).read_text(encoding='utf-8'))['version']==version
old=json.loads((report/'before/package-lock.json').read_text());old['version']=version;old['packages']['']['version']=version;assert old==json.loads((root/'package-lock.json').read_text())
old=(report/'before/Cargo.lock').read_text()
for name in ('launcher-core','spudzware-launcher'):old=old.replace(f'name = "{name}"\nversion = "1.1.4"',f'name = "{name}"\nversion = "{version}"')
assert (root/'Cargo.lock').read_text()==old
for name in ('src-tauri/Cargo.toml','crates/launcher-core/Cargo.toml'):assert (root/name).read_text()==(report/'before'/name).read_text().replace('version = "1.1.4"',f'version = "{version}"')
assert 'Finished `release` profile' in (report/'build.log').read_text(encoding='utf-8')
release=root/'Build/desktop-launch-fix/cargo/release';app=release/'spudzware-launcher.exe';setup=release/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0];assert data[:2]==b'MZ' and struct.unpack_from('<H',data,pe+4)[0]==0x8664 and struct.unpack_from('<H',data,pe+24+68)[0]==2
css='\n'.join(p.read_text(encoding='utf-8') for p in (root/'dist/assets').glob('*.css'));assert 'mix-blend-mode:screen' in css and 'scale(1.6875)' in css
out=root/f'Output/desktop-ready-{version}';out.mkdir(exist_ok=True);files=[]
for source,name in ((app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')):
    target=out/name
    if target.exists():assert sha(target)==sha(source),'Preserve already delivered bytes'
    else:shutil.copy2(source,target)
    files.append({'path':str(target),'bytes':target.stat().st_size,'sha256':sha(target)})
notes=json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))['notes'];(out/'RELEASE-NOTES.txt').write_text(notes+'\n',encoding='utf-8')
(out/'README.txt').write_text('SPUDZWARE Windows1.1.5\n\nStartup logo correction: original290px/205px responsive logo size and32px/16px spacing, transparent surround, theme-coloured animation. No startup waiting or game/renderer/launch/shutdown code changes from1.1.4.\n\nLocal signed candidate only; no install, upload or publication.\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files),encoding='utf-8')
result={'status':'ready','version':version,'files':files,'logoLayoutChecked':True,'gameAndShutdownCodeUnchanged':True,'installed':False,'uploaded':False,'published':False,'priorTests':'1.1.4 five native close/reopen checks and243 core/desktop tests; not rerun for this styling-only correction'}
(report/'DELIVERY.json').write_text(json.dumps(result,indent=2),encoding='utf-8');print(json.dumps(result))
