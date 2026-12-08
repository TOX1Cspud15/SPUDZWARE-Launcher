"""Package the checked 0.4.14 update, without installing/signing/publishing it."""
from pathlib import Path
import hashlib, json, shutil, struct, subprocess
root=Path(__file__).resolve().parents[2]
report=root/'Reports/desktop-startup0413'
assert json.loads((report/'build.json').read_text())['exitCode']==0
for name in ['RELEASE-NOTES-TESTS','LAUNCH-UPDATE-REGRESSION','RELEASE-NOTES-VISUAL']:
    assert json.loads((report/(name+'.json')).read_text(encoding='utf-8-sig'))['status']=='passed'
timings=[]
for suffix in ['first','second','third']:
    value=json.loads((report/f'post-reboot-original-{suffix}-launch.json').read_text())
    assert value['result']=='bootstrap-complete' and value['profile']=='original'
    timings.append(value['elapsedSeconds'])
release=json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))
assert release['version']=='0.4.14'
base=root/'Build/desktop-launch-fix/cargo/release'
app=base/'spudzware-launcher.exe'
installer=base/'bundle/nsis/SPUDZWARE launcher_0.4.14_x64-setup.exe'
data=app.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0]
assert data[:2]==b'MZ' and data[pe:pe+4]==b'PE\0\0'
assert struct.unpack_from('<H',data,pe+4)[0]==0x8664
assert struct.unpack_from('<H',data,pe+24+68)[0]==2
embedded=json.loads(subprocess.check_output(['powershell.exe','-NoProfile','-Command',
    "(Get-Item -LiteralPath 'D:\\SPUDZWARE\\New\\Build\\desktop-launch-fix\\cargo\\release\\spudzware-launcher.exe').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"],text=True))
assert embedded['ProductVersion']=='0.4.14'
def sha(file):
    with file.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
for old in json.loads((report/'PRESERVED.json').read_text(encoding='utf-8-sig')):
    assert sha(Path(old['Path']))==old['Sha256']
out=root/'Output/desktop-ready-0.4.14';out.mkdir(exist_ok=True)
files=[]
for source,name in [(app,'SPUDZWARE launcher.exe'),(installer,'SPUDZWARE-setup.exe')]:
    target=out/name
    if target.exists():assert sha(target)==sha(source),'Do not overwrite a delivered version'
    else:shutil.copy2(source,target)
    files.append({'path':str(target),'sha256':sha(target),'bytes':target.stat().st_size})
(out/'RELEASE-NOTES.txt').write_text(release['notes']+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{file['sha256']}  {Path(file['path']).name}\n" for file in files))
(out/'README.txt').write_text('''SPUDZWARE launcher 0.4.14 - Windows

SPUDZWARE-setup.exe: Windows installer
SPUDZWARE launcher.exe: standalone app

What changed:
- Update prompts show What's new in the offered version.
- The updated app shows its bundled release notes once, even offline.
- Future source builds require matching nonempty release notes.
- Windows explicitly closes the interface controller and returns from its event loop.

Validation and limits:
18 launch/update/release-note component flows and two visual sizes passed.
After Windows restarted, three native opens on the original profile completed
bootstrap in 5.11, 2.23 and 1.61 seconds. These measure launcher startup, NOT Minecraft.
The installed 0.4.13 also opened quickly after restarting Windows. The restart
cleared a stuck WebView2 state; the source changes are NOT proof that this runtime
failure can never recur on this or another PC. No profile/cache data was cleared.

Accounts, worlds, mods, instances, Microsoft authorization, Java/game arguments,
graphics settings, Local Hosting and phone/Quest runtime code are preserved.
No new Minecraft gameplay benchmark was run for this update.

Use the Windows Update Publisher to sign this exact installer, then upload and
explicitly publish when ready. Previous signatures do not match this new version.
Opening the publisher does not upload, publish or install anything.
Save/quit Minecraft and stop hosted servers normally before installing an update.
''',encoding='utf-8')
marker=b'__TAURI_BUNDLE_TYPE_VAR_UNK';assert data.count(marker)==1
record={'version':'0.4.14','files':files,'embeddedVersion':embedded,'windowsGuiX64':True,
    'expectedInstalledSha256':hashlib.sha256(data.replace(marker,b'__TAURI_BUNDLE_TYPE_VAR_NSS',1)).hexdigest(),
    'nativePostRestartBootstrapSeconds':timings,'universalBlankScreenPreventionVerified':False,
    'installed':False,'published':False,'updateSignatureGenerated':False,'liveBackendChanged':False,
    'physicalMinecraftCheck':False,'previousDeliveriesPreserved':True}
(report/'ARTIFACT.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
