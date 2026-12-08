"""Compare two supported Java 25 options in the headless registry fixture only."""
from pathlib import Path
import json,os,re,subprocess,time
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-speed0417'
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
receipt=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/runtime-integrity.json'
jars=[data/r['path'] for r in json.loads(receipt.read_text())['files'] if r['path'].lower().endswith('.jar')]
java=list((data/'java/temurin-25-x64').rglob('java.exe'));assert len(java)==1
base=root/'Build/desktop-speed0417/registry-fixture';probe=base/'probe.jar';assert probe.is_file()
classpath=os.pathsep.join(map(str,[*jars,probe]))
choices={'default':[],'two-compilers':['-XX:CICompilerCount=2'],'compact-headers':['-XX:+UseCompactObjectHeaders']}
samples=[]
for mode in ['default','two-compilers','compact-headers','two-compilers','default','compact-headers']:
    began=time.monotonic()
    try:
        p=subprocess.run([str(java[0]),'-Xms32M','-Xmx512M',*choices[mode],'-cp',classpath,'RegistryStartupProbe'],cwd=base,capture_output=True,text=True,timeout=20,creationflags=subprocess.CREATE_NO_WINDOW)
        sample={'mode':mode,'wallMs':round((time.monotonic()-began)*1000),'exit':p.returncode,'registryTimes':re.findall(r'REGISTRY (\d+) (\d+) (\d+)',p.stdout+p.stderr)}
        if p.returncode:sample['errorTail']=(p.stdout+p.stderr)[-800:]
    except subprocess.TimeoutExpired:sample={'mode':mode,'timedOut':True,'ownedFixtureStopped':True}
    samples.append(sample);print(json.dumps(sample),flush=True)
    if sample.get('timedOut'):break
record={'scope':'Headless registry initialization in disposable directory; same Java25 and public game/library JARs; no game main, account, world or graphics','samples':samples,'productionOptionsChanged':False,'gameSpeedProven':False,'gameplayCompatibilityProven':False}
(report/'STARTUP-TUNING.json').write_text(json.dumps(record,indent=2))
print(json.dumps(record,indent=2),flush=True)
