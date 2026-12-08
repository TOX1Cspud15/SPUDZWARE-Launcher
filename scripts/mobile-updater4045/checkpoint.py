"""Record the 4044 source and compiled-class baseline before the updater edit."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
REPORT = ROOT / 'Reports/mobile-updater4045'
BUILD = ROOT / 'Build/mobile-hosting4020'
SHARED = 'native/shared/src/main/java/net/spudzware/nativecore/update/'
SOURCES = (
    SHARED + 'UpdatePolicy.java',
    SHARED + 'LauncherUpdateClient.java',
    'native/android/build.gradle',
    'native/android/src/main/java/net/spudzware/launcher/mobile/LauncherActivity.java',
    'native/android/src/visualTest/java/net/spudzware/nativecore/update/LauncherUpdate4043Test.java',
    'native/shared/src/test/java/net/spudzware/nativecore/update/UpdatePolicyTest.java',
    'serverpc/updater/publisher/SPUDZWARE-APK-Publisher.ps1',
)


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def classes():
    result = {}
    for project in ('android', 'shared'):
        base = BUILD / project / 'intermediates'
        folder = base / 'javac/release/compileReleaseJavaWithJavac/classes'
        if folder.exists():
            for path in folder.rglob('*.class'):
                result[project + '/' + path.relative_to(folder).as_posix()] = sha(path)
        else:
            with zipfile.ZipFile(base / 'compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar') as archive:
                for name in archive.namelist():
                    if name.endswith('.class'):
                        result[project + '/' + name] = hashlib.sha256(archive.read(name)).hexdigest()
    return result


if __name__ == '__main__':
    REPORT.mkdir(parents=True, exist_ok=True)
    out = REPORT / 'BASELINE-CLASSES.json'
    assert not out.exists(), 'Preserve the original class baseline'
    assert 'versionCode 4044;' in (ROOT / 'native/android/build.gradle').read_text()
    prior = ROOT / 'Reports/mobile-startup4044-pc116'
    evidence = json.loads((prior / 'mobile-VERIFIED.json').read_text())
    assert evidence['versionCode'] == 4044 and sha(Path(evidence['artifact'])) == evidence['sha256']
    current = classes()
    assert len(current) == evidence['protectedProductionClassesUnchanged'] + len(evidence['changedClasses']) + len(evidence['newClasses']), len(current)
    for name in SOURCES:
        target = REPORT / 'before' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / name, target)
    shutil.copy2(prior / 'UPDATER-FAILURE-INSPECTION.json', REPORT / 'LIVE-4044-METADATA.json')
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    (REPORT / 'SOURCE-BASELINE.json').write_text(json.dumps({'commit': head, 'files': {name: sha(ROOT / name) for name in SOURCES}}, indent=2))
    out.write_text(json.dumps(current, indent=2, sort_keys=True))
    print(f'Recorded delivered 4044 APK and {len(current)} compiled classes.')
