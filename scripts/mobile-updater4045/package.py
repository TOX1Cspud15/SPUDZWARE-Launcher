"""Verify and deliver a signed phone build that only changes the updater."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile

from checkpoint import ROOT, REPORT, BUILD, SOURCES, classes, sha

BASE = ROOT / 'Output/Mobile-4044/SPUDZWARE Launcher Mobile.apk'
BUILT = BUILD / 'android/outputs/apk/release/android-release.apk'
SDK = Path.home() / 'AppData/Local/Android/Sdk/build-tools/35.0.0'
JAVA = ROOT.parent / 'TOOLS/jdk17/bin/java.exe'
CERT = 'fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'


def run(*args):
    return subprocess.check_output([str(x) for x in args], cwd=ROOT, text=True, encoding='utf-8', stderr=subprocess.STDOUT)


def entries(apk, prefix):
    return {name: hashlib.sha256(apk.read(name)).hexdigest() for name in apk.namelist()
            if name.startswith(prefix) and not name.endswith('/')}


def manifest(path):
    return run(SDK / 'aapt2.exe', 'dump', 'xmltree', '--file', 'AndroidManifest.xml', path)


def without_version(tree):
    return '\n'.join(line for line in tree.splitlines()
                     if not line.strip().startswith(('A: http://schemas.android.com/apk/res/android:versionCode(',
                                                      'A: http://schemas.android.com/apk/res/android:versionName(')))


def test_results():
    counts = {
        'net.spudzware.launcher.mobile.PhoneContent4039Test': 10,
        'net.spudzware.launcher.mobile.PhoneHome4040Test': 8,
        'net.spudzware.launcher.mobile.PhoneLoading4041Test': 9,
        'net.spudzware.launcher.mobile.PhoneOpening4044Test': 7,
        'net.spudzware.launcher.mobile.PhoneStartup4044Test': 6,
        'net.spudzware.nativecore.update.LauncherUpdate4043Test': 7,
        'net.spudzware.nativecore.update.UpdatePolicyTest': 7,
    }
    tests = []
    for name, count in counts.items():
        project = 'shared' if name.endswith('.UpdatePolicyTest') else 'android'
        src = BUILD / project / 'test-results/testReleaseUnitTest' / f'TEST-{name}.xml'
        result = ET.parse(src).getroot().attrib
        assert int(result['tests']) == count, result
        assert all(result[key] == '0' for key in ('failures', 'errors', 'skipped')), result
        shutil.copy2(src, REPORT / src.name)
        tests.append({'name': name, 'passed': count, 'time': result['time']})
    return {'passed': sum(counts.values()), 'suites': tests}


assert sha(BASE) == 'e2e06f90db26c53ccfd5c8d450966d790f0c250b5f8fc40b416c9d5107ade051'
before = json.loads((REPORT / 'BASELINE-CLASSES.json').read_text())
after = classes()
assert set(before) == set(after), 'Unexpected added or removed classes'
changed = sorted(name for name, value in before.items() if after[name] != value)
assert changed == [
    'android/net/spudzware/launcher/mobile/BuildConfig.class',
    'shared/net/spudzware/nativecore/update/LauncherUpdateClient.class',
    'shared/net/spudzware/nativecore/update/UpdatePolicy$Release.class',
    'shared/net/spudzware/nativecore/update/UpdatePolicy.class',
], changed
# Inserting lines in the nested class shifts outer-class debug line numbers.
json_libs = sorted((Path.home() / '.gradle/caches/modules-2/files-2.1/org.json/json/20250517').rglob('json-20250517.jar'))
assert len(json_libs) == 1
old_classes = ROOT / 'Build/mobile-updater4045/old-policy'
old_classes.mkdir(exist_ok=True)
run(JAVA.with_name('javac.exe'), '-J-Xmx128m', '-XDstringConcat=inline', '-cp', json_libs[0], '-d', old_classes, REPORT / 'before' / SOURCES[0])
outer = 'net/spudzware/nativecore/update/UpdatePolicy.class'
current_outer = BUILD / 'shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes' / outer
old_code = run(JAVA.with_name('javap.exe'), '-c', '-p', old_classes / outer)
new_code = run(JAVA.with_name('javap.exe'), '-c', '-p', current_outer)
assert old_code == new_code, 'Unexpected change to outer UpdatePolicy instructions'
assert (ROOT / SOURCES[3]).read_bytes() == (REPORT / 'before' / SOURCES[3]).read_bytes(), 'Startup or game handoff changed'

with zipfile.ZipFile(BASE) as old, zipfile.ZipFile(BUILT) as new:
    assert new.testzip() is None, 'Corrupt APK'
    for prefix in ('lib/', 'assets/', 'res/'):
        baseline = entries(old, prefix)
        assert baseline == entries(new, prefix), f'Unexpected change under {prefix}'
        if prefix == 'lib/':
            assert len(baseline) == 40
        if prefix == 'assets/':
            assert len(baseline) == 80
    assert old.read('resources.arsc') == new.read('resources.arsc')

signature = run(JAVA, '-Xmx128m', '-jar', SDK / 'lib/apksigner.jar', 'verify', '--verbose', '--print-certs', BUILT)
assert f'Signer #1 certificate SHA-256 digest: {CERT}' in signature and 'Number of signers: 1' in signature
(REPORT / 'SIGNATURE.txt').write_text(signature, encoding='utf-8')
badging = run(SDK / 'aapt2.exe', 'dump', 'badging', BUILT)
assert "name='net.spudzware.launcher.mobile' versionCode='4045' versionName='0.6.3'" in badging
assert "application-label:'SPUDZWARE Launcher Mobile'" in badging
(REPORT / 'BADGING.txt').write_text(badging, encoding='utf-8')
current_manifest = manifest(BUILT)
assert without_version(manifest(BASE)) == without_version(current_manifest), 'Unexpected manifest or permission change'
(REPORT / 'MANIFEST.txt').write_text(current_manifest, encoding='utf-8')
run(SDK / 'zipalign.exe', '-c', '4', BUILT)
tests = test_results()
(REPORT / 'TESTS.json').write_text(json.dumps(tests, indent=2))

out = ROOT / 'Output/Mobile-4045'
out.mkdir(exist_ok=True)
target = out / 'SPUDZWARE Launcher Mobile.apk'
digest = sha(BUILT)
if target.exists():
    assert sha(target) == digest, 'Do not overwrite a delivered APK'
else:
    shutil.copy2(BUILT, target)
    assert sha(target) == digest
notes = ('Fixed the update check that could reject a release when no minimum version was set. '
         'Mobile checks for fresh release information every time the launcher starts. '
         'Failed manual checks can be retried in the same dialog. '
         'Includes the animated startup logo and optional SPUDZWARE Mobile activity in Discord.')
(out / 'SHA256SUMS.txt').write_text(digest + '  ' + target.name + '\n')
(out / 'RELEASE-NOTES.txt').write_text(notes + '\n', encoding='utf-8')
(out / 'README.txt').write_text('SPUDZWARE Launcher Mobile 0.6.3 / 4045\n\n' + notes +
    '\n\nUse the Mobile 0.6.3 publisher to publish a release that the installed 0.6.1 updater can read. '
    'A blank Minimum version is sent as 0.0.0. The publisher stages a private upload before publication. '
    'On the phone, reopen the launcher and approve the update in Android.\n\n'
    'Signed and checked locally. In-app installation and Discord display still need phone confirmation.\n', encoding='utf-8')
proof = {'platform': 'android', 'version': '0.6.3', 'versionCode': 4045, 'packageId': 'net.spudzware.launcher.mobile',
         'signerSha256': CERT, 'sha256': digest, 'size': target.stat().st_size, 'artifact': str(target),
         'passedTests': tests['passed'], 'nativeLibrariesIdentical': 40, 'assetsIdentical': 80,
         'resourcesIdentical': True, 'manifestOnlyVersionChanged': True,
         'outerUpdatePolicyInstructionsIdentical': True,
         'protectedProductionClassesIdentical': len(before) - len(changed), 'changedClasses': changed,
         'installed': False, 'uploaded': False, 'published': False, 'otaVerified': False}
(REPORT / 'VERIFIED.json').write_text(json.dumps(proof, indent=2))
print(json.dumps(proof))
