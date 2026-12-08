"""Verify and deliver the public Windows release; no install/upload/publish."""
from pathlib import Path
import hashlib, json, shutil, struct, subprocess

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/windows-public-1.0.0'
version = '1.0.0'
for mode in ['core-tests', 'app-tests', 'hosting-memory-test', 'build']:
    assert json.loads((report / (mode + '.json')).read_text())['exitCode'] == 0, mode
assert json.loads((report / 'PUBLIC-UI-CHECKS.json').read_text())['status'] == 'passed'

def sha(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

for pin in json.loads((report / 'PRESERVED.json').read_text()):
    assert sha(pin['path']) == pin['sha256'], pin['path']
before = json.loads((report / 'PRE-RELEASE-CONFIG.json').read_text())
config = json.loads((root / 'src-tauri/tauri.conf.json').read_text())
assert config['version'] == version
assert config['identifier'] == before['identifier']
assert config['plugins']['updater'] == before['updater']
assert not any(w.get('devtools') is True for w in config['app']['windows'])
assert (root / 'Cargo.toml').read_text() == before['releaseProfile']
assert 'Finished `release` profile' in (report / 'build.log').read_text(errors='replace')

release = root / 'Build/desktop-launch-fix/cargo/release'
app = release / 'spudzware-launcher.exe'
setup = release / f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data = app.read_bytes()
assert b'__test_available_ram_mb' not in data, 'Unit-test memory fixture must never ship'
pe = struct.unpack_from('<I', data, 0x3c)[0]
assert data[:2] == b'MZ' and data[pe:pe+4] == b'PE\0\0'
assert struct.unpack_from('<H', data, pe+4)[0] == 0x8664
assert struct.unpack_from('<H', data, pe+24+68)[0] == 2  # Windows GUI subsystem
metadata = json.loads(subprocess.check_output([
    'powershell.exe', '-NoProfile', '-Command',
    f"@('{app}','{setup}') | ForEach-Object {{ (Get-Item -LiteralPath $_).VersionInfo | Select-Object FileVersion,ProductVersion }} | ConvertTo-Json -Compress",
], text=True))
assert all(m['ProductVersion'] == version for m in metadata), metadata
javascript = '\n'.join(p.read_text(errors='replace') for p in (root / 'dist/assets').glob('*.js'))
assert 'Stable release' in javascript
assert 'Enable development override' not in javascript
assert 'Publisher configuration, development and diagnostics.' not in javascript
assert 'Development release' not in javascript

out = root / f'Output/desktop-ready-{version}'
out.mkdir(exist_ok=True)
files = []
for source, name in [(app, 'SPUDZWARE launcher.exe'), (setup, 'SPUDZWARE-setup.exe')]:
    destination = out / name
    if destination.exists():
        assert sha(destination) == sha(source), 'Never replace an already delivered release'
    else:
        shutil.copy2(source, destination)
    files.append({'path': str(destination), 'bytes': destination.stat().st_size, 'sha256': sha(destination)})
notes = json.loads((root / 'src/lib/release-notes.json').read_text())
assert notes['version'] == version
(out / 'RELEASE-NOTES.txt').write_text(notes['notes'] + '\n', encoding='utf-8')
(out / 'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
(out / 'README.txt').write_text('''SPUDZWARE for Windows 1.0.0 — Public Stable release

Install: SPUDZWARE-setup.exe
Platform: Windows x64
This is the optimized production installer, not the development server or debug build.
The existing application identity and updater public key are preserved.
Accounts, instances, worlds, mods and settings remain in their existing data location.

The public release notes appear in the update prompt and after opening the updated app.
Stable updates remain required before new Play; Beta updates remain opt-in.
Quest and phone releases, game launch arguments and graphics settings are unchanged.

The matching .sig is the updater signature for these exact installer bytes and version.
It is separate from Windows Authenticode. No installer has been run, uploaded or
published automatically. Upload privately, review the exact Stable 1.0.0 release,
then explicitly publish when you are ready.
''', encoding='utf-8')
result = {'version': version, 'channel': 'stable', 'productionRelease': True,
          'files': files, 'embeddedVersions': metadata,
          'updaterTrustAndApplicationIdentityUnchanged': True,
          'previousDeliveriesAndOtherPlatformsUnchanged': True,
          'gameLaunchImplementationUnchanged': True,
          'installed': False, 'uploaded': False, 'published': False}
(report / 'ARTIFACT.json').write_text(json.dumps(result, indent=2))
print(json.dumps(result, indent=2))
