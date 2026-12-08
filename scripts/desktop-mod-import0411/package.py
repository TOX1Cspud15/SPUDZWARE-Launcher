from pathlib import Path
import hashlib, json, shutil, struct, subprocess

root = Path(__file__).resolve().parents[2]
report = root/'Reports/desktop-mod-import0411'
assert json.loads((report/'build.json').read_text())['exitCode'] == 0
assert json.loads((report/'test.json').read_text())['exitCode'] == 0
release = root/'Build/desktop-launch-fix/cargo/release'
app = release/'spudzware-launcher.exe'
installer = release/'bundle/nsis/SPUDZWARE launcher_0.4.11_x64-setup.exe'
data = app.read_bytes()
offset = struct.unpack_from('<I', data, 0x3c)[0]
assert data[:2] == b'MZ' and data[offset:offset+4] == b'PE\0\0'
assert struct.unpack_from('<H', data, offset+4)[0] == 0x8664
assert struct.unpack_from('<H', data, offset+24+68)[0] == 2
assert installer.is_file()
version = json.loads(subprocess.check_output(['powershell', '-NoProfile', '-Command',
    "(Get-Item -LiteralPath 'D:\\SPUDZWARE\\New\\Build\\desktop-launch-fix\\cargo\\release\\spudzware-launcher.exe').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"], text=True))
assert version['ProductVersion'].startswith('0.4.11')
output = root/'Output/desktop-mod-import-0.4.11'
output.mkdir(exist_ok=True)
def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()
files = []
for source, name in ((app, 'SPUDZWARE launcher.exe'), (installer, 'SPUDZWARE-setup.exe')):
    destination = output/name
    if destination.exists():
        assert sha(destination) == sha(source), 'Refusing overwrite of an existing delivery'
    else:
        shutil.copy2(source, destination)
    files.append({'path':str(destination), 'sha256':sha(destination), 'bytes':destination.stat().st_size})
(output/'SHA256SUMS.txt').write_text(''.join(f"{item['sha256']}  {Path(item['path']).name}\n" for item in files))
(output/'README.txt').write_text('SPUDZWARE launcher 0.4.11 - PC mod import update\n\n'
    'Installer: SPUDZWARE-setup.exe. Standalone app: SPUDZWARE launcher.exe.\n'
    'Before updating, save and quit Minecraft, stop hosted servers normally, then close SPUDZWARE.\n'
    'Same app identity and data location. Accounts, worlds, instances and mods are preserved.\n\n'
    'Use Import to select a mod JAR, Modrinth pack, supported pack ZIP or a ZIP of loose mod JARs.\n'
    'Select the destination instance in the import review. Exact Minecraft requirements offer a new matching instance.\n'
    'Recognized Modrinth files resolve their required dependency graph; local Fabric API requirements also get a compatible release plan.\n'
    'Files can be imported in dependency order of your choice. Missing or incompatible dependencies remain visible before Play.\n'
    'Existing different files are not overwritten. Source uploads and worlds stay in place.\n\n'
    'RealWorldMC-1.0.3-mc1.21.1.jar needs Minecraft 1.21.1, Fabric, Java 21+, and Fabric API.\n'
    'Its metadata also requires your own map access and a local service. The launcher cannot supply those credentials or services.\n'
    'Server plugins need their compatible server software/plugins directory; they are not client mods.\n'
    'CurseForge references still need an authorized download source when files are absent.\n'
    'Installation checks do not prove every mod/pack will run: upstream compatibility and real gameplay testing still apply.\n\n'
    'No Quest/phone graphics, game launch architecture, live servers or publisher releases changed.\n',encoding='utf-8')
marker = b'__TAURI_BUNDLE_TYPE_VAR_UNK'
assert data.count(marker) == 1
installed_hash = hashlib.sha256(data.replace(marker, b'__TAURI_BUNDLE_TYPE_VAR_NSS', 1)).hexdigest()
record = {'version':'0.4.11','files':files,'expectedInstalledSha256':installed_hash,'installerPayloadDifference':'Tauri NSIS sets only its UNK bundle marker to NSS; standalone output remains UNK.','embeddedVersion':version,'windowsGuiX64':True,'installed':False,'liveBackendChanged':False,'windowsAuthenticodeSigned':False,'physicalHostingCheck':False,'modGameplayVerified':False}
(report/'ARTIFACT.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
