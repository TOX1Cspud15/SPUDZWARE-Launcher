"""Build the phone updater repair using the exact signed 4044 game and UI assets."""
from pathlib import Path
import ast
import hashlib
import shutil
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / 'Build/mobile-updater4045'
REPORT = ROOT / 'Reports/mobile-updater4045'
BASE = ROOT / 'Output/Mobile-4044/SPUDZWARE Launcher Mobile.apk'
EXPECTED = 'e2e06f90db26c53ccfd5c8d450966d790f0c250b5f8fc40b416c9d5107ade051'
release_options = {'--prerelease-4046': ('beta', 'mobile-prerelease4046'),
                   '--stable-4047': ('stable', 'mobile-stable4047'),
                   '--catalog-4048': ('catalog', 'mobile-release-catalog4048')}
selected = [flag for flag in release_options if flag in sys.argv]
assert len(selected) <= 1, 'Choose one Mobile release'
if selected:
    flag = selected[0]
    sys.argv.remove(flag)
    channel, workspace = release_options[flag]
    BUILD = ROOT / 'Build' / workspace
    REPORT = ROOT / 'Reports' / workspace
    BASE = ROOT / 'Output/Mobile-4045/SPUDZWARE Launcher Mobile.apk'
    EXPECTED = 'ac0892efd9e9705961cd9872347baae4a04b918cd93b7c970dd4989f18e341bd'
    if channel == 'catalog':
        BASE = ROOT / 'Output/Mobile-4047/SPUDZWARE Launcher Mobile.apk'
        EXPECTED = '3dca04dad663058155b65989772ca93e9e976854bd6f45f0a375dbd7ec903719'
assert shutil.disk_usage(ROOT).free > 3 * 1024**3, 'Insufficient free space for the phone build'
if '--catalog-4048' not in selected:
    assert (REPORT / 'BASELINE-CLASSES.json').is_file(), 'Record the class baseline first'
with BASE.open('rb') as stream:
    assert hashlib.file_digest(stream, 'sha256').hexdigest() == EXPECTED
BUILD.mkdir(parents=True, exist_ok=True)
assets = BUILD / 'baseline-assets'
with zipfile.ZipFile(BASE) as archive:
    names = [n for n in archive.namelist() if n.startswith('assets/') and not n.endswith('/')]
    assert len(names) == 80
    for name in names:
        dest = assets / name[7:]
        assert dest.resolve().is_relative_to(assets.resolve())
        data = archive.read(name)
        if not dest.is_file() or dest.read_bytes() != data:
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)

source = (ROOT / 'scripts/mobile-loading4041/phone-staging.gradle').read_text()
for old, new in (
    ('D:/SPUDZWARE/New/Output/SPUDZWARE-ANDROID-4040-PURPLE-HOME-SIGNED.apk', BASE.as_posix()),
    ('acb685902b06961e17d4f537ef431fb9eae847339ccde0b437e86172639fd0db', EXPECTED),
    ('D:/SPUDZWARE/New/Build/mobile-loading4041/baseline-assets', assets.as_posix()),
    ('Reports/mobile-loading4041/screenshots', (REPORT / 'screenshots').relative_to(ROOT).as_posix()),
    ('assert count==36', 'assert count==40'),
    ("t.name=='buildHostingRunner'", "['buildHostingRunner','buildPhoneDiscord'].contains(t.name)"),
):
    assert old in source
    source = source.replace(old, new)
init = BUILD / 'staging.gradle'
init.write_text(source, encoding='utf-8')

# Reuse the existing private signing runner without exporting any key material.
private = Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py')
tree = ast.parse(private.read_text(encoding='utf-8'), str(private))
roots = [node for node in tree.body if isinstance(node, ast.Assign)
         and any(isinstance(t, ast.Name) and t.id == 'ROOT' for t in node.targets)]
assert len(roots) == 1
root = roots[0]
if isinstance(root.value, ast.Call):
    root.value.args[0] = ast.Constant(str(ROOT / 'native'))
else:
    root.value = ast.Constant(str(ROOT / 'native'))


class PhoneSigning(ast.NodeTransformer):
    def visit_Constant(self, node):
        prefix = 'SPUDZWARE_QUEST_'
        if isinstance(node.value, str) and node.value.startswith(prefix) and node.value[len(prefix):] in {
            'KEYSTORE', 'KEYSTORE_PASSWORD', 'KEY_ALIAS', 'KEY_PASSWORD', 'CERT_SHA256',
        }:
            return ast.copy_location(ast.Constant(node.value.replace(prefix, 'SPUDZWARE_ANDROID_', 1)), node)
        return node


tree = PhoneSigning().visit(tree)
ast.fix_missing_locations(tree)
sys.argv = [str(private), '--init-script', str(init), *sys.argv[1:], '--stacktrace',
            '-PspudzwareVisualTests=true', '-PspudzwareQuestArm64Only=false',
            '-PspudzwareQuestNativeDiagnostics=false', '-PspudzwareQuestHeapTagging=on',
            '-Dorg.gradle.jvmargs=-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8']
if selected:
    sys.argv.append(f'-PspudzwareMobileRelease={channel}')
exec(compile(tree, str(private), 'exec'), {'__file__': str(private), '__name__': '__main__'})
