"""Gate and package the local Windows candidate. Never install/upload/publish."""
from pathlib import Path
import hashlib,json,struct,shutil,sys
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-modpacks114';version='1.1.4'
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def read(name):return json.loads((report/name).read_text(encoding='utf-8-sig'))
names=['package.json','package-lock.json','Cargo.toml','Cargo.lock']
for folder in ('src','crates','src-tauri','public'):
    names.extend(p.relative_to(root).as_posix() for p in (root/folder).rglob('*') if p.is_file() and not any(part in ('target','node_modules') for part in p.relative_to(root/folder).parts))
if len(sys.argv)>1 and sys.argv[1]=='checkpoint':
    frozen={name:sha(root/name) for name in sorted(set(names))};(report/'SOURCE-CHECKPOINT.json').write_text(json.dumps(frozen,indent=2),encoding='utf-8');print('Frozen production inputs:',len(frozen));sys.exit(0)
for mode in ('build','core-tests','app-tests','profile-tests'):
    assert read(mode+'.json')['exitCode']==0,mode
for name in ('MODPACK-UI.json','BOOT-UI.json','REVIEW-REGRESSION.json','browse-regression/UI-TESTS.json','NATIVE-REOPEN.json'):
    assert read(name)['status']=='passed',name
assert len(read('NATIVE-REOPEN.json')['cycles'])>=5
for name,digest in read('SOURCE-CHECKPOINT.json').items():assert sha(root/name)==digest,'Source changed: '+name
for name,digest in read('PRESERVED.json').items():assert sha(root/name)==digest,'Preserved file changed: '+name
config=json.loads((root/'src-tauri/tauri.conf.json').read_text());previous=json.loads((report/'before/src-tauri/tauri.conf.json').read_text());previous['version']=version;assert previous==config
for name in ('package.json','package-lock.json','src/lib/release-notes.json'):assert json.loads((root/name).read_text(encoding='utf-8'))['version']==version
lock=json.loads((root/'package-lock.json').read_text());previous=json.loads((report/'before/package-lock.json').read_text());previous['version']=version;previous['packages']['']['version']=version;assert lock==previous
previous=(report/'before/Cargo.lock').read_text()
for name in ('launcher-core','spudzware-launcher'):previous=previous.replace(f'name = "{name}"\nversion = "1.1.3"',f'name = "{name}"\nversion = "{version}"')
assert (root/'Cargo.lock').read_text()==previous,'Dependencies changed'
for name in ('crates/launcher-core/Cargo.toml','src-tauri/Cargo.toml'):assert (root/name).read_text()==(report/'before'/name).read_text().replace('version = "1.1.3"',f'version = "{version}"')
assert sha(root/'public/spudzware-boot.mp4')==sha(Path('C:/Users/dmcgu/Downloads/spudzware_boot.mp4')),'User boot clip differs'
assert 'Finished `release` profile' in (report/'build.log').read_text(encoding='utf-8')
release=root/'Build/desktop-launch-fix/cargo/release'
app=release/'spudzware-launcher.exe';setup=release/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0]
assert data[:2]==b'MZ' and data[pe:pe+4]==b'PE\0\0' and struct.unpack_from('<H',data,pe+4)[0]==0x8664
assert struct.unpack_from('<H',data,pe+24+68)[0]==2 and b'__test_available_ram_mb' not in data
bundle='\n'.join(p.read_text(encoding='utf-8') for p in (root/'dist/assets').glob('*.js'))
assert all(x in bundle for x in ('Install modpack','pack_begin','pack_resume','spudzware-boot.mp4','Minecraft started'))
assert 'Enable development override' not in bundle
out=root/f'Output/desktop-ready-{version}';out.mkdir(exist_ok=True);files=[]
for source,name in ((app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')):
    target=out/name
    if target.exists():assert sha(target)==sha(source),'Never replace delivered bytes'
    else:shutil.copy2(source,target)
    files.append({'path':str(target),'bytes':target.stat().st_size,'sha256':sha(target)})
notes=json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))['notes']
(out/'RELEASE-NOTES.txt').write_text(notes+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files),encoding='utf-8')
(out/'README.txt').write_text('SPUDZWARE Windows '+version+'\n\n'+notes+'\n\nLocal candidate: not installed, uploaded or published.\nRecognised packs create a separate instance with the archive’s exact game/loader requirements. Metadata-free ZIPs still need explicit choices.\nWindows close/reopen checks cover this PC; they do not guarantee every Windows installation. No Minecraft or hosted server was started during native checks.\nUse the prepared Windows Update Publisher for signing verification, then separate Upload and Publish actions.\n',encoding='utf-8')
result={'status':'ready','version':version,'files':files,'nativeReopenCycles':len(read('NATIVE-REOPEN.json')['cycles']),'installed':False,'uploaded':False,'published':False}
(report/'DELIVERY.json').write_text(json.dumps(result,indent=2),encoding='utf-8');print(json.dumps(result))
