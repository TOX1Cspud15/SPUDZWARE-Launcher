"""Verify a catalog APK against the signed previous build before delivery."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
SDK = Path.home() / 'AppData/Local/Android/Sdk/build-tools/35.0.0'
JAVA = ROOT.parent / 'TOOLS/jdk17/bin/java.exe'
CERT = 'fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'


def run(*args):
    return subprocess.check_output([str(value) for value in args], encoding='utf-8', stderr=subprocess.STDOUT)


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def payload(apk, prefix):
    return {name: hashlib.sha256(apk.read(name)).hexdigest() for name in apk.namelist()
            if name.startswith(prefix) and not name.endswith('/')}


def manifest_without_version(apk):
    text = run(SDK / 'aapt2.exe', 'dump', 'xmltree', '--file', 'AndroidManifest.xml', apk)
    return [line for line in text.splitlines() if 'res/android:versionCode(' not in line and 'res/android:versionName(' not in line]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('platform', choices=['android', 'quest'])
    parser.add_argument('--tool-grip', action='store_true', help='Verify Quest 4133 against Quest 4132')
    args = parser.parse_args()
    phone = args.platform == 'android'
    if phone and args.tool_grip:
        parser.error('--tool-grip requires the quest platform')
    if phone:
        folder, version, code, package, prior = 'Mobile', '0.6.5', 4048, 'mobile', 4047
        base_proof = ROOT / 'Reports/mobile-stable4047/VERIFIED.json'
        build = ROOT / 'Build/mobile-hosting4020'
        workspace = 'mobile-release-catalog4048'
        suite = 'net.spudzware.nativecore.update.LauncherUpdate4043Test'
    elif args.tool_grip:
        folder, version, code, package, prior = 'Meta', '0.7.21', 4133, 'quest', 4132
        base_proof = ROOT / 'Reports/quest-release-catalog4132/VERIFIED.json'
        build = ROOT / 'Build/quest-living4111/launcher'
        workspace = 'quest-tool-grip4133'
        suite = 'net.spudzware.launcher.quest.QuestUpdates4113Test'
    else:
        folder, version, code, package, prior = 'Meta', '0.7.20', 4132, 'quest', 4131
        base_proof = ROOT / 'Reports/quest-forge-client4131/VERIFIED.json'
        build = ROOT / 'Build/quest-living4111/launcher'
        workspace = 'quest-release-catalog4132'
        suite = 'net.spudzware.launcher.quest.QuestUpdates4113Test'
    project = 'android' if phone else 'quest'
    name = f'SPUDZWARE Launcher {folder}.apk'
    base = ROOT / f'Output/{folder}-{prior}' / name
    apk = build / project / f'outputs/apk/release/{project}-release.apk'
    report = ROOT / 'Reports' / workspace
    report.mkdir(parents=True, exist_ok=True)
    assert sha(base) == json.loads(base_proof.read_text(encoding='utf-8-sig'))['sha256'], 'Baseline APK changed'
    counts = {}
    with ZipFile(base) as old, ZipFile(apk) as new:
        assert new.testzip() is None
        for prefix in ('assets/', 'lib/', 'res/'):
            baseline = payload(old, prefix)
            assert baseline == payload(new, prefix), f'Unexpected change in {prefix}'
            counts[prefix] = len(baseline)
        assert old.read('resources.arsc') == new.read('resources.arsc'), 'Resources table changed'
    assert manifest_without_version(base) == manifest_without_version(apk), 'App manifest or permissions changed'
    signed = run(JAVA, '-Xmx128m', '-jar', SDK / 'lib/apksigner.jar', 'verify', '--verbose', '--print-certs', apk)
    assert f'Signer #1 certificate SHA-256 digest: {CERT}' in signed and 'Number of signers: 1' in signed
    badging = run(SDK / 'aapt2.exe', 'dump', 'badging', apk)
    assert f"name='net.spudzware.launcher.{package}' versionCode='{code}' versionName='{version}'" in badging
    run(SDK / 'zipalign.exe', '-c', '4', apk)
    (report / 'SIGNATURE.txt').write_text(signed, encoding='utf-8')
    (report / 'BADGING.txt').write_text(badging, encoding='utf-8')
    passed = 0
    suites = [('shared', 'net.spudzware.nativecore.update.UpdatePolicyTest'), (project, suite)]
    if args.tool_grip:
        suites += [('shared', 'net.spudzware.nativecore.runtime.vr.QuestToolGripTest'),
                   ('shared', 'net.spudzware.nativecore.runtime.QuestRuntimeComponentUpgradeTest')]
    for module, test in suites:
        result = build / module / f'test-results/testReleaseUnitTest/TEST-{test}.xml'
        counts_for_suite = ET.parse(result).getroot().attrib
        assert all(counts_for_suite[key] == '0' for key in ('failures', 'errors', 'skipped'))
        passed += int(counts_for_suite['tests'])
        shutil.copy2(result, report / result.name)

    out = ROOT / f'Output/{folder}-{code}'
    out.mkdir(exist_ok=True)
    artifact = out / name
    digest = sha(apk)
    if artifact.exists():
        assert sha(artifact) == digest, 'Preserve the existing delivered APK'
    else:
        shutil.copy2(apk, artifact)
    assert sha(artifact) == digest
    notes = 'Launcher updates use the shared SPUDZWARE release catalog. Review release notes and approve verified updates in the system installer.'
    if args.tool_grip:
        notes = 'Pickaxes, axes, and other standard tools now use the same hand-aligned grip as swords in Quest VR.'
    (out / 'RELEASE-NOTES.txt').write_text(notes + '\n', encoding='utf-8')
    (out / 'SHA256SUMS.txt').write_text(f'{digest}  {name}\n', encoding='utf-8')
    proof = {'version': version, 'versionCode': code, 'artifact': str(artifact), 'sha256': digest,
             'size': artifact.stat().st_size, 'signerSha256': CERT, 'unchangedPayload': counts,
             'manifestOnlyVersionChanged': True, 'passedTests': passed, 'installed': False, 'published': False}
    (report / 'VERIFIED.json').write_text(json.dumps(proof, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(proof))


if __name__ == '__main__':
    main()
