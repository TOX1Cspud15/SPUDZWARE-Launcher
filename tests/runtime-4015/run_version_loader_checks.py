"""Bounded host checks using the actual Gradle-compiled production classes."""
import json, os, re, subprocess, time
from pathlib import Path

source = Path(__file__).resolve().parents[2]
workspace = source.parent
logs = source / 'tests/runtime-4015'
tools = workspace / 'tools4013'
classes = source / 'native/shared/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes'
out = workspace / 'version-loader-check-classes'
out.mkdir(exist_ok=True)
if not (classes / 'net/spudzware/nativecore/runtime/vr/SpudzwareVrRuntime.class').is_file():
    raise SystemExit('Current production classes have not been compiled')
paths = subprocess.check_output(['rg', '--files', str(tools/'gradle-cache/caches/modules-2/files-2.1'), '-g', '*.jar'], text=True).splitlines()
runtime = [p for p in paths if re.search(r'/(okhttp-4\.12\.0|okio-jvm-[^/]+|kotlin-stdlib-[^/]+|commons-compress-1\.27\.1|xz-1\.10)\.jar$', p)]
dependencies = [workspace/'runtime-check-deps'/n for n in ['junit-4.13.2.jar', 'hamcrest-core-1.3.jar', 'json-20250517.jar']]
classpath = os.pathsep.join(map(str, [*dependencies, *runtime, classes, tools/'sdk/platforms/android-35/android.jar']))
records = []

def run(label, command, deadline):
    start = time.monotonic()
    with (logs/(label+'.log')).open('w') as log:
        try:
            result = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, timeout=deadline, cwd=source)
            code = result.returncode
            status = 'PASSED' if code == 0 else 'FAILED'
        except subprocess.TimeoutExpired:
            code, status = None, 'TIMED_OUT'
    record = dict(label=label, status=status, exitCode=code, seconds=round(time.monotonic()-start, 2), deadlineSeconds=deadline)
    records.append(record)
    (logs/'focused-host-checks.json').write_text(json.dumps(records, indent=2))
    print(json.dumps(record), flush=True)
    if status != 'PASSED':
        print((logs/(label+'.log')).read_text()[-6000:])
        raise SystemExit(1)

run('compile-version-loader-checks', [str(tools/'jdk/bin/javac'), '-cp', classpath, '-d', str(out), str(source/'native/shared/src/test/java/net/spudzware/nativecore/MultiVersionBrowseTest.java'), str(source/'native/shared/src/test/java/net/spudzware/nativecore/runtime/MultiLoaderResolverTest.java')], 20)
classpath = str(out) + os.pathsep + classpath
run('version-loader-policy-tests', [str(tools/'jdk/bin/java'), '-Dspudzware.project.root='+str(source), '-cp', classpath, 'org.junit.runner.JUnitCore', 'net.spudzware.nativecore.MultiVersionBrowseTest', 'net.spudzware.nativecore.runtime.MultiLoaderResolverTest'], 30)
