"""Serial, bounded builds of genuine upstream Fabric/Forge/NeoForge modules."""
from pathlib import Path
import os,subprocess,json,datetime,time,shutil,re,sys,difflib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';records=json.loads((dest/'COMPONENT_SOURCES.json').read_text())
selected=sys.argv[1:] or ['1.21.4','1.21.1','1.21.5','1.21.8']
state=[];stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ')
for game in selected:
    if shutil.disk_usage(root).free<4*1024**3:raise RuntimeError('Native component build requires4GiB working space; no protected data removed')
    record=next(r for r in records if r['minecraftSource']==game);source=Path(record['source'])
    patches=[];modules=record.get('buildModules',['fabric','forge','neoforge'])
    for name in ['settings.gradle','gradle.properties']:
        path=source/name;before=path.read_text();after=before
        if name=='settings.gradle':
            for module in ['forge','neoforge']:
                assert (source/module/'build.gradle').is_file()
                if module not in modules:after=re.sub(r'(?m)^include\("'+module+r'"\)\s*$','',after)
                elif f'include("{module}")' not in after:after+='\ninclude("'+module+'")\n'
        else:after=re.sub(r'(?m)^enabled_platforms=.*$','enabled_platforms='+','.join(modules),after)
        if after!=before:path.write_text(after);patches+=difflib.unified_diff(before.splitlines(True),after.splitlines(True),fromfile='a/'+name,tofile='b/'+name)
    if patches:(dest/('SOURCE_BUILD_ONLY_'+game+'.patch')).write_text(''.join(patches))
    env=dict(os.environ,JAVA_HOME='D:/SPUDZWARE/TOOLS/jdk21');env['PATH']=env['JAVA_HOME']+'/bin;'+env['PATH']
    command=['D:/SPUDZWARE/TOOLS/gradle-8.11.1/bin/gradle.bat','--no-daemon','--no-parallel','--max-workers=1','--console=plain','-Dfabric.loom.ci=true','-Dorg.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8',*record.get('buildTasks',[':fabric:remapJar',':forge:remapJar',':neoforge:remapJar']),'--stacktrace']
    log=dest/('NATIVE_'+game+'-'+stamp+'.log');start=time.monotonic();result=None
    with log.open('wb') as output:
        process=subprocess.Popen(command,cwd=source,env=env,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
        (dest/'LIVE_NATIVE_BUILD.json').write_text(json.dumps({'minecraft':game,'pid':process.pid,'log':str(log),'source':str(source),'startedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()},indent=2))
        while process.poll() is None:
            if shutil.disk_usage(root).free<768*1024**2 or time.monotonic()-start>900:
                result='STOPPED_LOW_DISK' if shutil.disk_usage(root).free<768*1024**2 else 'BOUNDED_BUILD_TIMEOUT'
                subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True);break
            time.sleep(2)
        if result is None:result=process.returncode
    item={'minecraft':game,'commit':record['commit'],'source':str(source),'exitCode':result,'seconds':round(time.monotonic()-start,1),'log':str(log),'headsetVerified':False,'jars':[str(p) for p in (source/'build/libs').glob('*.jar')]}
    state.append(item);(dest/('NATIVE_RESULTS-'+stamp+'.json')).write_text(json.dumps(state,indent=2));print(game,'native modules exit',result,flush=True)
print('Serial component build pass complete; no APK or device installation',flush=True)
