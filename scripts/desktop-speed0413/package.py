"""Package verified Windows artifacts without installing, signing or publishing."""
from pathlib import Path
import hashlib,json,shutil,struct,subprocess
root=Path(__file__).resolve().parents[2]
report=root/'Reports/desktop-speed0413'
for name in ['test','verify-test','checksum-test','update-test','mod-test','integrity-test','build']:
 assert json.loads((report/f'{name}.json').read_text())['exitCode']==0,name
for name in ['DOM-TESTS','VISUAL-CHECK','PRESERVED']:
 assert json.loads((report/f'{name}.json').read_text(encoding='utf-8-sig'))['status']=='passed',name
release=root/'Build/desktop-launch-fix/cargo/release'
app=release/'spudzware-launcher.exe'
installer=release/'bundle/nsis/SPUDZWARE launcher_0.4.13_x64-setup.exe'
data=app.read_bytes();offset=struct.unpack_from('<I',data,0x3c)[0]
assert data[:2]==b'MZ' and data[offset:offset+4]==b'PE\0\0'
assert struct.unpack_from('<H',data,offset+4)[0]==0x8664
assert struct.unpack_from('<H',data,offset+24+68)[0]==2
version=json.loads(subprocess.check_output(['powershell','-NoProfile','-Command',
 "(Get-Item -LiteralPath 'D:\\SPUDZWARE\\New\\Build\\desktop-launch-fix\\cargo\\release\\spudzware-launcher.exe').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"],text=True))
assert version['ProductVersion'].startswith('0.4.13')
out=root/'Output/desktop-ready-0.4.13';out.mkdir(exist_ok=True)
def sha(path):
 with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
files=[]
for source,name in [(app,'SPUDZWARE launcher.exe'),(installer,'SPUDZWARE-setup.exe')]:
 dest=out/name
 if dest.exists():assert sha(dest)==sha(source),'Refusing to overwrite an existing delivery'
 else:shutil.copy2(source,dest)
 files.append({'path':str(dest),'sha256':sha(dest),'bytes':dest.stat().st_size})
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
(out/'RELEASE-NOTES.txt').write_text('''A cleaner Minecraft launch panel, with technical logs behind Details. Installed-file checks overlap across at most two workers while retaining full checksum verification, mod checks and Microsoft authorization. No graphics, JVM or RAM settings are changed. Full Play-to-menu timing still depends on the game, mods and PC; 10–15 seconds is a target, not a verified result.''',encoding='utf-8')
(out/'README.txt').write_text('''SPUDZWARE launcher 0.4.13 - Windows

Installer: SPUDZWARE-setup.exe
Standalone app: SPUDZWARE launcher.exe

Prepared for your updater workflow. Nothing is installed, uploaded or published automatically.
The Windows Update Publisher is opened with this build ready to select/sign.
Use Sign chosen build to generate its matching .sig with your existing signing key locally,
then Upload and explicitly Publish when ready. Older setup/signature pairs are preserved.

The launch panel shows one clear status, with logs hidden behind Details.
Checking overlaps at most two file reads/hashes. Every managed file is still verified on Play;
missing/changed files, invalid paths, mod errors, cancellation and deadlines remain enforced.
Microsoft authentication, ownership verification, Java arguments, RAM, renderer, backups,
accounts, instances, mods, worlds, hosting, phone and Quest behavior are preserved.

10-15 seconds is the requested full-launch target, not a measured or guaranteed result.
The read-only benchmark measures only file verification, not game/menu readiness.
For a fair video, use matching game/loader/mods, Java, RAM, graphics and cache conditions,
and time from Play until the Minecraft main menu is usable. Record several runs on each launcher.

Save/quit Minecraft and stop hosted servers normally before updating.
''',encoding='utf-8')
(out/'SIGN WINDOWS UPDATE.cmd').write_text('''@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\\..\\scripts\\Sign-Windows-Update.ps1" -Artifact "%~dp0SPUDZWARE-setup.exe" -Version 0.4.13 -RememberPassword
echo.
pause
endlocal
''',encoding='utf-8')
marker=b'__TAURI_BUNDLE_TYPE_VAR_UNK';assert data.count(marker)==1
record={'version':'0.4.13','files':files,'expectedInstalledSha256':hashlib.sha256(data.replace(marker,b'__TAURI_BUNDLE_TYPE_VAR_NSS',1)).hexdigest(),
 'embeddedVersion':version,'windowsGuiX64':True,'installed':False,'published':False,'updateSignatureGenerated':False,'windowsAuthenticodeSigned':False,'liveBackendChanged':False,'physicalMinecraftCheck':False}
(report/'ARTIFACT.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
