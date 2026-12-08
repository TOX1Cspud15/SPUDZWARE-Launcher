"""Verify this scoped Windows build against the delivered 1.1.6 inputs."""
from pathlib import Path
import hashlib
import json
import re
import shutil
import struct
import sys

root = Path(__file__).resolve().parents[2]
editable = '--editable-packs' in sys.argv
java_fallback = '--java-fallback' in sys.argv
report = root / ('Reports/desktop-java119' if java_fallback else 'Reports/desktop-editable-packs118' if editable else 'Reports/desktop-forge117')
prior = root / ('Reports/desktop-editable-packs118' if java_fallback else 'Reports/desktop-forge117' if editable else 'Reports/desktop-wide116')
version = '1.1.9' if java_fallback else '1.1.8' if editable else '1.1.7'


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def read(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))


baseline = read(prior / 'SOURCE-CHECKPOINT.json')
current = {name: sha(root / name) for name in baseline}
changed = {name for name, digest in baseline.items() if current[name] != digest}
expected = {'crates/launcher-core/src/minecraft.rs', 'package.json', 'package-lock.json', 'Cargo.lock',
            'crates/launcher-core/Cargo.toml', 'src-tauri/Cargo.toml', 'src-tauri/tauri.conf.json', 'src/lib/release-notes.json'}
if editable:
    expected.remove('crates/launcher-core/src/minecraft.rs')
    expected.update('crates/launcher-core/src/' + name for name in (
        'pack_jobs.rs', 'pack_workflow.rs', 'instance_flow.rs', 'mod_integrity.rs', 'mods.rs', 'lib.rs', 'readiness.rs'))
if java_fallback:
    expected.remove('crates/launcher-core/src/minecraft.rs')
    expected.update('crates/launcher-core/src/' + name for name in ('java.rs', 'download.rs', 'security.rs'))
assert changed == expected, sorted(changed ^ expected)
if not editable and not java_fallback:
    old_config = read(report / 'before/src-tauri/tauri.conf.json')
    old_config['version'] = version
    assert read(root / 'src-tauri/tauri.conf.json') == old_config, 'Unrelated app configuration change'
checkpoint = report / 'SOURCE-CHECKPOINT.json'
if 'checkpoint' in sys.argv[1:]:
    assert not checkpoint.exists(), 'Preserve the frozen release inputs'
    checkpoint.write_text(json.dumps(current, indent=2), encoding='utf-8')
    print(f'{len(current)} desktop release inputs frozen; only the launch correction and version changed.')
    sys.exit(0)
assert current == read(checkpoint), 'Source changed during the build'
assert read(report / 'build.json')['exitCode'] == 0
assert read(report / 'core-tests.json')['exitCode'] == 0
if not editable and not java_fallback:
    assert read(report / 'FORGE-MODULE-PROBE.json')['passed']
test_log = (report / 'core-tests.log').read_text(encoding='utf-8')
for test in ('forge_profile_excludes_the_cached_client_from_bootstrap_modules',
             'bootstrap_alias_requires_an_explicit_official_client_exclusion'):
    assert f'minecraft::tests::{test} ... ok' in test_log, test
if editable:
    assert 'readiness::tests::edited_pack_can_play_with_a_missing_original_and_a_new_conflicting_mod ... ok' in test_log
if java_fallback:
    assert 'java::tests::windows_java25_fallback_requires_exact_official_package_and_checksum ... ok' in test_log
test_count = int(re.search(r'test result: ok\. (\d+) passed; 0 failed;', test_log)[1])
for existing in read(prior / 'DELIVERY.json')['files']:
    assert sha(Path(existing['path'])) == existing['sha256'], 'Delivered 1.1.6 was changed'

release = root / 'Build/desktop-launch-fix/cargo/release'
exe = release / 'spudzware-launcher.exe'
setup = release / f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data = exe.read_bytes()
pe = struct.unpack_from('<I', data, 0x3c)[0]
assert data[:2] == b'MZ' and struct.unpack_from('<H', data, pe + 4)[0] == 0x8664
assert struct.unpack_from('<H', data, pe + 24 + 68)[0] == 2
out = root / f'Output/desktop-ready-{version}'
out.mkdir(exist_ok=True)
files = []
for path, filename in [(exe, 'SPUDZWARE launcher.exe'), (setup, 'SPUDZWARE-setup.exe')]:
    target = out / filename
    digest = sha(path)
    if target.exists():
        assert sha(target) == digest, 'Do not replace a delivered build'
    else:
        shutil.copy2(path, target)
        assert sha(target) == digest
    files.append({'path': str(target), 'sha256': digest, 'size': target.stat().st_size})
notes = read(root / 'src/lib/release-notes.json')['notes']
(out / 'RELEASE-NOTES.txt').write_text(notes + '\n', encoding='utf-8')
(out / 'README.txt').write_text(f'SPUDZWARE Windows {version}\n\n{notes}\n', encoding='utf-8')
(out / 'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files))
delivery = {'version': version, 'files': files, 'coreTestsPassed': test_count,
            'packEditRegressionPassed': editable,
            'desktopInputsUnchanged': len(current) - len(changed), 'changedInputs': sorted(changed),
            'installed': False, 'uploaded': False, 'published': False, 'fullPackLaunchVerified': False}
(report / 'DELIVERY.json').write_text(json.dumps(delivery, indent=2), encoding='utf-8')
print(json.dumps(delivery))
