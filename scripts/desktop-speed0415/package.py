"""Package checked 0.4.15; never install, sign, upload or publish."""
from pathlib import Path
import hashlib, json, shutil, struct, subprocess

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-speed0415'
version = '0.4.15'
for name in ['build', 'assets-test', 'window-test', 'verify-test', 'test', 'checksum-test', 'update-test', 'assets-bench']:
    assert json.loads((report / (name + '.json')).read_text())['exitCode'] == 0, name
for name in ['DOM-TESTS', 'VISUAL-CHECK', 'RELEASE-NOTES-TESTS', 'BENCHMARK']:
    assert json.loads((report / (name + '.json')).read_text())['status'] == 'passed', name
release = json.loads((root / 'src/lib/release-notes.json').read_text(encoding='utf-8'))
assert release['version'] == version

def sha(file):
    with file.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

for old in json.loads((report / 'PRESERVED.json').read_text()):
    assert sha(Path(old['path'])) == old['sha256'], 'Previously delivered file changed'

base = root / 'Build/desktop-launch-fix/cargo/release'
app = base / 'spudzware-launcher.exe'
setup = base / f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data = app.read_bytes()
pe = struct.unpack_from('<I', data, 0x3c)[0]
assert data[:2] == b'MZ' and data[pe:pe+4] == b'PE\0\0'
assert struct.unpack_from('<H', data, pe+4)[0] == 0x8664
assert struct.unpack_from('<H', data, pe+24+68)[0] == 2
embedded = json.loads(subprocess.check_output([
    'powershell.exe', '-NoProfile', '-Command',
    f"(Get-Item -LiteralPath '{app}').VersionInfo | Select-Object FileVersion,ProductVersion | ConvertTo-Json -Compress"
], text=True))
assert embedded['ProductVersion'] == version

out = root / f'Output/desktop-ready-{version}'
out.mkdir(exist_ok=True)
files = []
for source, name in [(app, 'SPUDZWARE launcher.exe'), (setup, 'SPUDZWARE-setup.exe')]:
    target = out / name
    if target.exists():
        assert sha(target) == sha(source), 'Do not overwrite a delivered version'
    else:
        shutil.copy2(source, target)
    files.append({'path': str(target), 'sha256': sha(target), 'bytes': target.stat().st_size})
(out / 'RELEASE-NOTES.txt').write_text(release['notes'] + '\n', encoding='utf-8')
(out / 'SHA256SUMS.txt').write_text(''.join(f"{file['sha256']}  {Path(file['path']).name}\n" for file in files))
(out / 'README.txt').write_text('''SPUDZWARE launcher 0.4.15 - Windows

SPUDZWARE-setup.exe: Windows installer
SPUDZWARE launcher.exe: standalone app

Repeat launches reuse verified unchanged sound/texture assets on NTFS, reducing
repeated reads of hundreds of megabytes. Missing, changed or unsupported files
are checked in full. The first launch builds the local proof and still reads
the assets. Manual detailed validation/Repair retains full file hashing.

The launch panel says Minecraft started and stops its animation when the actual
tracked game's render window appears. Loading can continue inside that window.
Details remain available and are hidden initially.

31 selected native checks, 19 component flows, a two-size visual check and a
read-only same-receipt benchmark passed. Warm full checks measured 2.873-3.122s;
the asset fast path measured 1.689-1.877s. These are runtime file checks only.
No under-22-second Play-to-menu result or 50x speedup has been established.

Accounts, instances, worlds, mods, Java/game arguments, graphics settings,
Local Hosting and the phone/Quest builds are preserved.

The Windows Update Publisher is prepared separately. Sign this exact new setup,
then upload and explicitly publish when ready. An older .sig does not match it.
Opening the publisher does not upload, publish or install anything.
Save/quit Minecraft and stop hosted servers normally before installing updates.
''', encoding='utf-8')
marker = b'__TAURI_BUNDLE_TYPE_VAR_UNK'
assert data.count(marker) == 1
record = {
    'version': version, 'files': files, 'embeddedVersion': embedded, 'windowsGuiX64': True,
    'expectedInstalledSha256': hashlib.sha256(data.replace(marker, b'__TAURI_BUNDLE_TYPE_VAR_NSS', 1)).hexdigest(),
    'installed': False, 'published': False, 'updateSignatureGenerated': False,
    'liveBackendChanged': False, 'fullPlayToMenuMeasured': False,
    'previousDeliveriesPreserved': True,
}
(report / 'ARTIFACT.json').write_text(json.dumps(record, indent=2))
print(json.dumps(record, indent=2))
