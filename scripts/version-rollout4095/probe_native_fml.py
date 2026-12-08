"""Bounded upstream platform build probe. Output is never accepted as a runtime automatically."""
from pathlib import Path
import datetime, json, os, subprocess, time, shutil, re, sys

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'Build/version-rollout4095/quest-vivecraft-1.21.10'
REPORT=ROOT/'Reports/version-rollout4095'
package = sys.argv[1:] == ['--package']
if sys.argv[1:] and not package:
    raise SystemExit('Use no arguments for compilation or --package for upstream remapped jars.')
if shutil.disk_usage(ROOT).free<(1024**3 if package else 2*1024**3):
    raise SystemExit('Native SDK build deferred: at least 2 GiB free working space is required. No runtime change made.')
settings=SOURCE/'settings.gradle'
original=settings.read_text()
if 'include("forge")' not in original:
    settings.write_text(original+'\ninclude("forge")\ninclude("neoforge")\n')
properties=SOURCE/'gradle.properties'
original=properties.read_text()
properties.write_text(re.sub(r'(?m)^enabled_platforms=.*$', 'enabled_platforms=fabric,forge,neoforge', original))
env=dict(os.environ,JAVA_HOME='D:/SPUDZWARE/TOOLS/jdk21')
env['PATH']=env['JAVA_HOME']+'/bin;'+env['PATH']
heap='1024m' if package else '512m'
command=['D:/SPUDZWARE/TOOLS/gradle-8.11.1/bin/gradle.bat', '--no-daemon','--no-parallel','--max-workers=1',
         '-Dfabric.loom.ci=true',
         f'-Dorg.gradle.jvmargs=-Xmx{heap} -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2',
         *([':forge:remapJar', ':neoforge:remapJar'] if package else [':forge:compileJava', ':neoforge:compileJava']), '--stacktrace']
stamp=datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
kind='PACKAGE' if package else 'BUILD'
log=REPORT/f'NATIVE_FML_1.21.10_{kind}-{stamp}.log'
started_at=datetime.datetime.now(datetime.timezone.utc).isoformat()
start=time.monotonic()
with log.open('wb') as output:
    process=subprocess.Popen(command,cwd=SOURCE,env=env,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    result=None
    while process.poll() is None:
        if shutil.disk_usage(ROOT).free<512*1024**2 or time.monotonic()-start>12*60:
            result='STOPPED_LOW_DISK' if shutil.disk_usage(ROOT).free<512*1024**2 else 'BOUNDED_BUILD_TIMEOUT'
            # This is exclusively the build tree created above, never a game/device process.
            subprocess.run(['taskkill.exe','/PID',str(process.pid),'/T','/F'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,creationflags=subprocess.CREATE_NO_WINDOW)
            break
        time.sleep(3)
    if result is None:result=process.returncode
(REPORT/f'NATIVE_FML_1.21.10_{kind}-{stamp}.json').write_text(json.dumps({'source':str(SOURCE), 'tasks': command[-3:-1], 'startedAt':started_at, 'endedAt':datetime.datetime.now(datetime.timezone.utc).isoformat(),
    'exitCode':result,'maxHeap':heap,'seconds':round(time.monotonic()-start,2),'log':str(log),'runtimeAccepted':False,
    'scope':'Host source compilation probe only; no Android processor or game execution, no device changes.'},indent=2))
print('Native source build probe finished: '+str(result))
