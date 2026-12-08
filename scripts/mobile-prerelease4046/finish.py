"""Verify the Mobile release, prepare its publisher, and open it locally."""
import argparse
import hashlib
import json
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'mobile-updater4045'))
from checkpoint import BUILD, ROOT, classes, sha

CERT = 'fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
PACKAGE = 'net.spudzware.launcher.mobile'
APK = 'SPUDZWARE Launcher Mobile.apk'
SDK = Path.home() / 'AppData/Local/Android/Sdk/build-tools/35.0.0'
JAVA = ROOT.parent / 'TOOLS/jdk17/bin/java.exe'


def run(*args):
    return subprocess.check_output(list(map(str, args)), cwd=ROOT, text=True, encoding='utf-8', stderr=subprocess.STDOUT)


def manifest_without_version(apk):
    tree = run(SDK / 'aapt2.exe', 'dump', 'xmltree', '--file', 'AndroidManifest.xml', apk)
    return [line for line in tree.splitlines() if not line.strip().startswith((
        'A: http://schemas.android.com/apk/res/android:versionCode(',
        'A: http://schemas.android.com/apk/res/android:versionName(',
    ))]


def entries(archive):
    return {
        name: hashlib.sha256(archive.read(name)).hexdigest()
        for name in archive.namelist() if name == 'resources.arsc' or (
            name.startswith(('assets/', 'lib/', 'res/')) and not name.endswith('/')
        )
    }


def verify_build(version, version_code, report, notes):
    base = ROOT / 'Output/Mobile-4045' / APK
    built = BUILD / 'android/outputs/apk/release/android-release.apk'
    assert sha(base) == 'ac0892efd9e9705961cd9872347baae4a04b918cd93b7c970dd4989f18e341bd'
    before = json.loads((report / 'BASELINE-CLASSES.json').read_text())
    after = classes()
    assert before.keys() == after.keys()
    changed = [name for name in before if before[name] != after[name]]
    assert changed == ['android/net/spudzware/launcher/mobile/BuildConfig.class'], changed

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(built) as new:
        assert new.testzip() is None
        unchanged = entries(old)
        assert unchanged == entries(new), 'Assets, native libraries or resources differ from 4045'
    signature = run(JAVA, '-Xmx128m', '-jar', SDK / 'lib/apksigner.jar', 'verify', '--verbose', '--print-certs', built)
    assert f'Signer #1 certificate SHA-256 digest: {CERT}' in signature and 'Number of signers: 1' in signature
    badging = run(SDK / 'aapt2.exe', 'dump', 'badging', built)
    assert f"name='{PACKAGE}' versionCode='{version_code}' versionName='{version}'" in badging
    assert f"application-label:'{Path(APK).stem}'" in badging
    assert manifest_without_version(base) == manifest_without_version(built)
    run(SDK / 'zipalign.exe', '-c', '4', built)
    (report / 'SIGNATURE.txt').write_text(signature, encoding='utf-8')
    (report / 'BADGING.txt').write_text(badging, encoding='utf-8')

    tests = 0
    for project, suite in (
        ('android', 'LauncherUpdate4043Test'),
        ('shared', 'UpdatePolicyTest'),
    ):
        src = BUILD / project / 'test-results/testReleaseUnitTest' / f'TEST-net.spudzware.nativecore.update.{suite}.xml'
        result = ET.parse(src).getroot().attrib
        assert int(result['tests']) > 0
        assert all(result[key] == '0' for key in ('failures', 'errors', 'skipped')), result
        shutil.copy2(src, report / src.name)
        tests += int(result['tests'])

    out = ROOT / f'Output/Mobile-{version_code}'
    out.mkdir(exist_ok=True)
    target = out / APK
    digest = sha(built)
    if not target.exists():
        shutil.copy2(built, target)
    assert sha(target) == digest, 'Preserve the already-delivered APK'
    (out / 'SHA256SUMS.txt').write_text(f'{digest}  {APK}\n')
    (out / 'RELEASE-NOTES.txt').write_text(notes + '\n', encoding='utf-8')
    proof = {
        'platform': 'android', 'version': version, 'versionCode': version_code, 'packageId': PACKAGE,
        'signerSha256': CERT, 'sha256': digest, 'size': target.stat().st_size, 'artifact': str(target),
        'passedTests': tests, 'identicalNativeLibraries': sum(x.startswith('lib/') for x in unchanged),
        'identicalAssets': sum(x.startswith('assets/') for x in unchanged), 'changedClasses': changed,
        'manifestOnlyVersionChanged': True, 'installed': False, 'published': False,
    }
    (report / 'VERIFIED.json').write_text(json.dumps(proof, indent=2))
    print(json.dumps(proof), flush=True)
    return proof


def prepare_and_open_publisher(proof, report, notes, channel):
    version = proof['version']
    version_code = proof['versionCode']
    old = ROOT / 'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4045-4113'
    out = ROOT / f'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-{version_code}-4113'
    old_hashes = json.loads((old / 'SHA256SUMS.json').read_text())
    for name, digest in old_hashes.items():
        assert (old / name).resolve().is_relative_to(old.resolve())
        assert sha(old / name) == digest, name

    publisher_path = Path('publisher/SPUDZWARE-APK-Publisher.ps1')
    catalog_path = Path('publisher/apk-builds.json')
    catalog = json.loads((old / catalog_path).read_text())
    catalog['mobileChannel'] = channel
    row = next(item for item in catalog['builds'] if item['platform'] == 'android')
    for key in ('version', 'versionCode', 'packageId', 'signerSha256', 'sha256', 'size'):
        row[key] = proof[key]
    row['artifact'] = f'../../Mobile-{version_code}/{APK}'
    row['notes'] = notes
    for name in old_hashes:
        if Path(name) in (publisher_path, catalog_path, Path('README.txt')):
            continue
        target = out / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(old / name, target)
    shutil.copy2(ROOT / 'serverpc/updater/publisher' / publisher_path.name, out / publisher_path)
    (out / catalog_path).write_text(json.dumps(catalog, indent=2), encoding='utf-8')
    (out / 'README.txt').write_text(
        f'Mobile {version} opens on Android / {channel.title()}.\n'
        + ('Stable updates are required before Play.\n' if channel == 'stable' else 'This Beta update is optional.\n')
        + 'Publishing replaces the previous Mobile APK across Stable and Beta.\n',
        encoding='utf-8',
    )
    sums = {path.relative_to(out).as_posix(): sha(path) for path in out.rglob('*')
            if path.is_file() and path.name != 'SHA256SUMS.json'}
    (out / 'SHA256SUMS.json').write_text(json.dumps(sums, indent=2))
    result = run('powershell.exe', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-STA', '-File',
                 out / publisher_path, '-StartupCheck')
    (report / 'PUBLISHER-CHECK.txt').write_text(result, encoding='utf-8')
    print(result.strip(), flush=True)
    entry = out / 'OPEN SPUDZWARE APK PUBLISHER.vbs'
    subprocess.Popen([r'C:\Windows\System32\wscript.exe', str(entry)],
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    print(entry, flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--channel', choices=('stable', 'beta'), default='beta')
    channel = parser.parse_args().channel
    if channel == 'stable':
        version, version_code, workspace = '0.6.4', 4047, 'mobile-stable4047'
        notes = 'Stable release of the 0.6.4 Mobile preview, based on 0.6.3.'
    else:
        version, version_code, workspace = '0.6.4-beta.1', 4046, 'mobile-prerelease4046'
        notes = 'Pre-release build based on Mobile 0.6.3 for testing the Beta update channel.'
    report = ROOT / 'Reports' / workspace
    proof = verify_build(version, version_code, report, notes)
    prepare_and_open_publisher(proof, report, notes, channel)
