"""Isolate native platform SDKs in separate single-worker Gradle invocations."""
from pathlib import Path
import os,sys,json,subprocess,time,datetime,re,shutil
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';records=json.loads((dest/'COMPONENT_SOURCES.json').read_text());requested=sys.argv[1:]
assert requested,'Pass explicit source:platform pairs'
env=dict(os.environ,JAVA_HOME='D:/SPUDZWARE/TOOLS/jdk21');env['PATH']=env['JAVA_HOME']+'/bin;'+env['PATH'];results=[];stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ')
for pair in requested:
    game,platform=pair.split(':');assert platform in ['fabric','forge','neoforge'];record=next(x for x in records if x['minecraftSource']==game);source=Path(record['source']);assert shutil.disk_usage(root).free>3*1024**3
    settings=source/'settings.gradle';properties=source/'gradle.properties';before_settings=settings.read_text();before_properties=properties.read_text()
    selected=before_settings
    for name in ['fabric','forge','neoforge']:
        selected=re.sub(r'(?m)^include\("'+name+r'"\)\s*$','',selected)
    selected+='\ninclude("'+platform+'")\n';settings.write_text(selected);properties.write_text(re.sub(r'(?m)^enabled_platforms=.*$','enabled_platforms='+platform,before_properties))
    log=dest/('PLATFORM_'+game+'-'+platform+'-'+stamp+'.log');start=time.monotonic();code=None
    command=['D:/SPUDZWARE/TOOLS/gradle-8.11.1/bin/gradle.bat','--no-daemon','--no-parallel','--max-workers=1','--console=plain','-Dfabric.loom.ci=true','-Dorg.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8',':'+platform+':remapJar','--stacktrace']
    try:
        with log.open('wb') as output:
            process=subprocess.Popen(command,cwd=source,env=env,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
            (dest/'LIVE_PLATFORM_BUILD.json').write_text(json.dumps({'minecraft':game,'platform':platform,'pid':process.pid,'source':str(source),'log':str(log)},indent=2))
            while process.poll() is None:
                if shutil.disk_usage(root).free<768*1024**2 or time.monotonic()-start>900:
                    code='STOPPED_LOW_DISK' if shutil.disk_usage(root).free<768*1024**2 else 'BOUNDED_BUILD_TIMEOUT';subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True);break
                time.sleep(2)
            if code is None:code=process.returncode
    finally:settings.write_text(before_settings);properties.write_text(before_properties)
    item={'minecraft':game,'platform':platform,'exitCode':code,'seconds':round(time.monotonic()-start,1),'source':str(source),'sourceCommit':record['commit'],'log':str(log),'jars':[str(x) for x in (source/platform/'build/libs').glob('*.jar')],'headsetTested':False}
    results.append(item);(dest/('PLATFORM_RESULTS-'+stamp+'.json')).write_text(json.dumps(results,indent=2));print(game,platform,'exit',code,flush=True)
