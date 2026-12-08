"""Reproduce the reported Java 17 module conflict from the installed pack without launching it."""
from pathlib import Path
import hashlib
import json
import os
import subprocess

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-forge117'
app = Path(os.environ['LOCALAPPDATA']) / 'net.spudzware.launcher'
instance = app / 'instances/4d8eaf3e-6886-4ae2-a2be-b2e525b1626f'
cfg = json.loads((instance / 'instance.json').read_text(encoding='utf-8'))
assert (cfg['minecraft'], cfg['loader'], cfg['loader_version']) == ('1.19.2', 'forge', '43.4.0')
launch = instance / '.minecraft/launch.json'
profile = json.loads(launch.read_text(encoding='utf-8'))
assert profile['mainClass'] == 'cpw.mods.bootstraplauncher.BootstrapLauncher'
ignores = [a.removeprefix('-DignoreList=') for a in profile['arguments']['jvm'] if isinstance(a, str) and a.startswith('-DignoreList=')]
assert len(ignores) == 1
original = ignores[0].replace('${version_name}', cfg['minecraft'])
assert '1.19.2.jar' in original.split(',') and 'client.jar' not in original.split(',')
fixed = original + ',client.jar'
libs = app / 'downloads/libraries'
forge_client = libs / 'net/minecraft/client/1.19.2-20220805.130853'
zoom = instance / '.minecraft/mods/justzoom_forge_2.1.1_MC_1.19.2.jar'
if not zoom.is_file():
    # A disabled mod remains the same readable archive. Leave its enabled state alone.
    zoom = zoom.with_name(zoom.name + '.disabled')
files = [app / 'downloads/versions/1.19.2/client.jar', forge_client / 'client-1.19.2-20220805.130853-srg.jar',
         forge_client / 'client-1.19.2-20220805.130853-extra.jar', zoom]
modules = [libs / 'cpw/mods/securejarhandler/2.1.4/securejarhandler-2.1.4.jar']
modules += [libs / f'org/ow2/asm/{name}/9.7/{name}-9.7.jar' for name in ('asm', 'asm-commons', 'asm-tree', 'asm-analysis', 'asm-util')]
assert all(p.is_file() for p in files + modules), [str(p) for p in files + modules if not p.is_file()]
java = root.parent / 'TOOLS/jdk17/bin/java.exe'
args = [str(java), '-Xmx128m', '--add-opens', 'java.base/java.lang.invoke=ALL-UNNAMED', '--add-opens',
        'java.base/java.util.jar=ALL-UNNAMED', '--add-exports', 'java.base/sun.security.util=ALL-UNNAMED',
        '-cp', os.pathsep.join(map(str, modules)), str(Path(__file__).with_name('ForgeModuleProbe.java')),
        *map(str, files), original, fixed]
result = subprocess.run(args, cwd=root, capture_output=True, text=True, timeout=30)
(report / 'FORGE-MODULE-PROBE.log').write_text(result.stdout + result.stderr, encoding='utf-8')
if result.returncode:
    print(result.stdout + result.stderr)
    raise SystemExit(result.returncode)


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


assert 'After: Java 17 resolves' in result.stdout
(report / 'FORGE-MODULE-PROBE.json').write_text(json.dumps({
    'passed': True, 'minecraft': cfg['minecraft'], 'forge': cfg['loader_version'], 'profileSha256': sha(launch),
    'artifacts': {path.name: sha(path) for path in files + modules}, 'originalExclusions': original,
    'correctedExclusions': fixed, 'realArchives': True, 'executedPackCode': False, 'gameplayTested': False,
    'observed': result.stdout.strip().splitlines(),
}, indent=2))
print(result.stdout.strip())
