from pathlib import Path
import hashlib,json,shutil,struct,subprocess
root=Path(__file__).resolve().parents[2]
report=root/'Reports/desktop-ready0412'
for name in ['test','update-test','build']:
 assert json.loads((report/f'{name}.json').read_text())['exitCode']==0
for name in ['DOM-TESTS','PUBLISHER-PRIVACY']:
 assert json.loads((report/f'{name}.json').read_text(encoding='utf-8-sig'))['status']=='passed'
release=root/'Build/desktop-launch-fix/cargo/release'
app=release/'spudzware-launcher.exe'
installer=release/'bundle/nsis/SPUDZWARE launcher_0.4.12_x64-setup.exe'
data=app.read_bytes();offset=struct.unpack_from('<I',data,0x3c)[0]
assert data[:2]==b'MZ' and data[offset:offset+4]==b'PE\0\0'
assert struct.unpack_from('<H',data,offset+4)[0]==0x8664
assert struct.unpack_from('<H',data,offset+24+68)[0]==2
version=json.loads(subprocess.check_output(['powershell','-NoProfile','-Command',
 "(Get-Item -LiteralPath 'D:\\SPUDZWARE\\New\\Build\\desktop-launch-fix\\cargo\\release\\spudzware-launcher.exe').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"],text=True))
assert version['ProductVersion'].startswith('0.4.12')
out=root/'Output/desktop-ready-0.4.12';out.mkdir(exist_ok=True)
def sha(path):
 with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
files=[]
for source,name in [(app,'SPUDZWARE launcher.exe'),(installer,'SPUDZWARE-setup.exe')]:
 dest=out/name
 if dest.exists():assert sha(dest)==sha(source),'Refusing to overwrite an existing delivery'
 else:shutil.copy2(source,dest)
 files.append({'path':str(dest),'sha256':sha(dest),'bytes':dest.stat().st_size})
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
(out/'README.txt').write_text('''SPUDZWARE launcher 0.4.12 - Windows

SPUDZWARE-setup.exe is the installer. SPUDZWARE launcher.exe is the standalone app.
Prepared for your existing updater workflow; nothing was installed, signed or published automatically.
Save/quit games and stop hosted servers normally before installing. Existing user data stays in place.

- Home reads saved installation status instead of repeatedly hashing every managed game file.
- Normal Play still checks files, Java, mods and the Microsoft account before starting the game.
- Preparation shows actual steps, then stays open with real current-launch loading messages.
- Stable updates are required at startup before new Play; Beta is opt-in and can be optional or required.
- Dev is retired; existing Dev preferences return to Stable without resetting other settings.
- Required updates cannot be dismissed to bypass Play. Signature, hash and signed-version checks remain.
- Running games are never killed for updates; hosting only stops after explicit confirmation.
- An unavailable update server has a bounded error; it does not erase a known required update in this session.

Publisher: ..\\SPUDZWARE-Windows-Update-Publisher\\OPEN SPUDZWARE WINDOWS PUBLISHER.vbs
Choose Sign chosen build to generate the matching .sig with your ORIGINAL key/password locally.
Then Upload, then separately confirm Publish. Stable is always Required; Beta has an optional Required checkbox.
Remember credentials uses Windows DPAPI CurrentUser outside the source/output packages.
The private key remains at its existing file location; neither passwords nor publisher tokens are included here.

Local checks/build pass; the completed 0.4.12 installation and actual Minecraft timing need your PC check.
Phone, Quest, game graphics/handoff, production services and all existing delivery artifacts are unchanged.
''',encoding='utf-8')
(out/'SIGN WINDOWS UPDATE.cmd').write_text('''@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\\..\\scripts\\Sign-Windows-Update.ps1" -Artifact "%~dp0SPUDZWARE-setup.exe" -Version 0.4.12 -RememberPassword
echo.
pause
endlocal
''',encoding='utf-8')
marker=b'__TAURI_BUNDLE_TYPE_VAR_UNK';assert data.count(marker)==1
record={'version':'0.4.12','files':files,'expectedInstalledSha256':hashlib.sha256(data.replace(marker,b'__TAURI_BUNDLE_TYPE_VAR_NSS',1)).hexdigest(),
 'embeddedVersion':version,'windowsGuiX64':True,'installed':False,'published':False,'updateSignatureGenerated':False,'windowsAuthenticodeSigned':False,'liveBackendChanged':False,'physicalMinecraftCheck':False}
(report/'ARTIFACT.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
