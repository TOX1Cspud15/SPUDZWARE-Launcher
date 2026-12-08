"""Bounded changed-fixture class-cache experiment, never a real game launch."""
from pathlib import Path
import hashlib,json,os,subprocess,time
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-speed0417'
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
receipt=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/runtime-integrity.json'
rows=json.loads(receipt.read_text())['files']
jars=[data/row['path'] for row in rows if row['path'].lower().endswith('.jar')]
client=[p for p in jars if '/versions/' in p.as_posix()]
assert len(client)==1 and all(p.is_file() for p in jars)
java=list((data/'java/temurin-25-x64').rglob('java.exe'));assert len(java)==1
base=root/'Build/desktop-speed0417/class-cache-fixture';base.mkdir(parents=True,exist_ok=True)
classes=base/'classes';classes.mkdir(exist_ok=True)
tool=Path(r'D:\SPUDZWARE\TOOLS\jdk21\bin')
subprocess.run([str(tool/'javac.exe'),'--release','8','-d',str(classes),str(root/'scripts/desktop-speed0417/ClassCacheProbe.java')],check=True,capture_output=True,timeout=30,creationflags=subprocess.CREATE_NO_WINDOW)
probe=base/'probe.jar'
subprocess.run([str(tool/'jar.exe'),'cf',str(probe),'-C',str(classes),'.'],check=True,capture_output=True,timeout=30,creationflags=subprocess.CREATE_NO_WINDOW)
classpath=os.pathsep.join(map(str,[*jars,probe]));archive=base/'fixture.jsa'
assert not archive.exists(),'Keep previous experiment; do not repeat unchanged'
options=['-Xshare:auto','-XX:+AutoCreateSharedArchive','-XX:SharedArchiveFile='+str(archive)]
samples=[];status='completed';reason=None
for mode in ['baseline','train','cached','baseline','cached']:
    start=time.monotonic()
    command=[str(java[0]),'-Xms32M','-Xmx192M',*(options if mode!='baseline' else []),'-cp',classpath,'ClassCacheProbe',str(client[0])]
    try:
        result=subprocess.run(command,capture_output=True,text=True,timeout=60,creationflags=subprocess.CREATE_NO_WINDOW)
        sample={'mode':mode,'wallMs':round((time.monotonic()-start)*1000),'exit':result.returncode,
                'result':[line for line in result.stdout.splitlines() if line.startswith('PROBE ')],
                'archiveExists':archive.is_file(),'archiveBytes':archive.stat().st_size if archive.is_file() else 0,
                'archiveWarning':any('archive' in line.lower() for line in result.stderr.splitlines())}
        samples.append(sample);print(json.dumps(sample),flush=True)
        if result.returncode:status='failed';reason='Fixture process failed';break
    except subprocess.TimeoutExpired:
        status='inconclusive';reason='Owned fixture exceeded 60-second limit; only fixture was stopped';break
record={'status':status,'reason':reason,'scope':'500 client classes linked with initialize=false using exact existing game libraries; never Minecraft main','samples':samples,'productionArchiveCreated':False,'gameSettingsChanged':False,'accountsRead':False,'fullGameSpeedProven':False}
(report/'CLASS-CACHE-PROFILE.json').write_text(json.dumps(record,indent=2))
print(json.dumps(record,indent=2),flush=True)
