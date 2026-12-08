"""Package checked 0.4.16 without installation, signing, upload or publication."""
from pathlib import Path
import hashlib,json,shutil,struct,subprocess
root=Path(__file__).resolve().parents[2]
report=root/'Reports/desktop-speed0416'
version='0.4.16'
for name in ['build','assets-test','window-test','verify-test','test','checksum-test','update-test','assets-bench']:
    assert json.loads((report/(name+'.json')).read_text())['exitCode']==0,name
for name in ['DOM-TESTS','VISUAL-CHECK','RELEASE-NOTES-TESTS','BENCHMARK']:
    assert json.loads((report/(name+'.json')).read_text())['status']=='passed',name
release=json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))
assert release['version']==version
benchmark=json.loads((report/'BENCHMARK.json').read_text())
def sha(file):
    with file.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
for old in json.loads((report/'PRESERVED.json').read_text()):
    assert sha(Path(old['path']))==old['sha256'],'Previously delivered file changed'
base=root/'Build/desktop-launch-fix/cargo/release'
app=base/'spudzware-launcher.exe'
setup=base/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0]
assert data[:2]==b'MZ' and data[pe:pe+4]==b'PE\0\0'
assert struct.unpack_from('<H',data,pe+4)[0]==0x8664
assert struct.unpack_from('<H',data,pe+24+68)[0]==2
embedded=json.loads(subprocess.check_output(['powershell.exe','-NoProfile','-Command',
    f"(Get-Item -LiteralPath '{app}').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"],text=True))
assert embedded['ProductVersion']==version
out=root/f'Output/desktop-ready-{version}';out.mkdir(exist_ok=True)
files=[]
for source,name in [(app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')]:
    target=out/name
    if target.exists():assert sha(target)==sha(source),'Do not overwrite a delivered version'
    else:shutil.copy2(source,target)
    files.append({'path':str(target),'sha256':sha(target),'bytes':target.stat().st_size})
(out/'RELEASE-NOTES.txt').write_text(release['notes']+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
(out/'README.txt').write_text(f'''SPUDZWARE launcher 0.4.16 - Windows

SPUDZWARE-setup.exe: installer
SPUDZWARE launcher.exe: standalone app

This update reduces repeated runtime checks by holding verified asset folders
open during validation and reusing unchanged verified sounds/textures. Initial
asset hashes use one protected read handle. Unsupported/changed files get full
verification, and detailed checks/Repair still fully hash managed files.

The panel says Minecraft started when the tracked game's render window appears.
The user confirmed this behavior in 0.4.15. Loading can continue inside the game.

33 selected native checks, 19 component flows and two-size visual checks passed.
Same-receipt warm full file checks: median {benchmark['fullMedianMs']}ms.
Warm optimized checks: median {benchmark['fastMedianMs']}ms.
The initial in-memory asset seed checked all 5224 files in 2037ms.
These are FILE-CHECK timings, not a full Play-to-menu benchmark.
The user reported a 26-second launch in 0.4.15. A 10-15-second full launch in
0.4.16 has not been established. Java/game arguments and RAM settings, graphics,
authentication, mods, worlds and other platform builds are preserved.
The separate Java class-cache experiment was not added to the game.

The publisher is prepared separately. Sign this exact setup, then upload and
explicitly publish when ready. An older .sig does not match the new setup.
Opening the publisher does not upload, publish or install an update.
Save/quit Minecraft and stop hosted servers normally before installing updates.
''',encoding='utf-8')
marker=b'__TAURI_BUNDLE_TYPE_VAR_UNK';assert data.count(marker)==1
record={'version':version,'files':files,'embeddedVersion':embedded,'windowsGuiX64':True,
        'expectedInstalledSha256':hashlib.sha256(data.replace(marker,b'__TAURI_BUNDLE_TYPE_VAR_NSS',1)).hexdigest(),
        'installed':False,'published':False,'updateSignatureGenerated':False,'liveBackendChanged':False,
        'fullPlayToMenuMeasured':False,'previousDeliveriesPreserved':True,'benchmark':benchmark}
(report/'ARTIFACT.json').write_text(json.dumps(record,indent=2))
print(json.dumps(record,indent=2))
