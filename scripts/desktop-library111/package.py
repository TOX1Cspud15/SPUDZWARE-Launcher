"""Verify and deliver the Windows 1.1.1 startup hotfix, preserving older releases."""
from pathlib import Path
import hashlib,json,re,shutil,struct,subprocess,sys

root=Path(__file__).resolve().parents[2]
report=root/'Reports/desktop-library111'
version='1.1.1'
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()

if len(sys.argv)>1 and sys.argv[1]=='checkpoint':
    previous=json.loads((root/'Reports/desktop-library110/SOURCE-CHECKPOINT.json').read_text())
    names=set(previous['source'])|{'src-tauri/src/startup_profile.rs'}
    result={'head':subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip(),'version':version,'source':{name:sha(root/name) for name in sorted(names)}}
    (report/'SOURCE-CHECKPOINT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(f'Frozen {len(names)} production inputs for {version}')
    sys.exit(0)

for mode in ('core-tests','app-tests','hosting-memory-test','profile-tests','profile-helper','profile-fixture','build'):
    assert json.loads((report/(mode+'.json')).read_text())['exitCode']==0,mode
for name in ('UI-TESTS','PUBLIC-UI-CHECKS','HOSTING-CHECKS','RELEASE-NOTES-VISUAL','PROCESS-OWNERSHIP'):
    assert json.loads((report/(name+'.json')).read_text())['status']=='passed',name
for name,count in (('core-tests',217),('app-tests',14),('hosting-memory-test',1)):
    assert re.search(rf'test result: ok\. {count} passed; 0 failed;', (report/(name+'.log')).read_text()),name
frozen=json.loads((report/'SOURCE-CHECKPOINT.json').read_text())
for name,digest in frozen['source'].items():assert sha(root/name)==digest,'Source changed after checks: '+name
for entry in json.loads((report/'PRESERVED.json').read_text(encoding='utf-8-sig')):
    assert sha(entry['path'])==entry['sha256'],entry['path']
config=json.loads((root/'src-tauri/tauri.conf.json').read_text())
prior=json.loads(subprocess.check_output(['git','show',frozen['head']+':src-tauri/tauri.conf.json'],cwd=root))
assert config['version']==version
for key in ('identifier','plugins','app','bundle'):assert config[key]==prior[key],key
assert (root/'Cargo.toml').read_bytes()==subprocess.check_output(['git','show',frozen['head']+':Cargo.toml'],cwd=root)
assert not subprocess.check_output(['git','diff',frozen['head'],'--','native'],cwd=root).strip(),'Phone/Quest source changed'
assert 'Finished `release` profile' in (report/'build.log').read_text()
release=root/'Build/desktop-launch-fix/cargo/release'
app=release/'spudzware-launcher.exe'
setup=release/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0]
assert data[:2]==b'MZ' and data[pe:pe+4]==b'PE\0\0'
assert struct.unpack_from('<H',data,pe+4)[0]==0x8664
assert struct.unpack_from('<H',data,pe+24+68)[0]==2
assert b'__test_available_ram_mb' not in data
metadata=json.loads(subprocess.check_output(['powershell.exe','-NoProfile','-Command',f"@('{app}','{setup}') | ForEach-Object {{ (Get-Item -LiteralPath $_).VersionInfo | Select-Object FileVersion,ProductVersion }} | ConvertTo-Json -Compress"],text=True))
assert all(row['ProductVersion']==version for row in metadata)
javascript='\n'.join(p.read_text(encoding='utf-8') for p in (root/'dist/assets').glob('*.js'))
assert all(term in javascript for term in ('Resume world','Customise Home','World instance','Player connection check','Filter instance group'))
assert 'Enable development override' not in javascript and 'Development release' not in javascript
out=root/f'Output/desktop-ready-{version}';out.mkdir(exist_ok=True)
files=[]
for source,name in ((app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')):
    destination=out/name
    if destination.exists():assert sha(destination)==sha(source),'Never replace a delivered release'
    else:shutil.copy2(source,destination)
    files.append({'path':str(destination),'bytes':destination.stat().st_size,'sha256':sha(destination)})
notes=json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))
assert notes['version']==version
(out/'RELEASE-NOTES.txt').write_text(notes['notes']+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{entry['sha256']}  {Path(entry['path']).name}\n" for entry in files),encoding='utf-8')
(out/'README.txt').write_text('''SPUDZWARE for Windows 1.1.1 - Startup recovery

Install SPUDZWARE-setup.exe (Windows x64, optimised production build).
The original updater trust and application identity are preserved.

Fixes startup when an abandoned SPUDZWARE WebView2 process holds the interface
profile. Recovery checks the exact profile, launcher owner and live process
tree before stopping an abandoned interface. It does not reset browser data,
accounts, instances, worlds, mods or settings, or stop Minecraft/hosting.

Includes Resume last world, Home backgrounds/pins/compact layout, instance
groups/tags, world library and Local Hosting connection checks from 1.1.0.
Normal launch and player access checks remain in place. A server-list response
is not a human player-login test. Quest and phone builds are unchanged.

See the desktop-library111 report for automated and actual Windows UI results.
Upload/publication receipts are recorded separately after successful checks.
The .sig is the matching Tauri updater signature, not Authenticode.
''',encoding='utf-8')
result={'version':version,'channel':'stable','files':files,'embeddedVersions':metadata,'updaterTrustAndIdentityUnchanged':True,'phoneQuestAndPreviousDeliveriesUnchanged':True,'automatedChecksPassed':True,'liveGameplayTested':False,'livePublicHostingTested':False,'installed':False,'uploaded':False,'published':False}
(report/'ARTIFACT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
