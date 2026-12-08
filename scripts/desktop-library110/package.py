"""Verify and deliver Windows 1.1.0 only. No install, upload or publication."""
from pathlib import Path
import hashlib, json, re, shutil, struct, subprocess

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-library110'
version = '1.1.0'
def sha(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

for mode in ('core-tests', 'app-tests', 'hosting-memory-test', 'build'):
    assert json.loads((report / (mode + '.json')).read_text(encoding='utf-8'))['exitCode'] == 0, mode
assert json.loads((report / 'UI-TESTS.json').read_text(encoding='utf-8'))['status'] == 'passed'
assert json.loads((report / 'PUBLIC-UI-CHECKS.json').read_text(encoding='utf-8'))['status'] == 'passed'
assert json.loads((report / 'HOSTING-CHECKS.json').read_text(encoding='utf-8'))['status'] == 'passed'
assert json.loads((report / 'RELEASE-NOTES-VISUAL.json').read_text(encoding='utf-8'))['status'] == 'passed'
assert re.search(r'test result: ok\. 217 passed; 0 failed;', (report/'core-tests.log').read_text(encoding='utf-8'))
baseline = json.loads((report / 'BASELINE.json').read_text(encoding='utf-8-sig'))
frozen = json.loads((report / 'SOURCE-CHECKPOINT.json').read_text(encoding='utf-8'))
for name,digest in frozen['source'].items():
    assert sha(root/name) == digest, 'Source changed after final checks: '+name
for entry in baseline['artifacts']:
    assert sha(entry['path']) == entry['sha256'].lower(), entry['path']
config = json.loads((root/'src-tauri/tauri.conf.json').read_text(encoding='utf-8'))
before = json.loads(subprocess.check_output(['git','show',baseline['head']+':src-tauri/tauri.conf.json'], cwd=root))
assert config['version'] == version
assert config['identifier'] == before['identifier']
assert config['plugins']['updater'] == before['plugins']['updater']
assert config['app']['windows'] == before['app']['windows']
assert config['app']['security']['assetProtocol']['scope'] == before['app']['security']['assetProtocol']['scope'] + ['$APPLOCALDATA/settings/home-artwork/*.png']
assert (root/'Cargo.toml').read_bytes() == subprocess.check_output(['git','show',baseline['head']+':Cargo.toml'], cwd=root)
assert not subprocess.check_output(['git','diff',baseline['head'],'--','native'],cwd=root).strip(), 'Phone/Quest source changed'
assert 'Finished `release` profile' in (report/'build.log').read_text(encoding='utf-8')

release = root / 'Build/desktop-launch-fix/cargo/release'
app = release / 'spudzware-launcher.exe'
setup = release / f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data = app.read_bytes()
assert b'__test_available_ram_mb' not in data
pe = struct.unpack_from('<I',data,0x3c)[0]
assert data[:2] == b'MZ' and data[pe:pe+4] == b'PE\0\0'
assert struct.unpack_from('<H',data,pe+4)[0] == 0x8664
assert struct.unpack_from('<H',data,pe+24+68)[0] == 2
metadata = json.loads(subprocess.check_output(['powershell.exe','-NoProfile','-Command',f"@('{app}','{setup}') | ForEach-Object {{ (Get-Item -LiteralPath $_).VersionInfo | Select-Object FileVersion,ProductVersion }} | ConvertTo-Json -Compress"],text=True))
assert all(row['ProductVersion'] == version for row in metadata)
javascript = '\n'.join(p.read_text(encoding='utf-8') for p in (root/'dist/assets').glob('*.js'))
assert all(term in javascript for term in ('Resume world','Customise Home','World instance','Player connection check','Filter instance group'))
assert 'Enable development override' not in javascript and 'Development release' not in javascript

out = root / f'Output/desktop-ready-{version}'
out.mkdir(exist_ok=True)
files = []
for source,name in ((app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')):
    destination=out/name
    if destination.exists():
        assert sha(destination) == sha(source), 'Never replace a delivered release'
    else:
        shutil.copy2(source,destination)
    files.append({'path':str(destination),'bytes':destination.stat().st_size,'sha256':sha(destination)})
notes=json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))
assert notes['version'] == version
(out/'RELEASE-NOTES.txt').write_text(notes['notes']+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{entry['sha256']}  {Path(entry['path']).name}\n" for entry in files),encoding='utf-8')
(out/'README.txt').write_text('''SPUDZWARE for Windows 1.1.0 — Home & World Library

Install: SPUDZWARE-setup.exe (Windows x64, optimised production build).
Existing accounts, instances, worlds, mods and settings remain in place.

New: Resume last world, Home backgrounds/pins/compact layout, instance groups
and tags, world library and clearer Local Hosting connection checks.
Resume uses normal account, ownership, update, runtime and backup checks.
Unsupported direct-world versions and save-version mismatches open Minecraft
normally so you can select Singleplayer and review Minecraft's own warnings.
World thumbnails and metadata are read only. Size measurement is cancellable
and yields to Minecraft preparation. Collection preferences use a separate
SQLite record; existing game settings and save folders are not rewritten.

Check connection performs Minecraft server-list status requests from this PC
to the loopback server and the public Java address on port 25565. A matching
status is not a full player login test and does not bypass player access or
version requirements. No live backend or server configuration is changed.

Release notes appear before and after updating. Original updater trust is
preserved. The exact .sig is a Tauri updater signature, not Authenticode.
No installer has been run, uploaded or published automatically.
Quest and phone releases remain unchanged. Real-world gameplay and public
joining with this new release still need user acceptance after installation.
''',encoding='utf-8')
result={'version':version,'channel':'stable','files':files,'embeddedVersions':metadata,'updaterTrustAndIdentityUnchanged':True,'phoneQuestAndPreviousDeliveriesUnchanged':True,'normalLaunchArgumentsRegressionPassed':True,'fixtureUiChecksPassed':True,'liveGameplayTested':False,'livePublicHostingTested':False,'installed':False,'uploaded':False,'published':False}
(report/'ARTIFACT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
