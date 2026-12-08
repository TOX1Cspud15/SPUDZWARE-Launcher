from pathlib import Path
import hashlib,json,shutil
ROOT=Path(__file__).resolve().parents[2];REPORT=ROOT/'Reports/mobile-meta-live4043-4113'
OUT=ROOT/'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4043-4113';scripts=OUT/'publisher';tools=scripts/'tools';tools.mkdir(parents=True,exist_ok=True)
source=ROOT/'serverpc/updater/publisher'
for name in ['SPUDZWARE-APK-Publisher.ps1','Publisher-Preferences.ps1','Publisher-FileHash.ps1','Publisher-Http.ps1','Publisher-ChunkedUpload.ps1','Publisher-ApkVerify.ps1']:
 shutil.copy2(source/name,scripts/name)
sdk=Path.home()/'AppData/Local/Android/Sdk/build-tools/35.0.0'
for name,location in [('apksigner.jar',sdk/'lib/apksigner.jar'),('aapt2.exe',sdk/'aapt2.exe'),('Android-build-tools-NOTICE.txt',sdk/'NOTICE.txt')]:shutil.copy2(location,tools/name)
(tools/'java-path.txt').write_text(str(ROOT.parent/'TOOLS/jdk17/bin/java.exe'),encoding='utf-8')
builds=[]
for platform in ('mobile','meta'):
 proof=json.loads((REPORT/(platform+'-VERIFIED.json')).read_text())
 artifact=Path(proof['artifact']);assert artifact.is_file()
 with artifact.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==proof['sha256']
 notes=('Launcher updates are checked when the app opens. Stable and opt-in Beta channels. APK downloads are verified against the existing app signature before the system installer opens. Existing graphics, touch controls and game assets are preserved.' if platform=='mobile' else 'Install matching Java mods and their required dependencies from the mod manager. Version, loader and archive checks stay in place. Graphics and VR replacements still need a compatible Quest port. Update notices, release notes and download progress now appear in VR. Existing game graphics and controls are preserved.')
 builds.append({**{key:proof[key] for key in ['platform','version','versionCode','packageId','signerSha256','sha256','size']},'artifact':'../../'+artifact.parent.name+'/'+artifact.name,'notes':notes})
(scripts/'apk-builds.json').write_text(json.dumps({'schema':1,'builds':builds},indent=2),encoding='utf-8')
(OUT/'OPEN SPUDZWARE APK PUBLISHER.vbs').write_text('Set fso = CreateObject("Scripting.FileSystemObject")\r\nSet shell = CreateObject("WScript.Shell")\r\nbase = fso.GetParentFolderName(WScript.ScriptFullName)\r\nshell.Run "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -STA -File """ & base & "\\publisher\\SPUDZWARE-APK-Publisher.ps1""", 0, False\r\n',encoding='utf-8')
(OUT/'README.txt').write_text('''SPUDZWARE Mobile + Meta Update Publisher\n\nOpen: OPEN SPUDZWARE APK PUBLISHER.vbs\nSelect Mobile or Meta. Finished APK paths and release notes are already filled.\nThe APK signature, package identity, version and SHA-256 are checked again before upload.\nNo .sig file or Windows signing-key password is needed for an already signed APK.\n\nThe existing Windows publisher token can be reused. It is read only from the\nexisting encrypted Windows preferences on first use; APK preferences are saved\nseparately, so Windows build selections and signing keys are preserved.\n\n1. Save your publisher token if needed. It stays encrypted for this Windows account.\n2. Choose Stable (required before next Play) or Beta (optional/required for opted-in users).\n3. Upload APK. Small resumable chunks support these large files. Upload is private.\n4. Review notes and Publish Update. Confirming this step makes that platform live.\n5. Choose the other app and repeat when ready.\n\nServer must first have the separately approved Mobile/Meta updater upgrade.\nThis package never deploys the server, installs an app or publishes automatically.\n\nEarly APK candidates still need physical device/gameplay checks. Compatible Java\nmods use version/loader, dependency and archive checks; arbitrary desktop native\ngraphics mods are not guaranteed to run on Android/Quest.\n\nAPK locations are relative to the existing Output directory. Keep each Mobile/Meta\nrelease folder next to this publisher folder. Java is reused from the local tools\ninstallation; the included Android verification tools retain their upstream notice.\n''',encoding='utf-8')
checks={p.relative_to(OUT).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.rglob('*') if p.is_file() and p.name!='SHA256SUMS.json'}
(OUT/'SHA256SUMS.json').write_text(json.dumps(checks,indent=2),encoding='utf-8')
print(OUT)
