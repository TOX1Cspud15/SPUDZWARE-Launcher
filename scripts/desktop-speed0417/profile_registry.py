"""Headless registry-only timing and bounded Java 25 AOT prototype. No accounts/game."""
from pathlib import Path
import json,os,subprocess,time
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-speed0417'
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
receipt=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/runtime-integrity.json'
jars=[data/r['path'] for r in json.loads(receipt.read_text())['files'] if r['path'].lower().endswith('.jar')]
java=list((data/'java/temurin-25-x64').rglob('java.exe'));assert len(java)==1
base=root/'Build/desktop-speed0417/registry-fixture';base.mkdir(parents=True,exist_ok=True)
classes=base/'classes';classes.mkdir(exist_ok=True)
tool=Path(r'D:\SPUDZWARE\TOOLS\jdk21\bin')
subprocess.run([str(tool/'javac.exe'),'--release','8','-d',str(classes),str(root/'scripts/desktop-speed0417/RegistryStartupProbe.java')],check=True,capture_output=True,timeout=30,creationflags=subprocess.CREATE_NO_WINDOW)
probe=base/'probe.jar'
subprocess.run([str(tool/'jar.exe'),'cf',str(probe),'-C',str(classes),'.'],check=True,capture_output=True,timeout=30,creationflags=subprocess.CREATE_NO_WINDOW)
classpath=os.pathsep.join(map(str,[*jars,probe]));config=base/'fixture.aotconfig';archive=base/'fixture.aot'
assert not config.exists() and not archive.exists(),'Do not repeat unchanged failed experiment'
samples=[];status='completed';reason=None
modes=[('baseline',[]),('record',['-XX:AOTMode=record','-XX:AOTConfiguration='+str(config)]),('assemble',['-XX:AOTMode=create','-XX:AOTConfiguration='+str(config),'-XX:AOTCache='+str(archive)]),('cached',['-XX:AOTMode=on','-XX:AOTCache='+str(archive)]),('baseline',[]),('cached',['-XX:AOTMode=on','-XX:AOTCache='+str(archive)])]
for mode,options in modes:
    command=[str(java[0]),'-Xms32M','-Xmx512M',*options,'-cp',classpath,'RegistryStartupProbe']
    started=time.monotonic()
    try:
        result=subprocess.run(command,cwd=base,capture_output=True,text=True,timeout=60,creationflags=subprocess.CREATE_NO_WINDOW)
        sample={'mode':mode,'wallMs':round((time.monotonic()-started)*1000),'exit':result.returncode,
                'result':[line for line in result.stdout.splitlines() if line.startswith('REGISTRY ')],
                'cacheBytes':archive.stat().st_size if archive.is_file() else 0,
                'configBytes':config.stat().st_size if config.is_file() else 0}
        if result.returncode:sample['errorTail']=(result.stderr+result.stdout)[-1500:];status='failed';reason='Headless fixture failed; production launch unchanged'
        samples.append(sample);print(json.dumps(sample),flush=True)
        if result.returncode:break
    except subprocess.TimeoutExpired:
        status='inconclusive';reason='Owned registry fixture exceeded 60 seconds; stopped only this child';break
record={'status':status,'reason':reason,'scope':'Exact existing Minecraft 26.3 Bootstrap registry initialization only in disposable cwd, no client main, account, world or graphics','samples':samples,'productionCacheCreated':False,'persistentSettingsChanged':False,'fullGameSpeedProven':False}
(report/'REGISTRY-PROFILE.json').write_text(json.dumps(record,indent=2))
print(json.dumps(record,indent=2),flush=True)
