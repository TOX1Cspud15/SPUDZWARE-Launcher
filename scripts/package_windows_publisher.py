"""Refresh the public publisher tool; credentials are never read or copied."""
from pathlib import Path
import hashlib, json, shutil, zipfile

root=Path(__file__).resolve().parents[1]
version=json.loads((root/'package.json').read_text())['version']
out=root/'Output/SPUDZWARE-Windows-Update-Publisher'
out.mkdir(exist_ok=True)
names=[
 'serverpc/updater/update-center.mjs','serverpc/updater/release-policy.mjs',
 'serverpc/updater/publisher/SPUDZWARE-Release-Manager.ps1',
 'serverpc/updater/publisher/Publisher-Preferences.ps1',
 'serverpc/updater/publisher/Publisher-FileHash.ps1',
 'serverpc/updater/publisher/Publisher-Http.ps1',
 'serverpc/updater/publisher/Open-SPUDZWARE-Windows-Publisher.vbs',
 'serverpc/updater/publisher/Run-SPUDZWARE-Release-Manager.bat',
 'scripts/prepare_launcher_release.mjs','scripts/verify_windows_update.mjs',
 'scripts/Sign-Windows-Update.ps1','scripts/set_release_version.mjs','src-tauri/tauri.conf.json',
 'serverpc/updater/inspect_live_updater.py',
]
for name in names:
 dest=out/name;dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(root/name,dest)
setup=root/f'Output/desktop-ready-{version}/SPUDZWARE-setup.exe'
assert setup.is_file(), 'Build/package the actual current installer first'
build_name=f'builds/SPUDZWARE-setup-{version}.exe'
dest=out/build_name;dest.parent.mkdir(exist_ok=True)
def sha(p):
 with p.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
if dest.exists():assert sha(dest)==sha(setup), 'Refusing to replace an existing versioned installer'
else:shutil.copy2(setup,dest)
if setup.with_suffix('.exe.sig').is_file():
 source=setup.with_suffix('.exe.sig');signature=Path(str(dest)+'.sig')
 if signature.exists():assert signature.read_bytes()==source.read_bytes()
 else:shutil.copy2(source,signature)
release_notes=setup.parent/'RELEASE-NOTES.txt'
notes=release_notes.read_text(encoding='utf-8').strip() if release_notes.is_file() else 'Show Play promptly from saved installation status; keep full validation on Play. Required Stable updates, opt-in optional/required Beta, no Dev channel.'
defaults='serverpc/updater/publisher/windows-defaults.json'
(out/defaults).write_text(json.dumps({'version':version,'artifact':'../../../'+build_name,'notes':notes},indent=2),encoding='utf-8')
entry='OPEN SPUDZWARE WINDOWS PUBLISHER.vbs'
(out/entry).write_text('''Option Explicit
Dim shell, files, script
Set shell = CreateObject("WScript.Shell")
Set files = CreateObject("Scripting.FileSystemObject")
script = files.BuildPath(files.GetParentFolderName(WScript.ScriptFullName), "serverpc\\updater\\publisher\\Open-SPUDZWARE-Windows-Publisher.vbs")
shell.Run "wscript.exe """ & script & """", 0, False
''',encoding='utf-8')
(out/'SIGN CURRENT WINDOWS BUILD.cmd').write_text(f'''@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\\Sign-Windows-Update.ps1" -Artifact "%~dp0{build_name.replace('/',chr(92))}" -Version {version} -RememberPassword
echo.
pause
endlocal
''',encoding='utf-8')
(out/'README.txt').write_text(f'''SPUDZWARE WINDOWS UPDATE PUBLISHER

OPEN FIRST: double-click OPEN SPUDZWARE WINDOWS PUBLISHER.vbs in this folder.
The exact {version} setup is preselected. Signing, uploading and publishing remain separate actions.

1. Enter your publisher token once in the masked box, then Save settings.
   Remember credentials encrypts the token for your CURRENT Windows account using Windows DPAPI.
   It can also remember the signing password after a successful signature check.
   The original private signing key stays at its existing path. It is never copied into this package.
   Forget saved credentials removes the saved token/password; the original key stays untouched.
2. Choose the exact setup/version. The matching signature must be for THESE exact bytes/version.
3. Click Sign / verify build. A local signing window opens.
   Enter the original key password locally the first time. Never paste passwords/tokens into chat.
   If a .sig already exists, its exact installer/version is verified without a password or private key.
   A valid pair is ready to upload; a mismatched pair is rejected and both files are preserved.
   If signing failed, check the original key/password; do not replace the key.
4. Stable is always Required. Beta is opt-in and its Required checkbox may be on or off.
   A Beta minimum version can also require users below that floor to update. Dev is removed from this tool/app.
5. Click 1 UPLOAD BUILD. This verifies the signature and uploads immutable bytes; it is NOT LIVE.
6. Click 2 PUBLISH UPDATE and confirm the platform, channel and exact version.
7. On an older launcher, open Settings > About > Check for Updates.
   After installing {version}, required releases block new Play until installed; Stable takes priority
   even for Beta users who are behind Stable. A newer Beta is never downgraded.
   Running games/hosting are not killed. Save/close games; explicitly confirm stopping hosting.

No build is signed, uploaded or published by opening this tool or extracting this package.
No real credentials are included in the ZIP. Saved encrypted preferences stay outside it under
%LOCALAPPDATA%\\SPUDZWARE\\WindowsPublisher. Copying this package does not transfer saved credentials.
The {version} installer is not published by this packaging step. Existing installed launchers remain unchanged.
Keep prior setup/signature pairs for recovery; renaming an older setup does not create a new release.
Older app versions retain their existing updater behavior until this client update is installed.
''',encoding='utf-8')
(out/'SERVER-INTEGRATION.txt').write_text('''LIVE DEPLOYMENT REFERENCE

The isolated Windows updater was deployed earlier in this chat on loopback port 3310,
with an updater-only Cloudflare route and its own persistent storage/token.
The user subsequently confirmed uploading and updating worked.
This package does not change, restart or redeploy any live service and does not publish a release.
The current public API is pinned to https://api.spudzware.net.

The publisher sends the existing required/minimumVersion fields; no backend deployment is needed
for the new publisher controls. Stable enforcement is also implemented in the new Windows client.
Existing backend legacy channel entries are preserved; Dev is no longer selectable in the client/tool.
Reinspect the actual live deployment before any future server work; require separate authorization
before changing production routing, containers or configuration. Never replace the original signing key,
reset accounts, clear user data or restart the whole Docker stack for an updater change.
''',encoding='utf-8')
# Explicit public allowlist: never archive a token, key, profile, or unrelated file a user added.
public=names+[defaults,entry,'SIGN CURRENT WINDOWS BUILD.cmd','README.txt','SERVER-INTEGRATION.txt',build_name]
for old in ['builds/SPUDZWARE-setup.exe','builds/SPUDZWARE-setup.exe.sig',build_name+'.sig']:
 if (out/old).is_file():public.append(old)
hashes={name:sha(out/name) for name in sorted(set(public))}
(out/'SHA256SUMS.json').write_text(json.dumps(hashes,indent=2),encoding='utf-8')
archive=out.with_suffix('.zip')
with zipfile.ZipFile(archive,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=1) as z:
 for name in sorted(hashes):z.write(out/name,name)
 z.write(out/'SHA256SUMS.json','SHA256SUMS.json')
with zipfile.ZipFile(archive) as z:
 assert z.testzip() is None
 for name,digest in hashes.items():assert hashlib.sha256(z.read(name)).hexdigest()==digest
result={'version':version,'folder':str(out),'zip':str(archive),'files':len(hashes),'bytes':archive.stat().st_size,'privateKeysIncluded':False,'credentialsIncluded':False,'liveChanged':False,'releasePublished':False}
report=root/f'Reports/windows-publisher-{version}';report.mkdir(exist_ok=True)
(report/'PUBLISHER-PACKAGE.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
