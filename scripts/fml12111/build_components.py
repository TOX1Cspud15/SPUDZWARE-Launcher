"""Build only the pinned 1.21.11 upstream FML modules; never launch a game."""
from pathlib import Path
import datetime, difflib, hashlib, json, os, shutil, subprocess, time, zipfile

R = Path(__file__).resolve().parents[2]
D = R / 'Reports/fml12111'
source = json.loads((D / 'QC_SOURCE_PREPARATION.json').read_text())
S = Path(source['sourcePath'])
assert S.resolve().is_relative_to((R / 'Build/fml12111').resolve())
assert hashlib.file_digest(Path(source['sourceArchive']).open('rb'), 'sha256').hexdigest() == source['sha256']
if shutil.disk_usage(R).free < 2 * 1024**3:
    raise SystemExit('Build needs at least 2 GiB free; source and runtime unchanged.')

# The common and Fabric projects already use the real Android OpenXR binding.
# FML's existing declarations are commented out upstream: enable that same binding
# for FML compilation and its self-contained Java bundle. No game code is edited.
changes = []
with zipfile.ZipFile(source['sourceArchive']) as z:
    prefix = z.namelist()[0].split('/')[0] + '/'
    for loader in ['forge', 'neoforge']:
        name = loader + '/build.gradle'
        original = z.read(prefix + name).decode()
        modified = original.replace('//forgeRuntimeLibrary("QuestCraftPlusPlus:', 'forgeRuntimeLibrary("QuestCraftPlusPlus:').replace('//bundle("QuestCraftPlusPlus:', 'bundle("QuestCraftPlusPlus:')
        assert modified != original
        (S / name).write_text(modified)
        changes.extend(difflib.unified_diff(original.splitlines(True), modified.splitlines(True), fromfile='a/' + name, tofile='b/' + name))
(D / 'BUILD-ONLY.patch').write_text(''.join(changes))
env = dict(os.environ, JAVA_HOME='D:/SPUDZWARE/TOOLS/jdk21')
env['PATH'] = env['JAVA_HOME'] + '/bin;' + env['PATH']
command = ['D:/SPUDZWARE/TOOLS/gradle-8.11.1/bin/gradle.bat', '--no-daemon', '--no-parallel', '--max-workers=1', '-Dfabric.loom.ci=true', '-Dorg.gradle.jvmargs=-Xmx1024m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2', ':forge:remapJar', ':neoforge:remapJar', '--stacktrace']
stamp = datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
log = D / ('BUILD-' + stamp + '.log')
start = time.monotonic()
minimum = shutil.disk_usage(R).free
with log.open('wb') as output:
    process = subprocess.Popen(command, cwd=S, env=env, stdout=output, stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW)
    print(json.dumps(dict(ownedBuildPid=process.pid, log=str(log))), flush=True)
    reason = None
    while process.poll() is None:
        free = shutil.disk_usage(R).free
        minimum = min(free, minimum)
        if free < 640 * 1024**2 or time.monotonic() - start > 20 * 60:
            reason = 'LOW_DISK' if free < 640 * 1024**2 else 'BOUNDED_TIMEOUT'
            subprocess.run(['taskkill.exe', '/PID', str(process.pid), '/T', '/F'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=subprocess.CREATE_NO_WINDOW)
            break
        time.sleep(3)
    result = reason if reason else process.returncode
record = dict(source=source, sourcePatch=str(D / 'BUILD-ONLY.patch'), result=result, seconds=round(time.monotonic() - start, 2), minimumFreeBytes=minimum, log=str(log), scope='Host native FML source compilation/remapping only; no installation, Android processor, JVM game launch or physical verification.')
(D / ('BUILD-' + stamp + '.json')).write_text(json.dumps(record, indent=2))
print(json.dumps(record, indent=2), flush=True)
raise SystemExit(0 if result == 0 else 1)
