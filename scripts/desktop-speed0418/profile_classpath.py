"""Audit and compare exact existing Vanilla JAR order without launching the game."""
from pathlib import Path
import hashlib,json,os,re,subprocess,time,zipfile
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-speed0418';report.mkdir(exist_ok=True)
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
game=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/.minecraft'
metadata=json.loads((game/'launch.json').read_text())
receipt=json.loads((game.parent/'runtime-integrity.json').read_text())
rows={r['path']:r['sha256'] for r in receipt['files']}
# Match the production artifact() rules for this Windows x64 fixture by using
# only installed library entries sealed in this instance's runtime receipt.
jars=[];pins=[]
for lib in metadata['libraries']:
    artifact=lib.get('downloads',{}).get('artifact',{});relative='downloads/libraries/'+artifact.get('path','')
    if relative not in rows:continue
    path=data/relative
    with path.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==rows[relative]
    jars.append(path);pins.append({'name':lib['name'],'sha1':artifact['sha1']})
client=data/'downloads/versions/26.3/client.jar';assert str(client.relative_to(data)).replace('\\','/') in rows
with client.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==rows[client.relative_to(data).as_posix()]
with zipfile.ZipFile(client) as z:client_names=set(z.namelist())
overlaps=[]
for path in jars:
    with zipfile.ZipFile(path) as z:
        for name in sorted(client_names.intersection(z.namelist())):
            if name.endswith('/'):continue
            overlaps.append({'library':path.name,'entry':name})
unsafe=[r for r in overlaps if not(r['entry']=='META-INF/MANIFEST.MF' or re.match(r'(?i)^META-INF/(?:LICENSE|NOTICE|COPYING|DEPENDENCIES|INDEX\.LIST)',r['entry']))]
identity={'clientSha1':metadata['downloads']['client']['sha1'],'libraries':pins,'mainClass':metadata['mainClass']}
audit={'minecraft':'26.3','libraryCount':len(jars),'clientClassCount':sum(n.endswith('.class') for n in client_names),'overlaps':overlaps,'functionalOverlapFound':bool(unsafe),'identity':identity,'identitySha256':hashlib.sha256(json.dumps(identity,separators=(',',':'),sort_keys=True).encode()).hexdigest(),'scope':'Exact installed JARs compared to existing receipt; no account/session information read'}
(report/'CLASSPATH-AUDIT.json').write_text(json.dumps(audit,indent=2));print(json.dumps({k:v for k,v in audit.items() if k not in ['identity','overlaps']}),flush=True)
if unsafe:raise SystemExit('Functional resource/class overlap; preserve original order')
java=list((data/'java/temurin-25-x64').rglob('java.exe'));assert len(java)==1
base=root/'Build/desktop-speed0418/classpath-fixture';base.mkdir(parents=True,exist_ok=True)
probe=root/'Build/desktop-speed0417/registry-fixture/probe.jar';assert probe.is_file()
samples=[]
for mode in ['original','client-first','client-first','original','original','client-first']:
    classpath=os.pathsep.join(map(str,[*(jars+[client] if mode=='original' else [client]+jars),probe]))
    began=time.monotonic()
    try:
        p=subprocess.run([str(java[0]),'-Xms32M','-Xmx512M','-cp',classpath,'RegistryStartupProbe'],cwd=base,capture_output=True,text=True,timeout=20,creationflags=subprocess.CREATE_NO_WINDOW)
        sample={'mode':mode,'wallMs':round((time.monotonic()-began)*1000),'exit':p.returncode,'registryTimes':re.findall(r'REGISTRY (\d+) (\d+) (\d+)',p.stdout+p.stderr)}
        if p.returncode:sample['errorTail']=(p.stdout+p.stderr)[-1000:]
    except subprocess.TimeoutExpired:sample={'mode':mode,'timedOut':True,'ownedFixtureStopped':True}
    samples.append(sample);print(json.dumps(sample),flush=True)
    if sample.get('timedOut') or sample.get('exit'):break
record={'scope':'Same verified JAR bytes, Java25, JVM flags and headless registry workload; only classpath order differs; no game main/account/world/graphics','samples':samples,'gameLaunched':False,'persistentSettingsChanged':False,'fullLaunchImprovementProven':False}
(report/'CLASSPATH-PROFILE.json').write_text(json.dumps(record,indent=2))
print(json.dumps(record,indent=2),flush=True)
