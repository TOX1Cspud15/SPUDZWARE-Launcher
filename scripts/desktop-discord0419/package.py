from pathlib import Path
import hashlib,json,shutil,struct,subprocess
R=Path(__file__).resolve().parents[2];D=R/'Reports/desktop-discord0419';version='0.4.19'
for name in ['discord-test','build']:assert json.loads((D/(name+'.json')).read_text())['exitCode']==0,name
assert json.loads((D/'SETTINGS-TEST.json').read_text())['status']=='passed'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
for previous in json.loads((D/'PRESERVED.json').read_text()):assert sha(previous['file'])==previous['sha256']
base=R/'Build/desktop-launch-fix/cargo/release';app=base/'spudzware-launcher.exe';setup=base/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0];assert data[:2]==b'MZ' and data[pe:pe+4]==b'PE\0\0' and struct.unpack_from('<H',data,pe+4)[0]==0x8664
embedded=json.loads(subprocess.check_output(['powershell.exe','-NoProfile','-Command',f"(Get-Item -LiteralPath '{app}').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"],text=True));assert embedded['ProductVersion']==version
out=R/f'Output/desktop-ready-{version}';out.mkdir(exist_ok=True);files=[]
for source,name in [(app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')]:
 dest=out/name
 if dest.exists():assert sha(dest)==sha(source),'Never overwrite a different delivered version'
 else:shutil.copy2(source,dest)
 files.append(dict(path=str(dest),sha256=sha(dest),bytes=dest.stat().st_size))
notes=json.loads((R/'src/lib/release-notes.json').read_text(encoding='utf-8'));assert notes['version']==version
(out/'RELEASE-NOTES.txt').write_text(notes['notes']+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
(out/'README.txt').write_text('''SPUDZWARE Windows 0.4.19

Adds optional Playing SPUDZWARE PC presence through the signed-in desktop Discord app.
Settings > Privacy > Show SPUDZWARE on Discord can turn it off.
Only platform and launcher/game state are sent; no account, world or server names.
Discord startup/reconnection run independently from Minecraft preparation and the UI.
Existing launch performance improvements and game settings are preserved.

Sign THIS exact installer, upload privately, then explicitly publish in the publisher.
An older .sig does not match these bytes. No update was installed or published.
Real Discord profile visibility needs the signed-in desktop client and a physical check.
''',encoding='utf-8')
record=dict(version=version,files=files,embeddedVersion=embedded,installed=False,published=False,liveBackendChanged=False,discordPhysicalProfileConfirmed=False,previousDeliveriesPreserved=True)
(D/'ARTIFACT.json').write_text(json.dumps(record,indent=2));print(json.dumps(record,indent=2))
