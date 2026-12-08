from pathlib import Path
import hashlib, json, shutil, struct, subprocess

root = Path(__file__).resolve().parents[2]
report = root/'Reports/desktop-hosting0410'
assert json.loads((report/'build.json').read_text())['exitCode'] == 0
assert json.loads((report/'test.json').read_text())['exitCode'] == 0
release = root/'Build/desktop-launch-fix/cargo/release'
app = release/'spudzware-launcher.exe'
installer = release/'bundle/nsis/SPUDZWARE launcher_0.4.10_x64-setup.exe'
data = app.read_bytes()
offset = struct.unpack_from('<I', data, 0x3c)[0]
assert data[:2] == b'MZ' and data[offset:offset+4] == b'PE\0\0'
assert struct.unpack_from('<H', data, offset+4)[0] == 0x8664
assert struct.unpack_from('<H', data, offset+24+68)[0] == 2
assert installer.is_file()
version = json.loads(subprocess.check_output(['powershell', '-NoProfile', '-Command',
    "(Get-Item -LiteralPath 'D:\\SPUDZWARE\\New\\Build\\desktop-launch-fix\\cargo\\release\\spudzware-launcher.exe').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"], text=True))
assert version['ProductVersion'].startswith('0.4.10')
output = root/'Output/desktop-hosting-session-0.4.10'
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
(output/'README.txt').write_text('SPUDZWARE launcher 0.4.10\n\n'
    'Installer: SPUDZWARE-setup.exe. Standalone application: SPUDZWARE launcher.exe.\n'
    'Before updating, save/quit Minecraft and hosted servers normally and close the launcher.\n'
    'Same application identity and data location; no account/world/mod/instance reset.\n\n'
    'Local Hosting checks whether SPUDZWARE accepts the saved session. Reconnect if requested.\n'
    'Temporary service outages keep your saved sign-in. Stop controls remain available for running local servers.\n'
    'Whitelist controls from 0.4.9 are preserved.\n\n'
    'The separate live gateway HTTP501 deletion repair requires approval and deployment. This application does not bypass or automatically retry deletion.\n'
    'No live server config changed by this build. No physical/public join or live deletion success claimed.\n', encoding='utf-8')
marker = b'__TAURI_BUNDLE_TYPE_VAR_UNK'
assert data.count(marker) == 1
installed_hash = hashlib.sha256(data.replace(marker, b'__TAURI_BUNDLE_TYPE_VAR_NSS', 1)).hexdigest()
record = {'version':'0.4.10','files':files,'expectedInstalledSha256':installed_hash,'installerPayloadDifference':'Tauri NSIS sets only its UNK bundle marker to NSS; standalone output remains UNK.','embeddedVersion':version,'windowsGuiX64':True,'installed':False,'liveBackendChanged':False,'windowsAuthenticodeSigned':False,'physicalHostingCheck':False}
(report/'ARTIFACT.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
