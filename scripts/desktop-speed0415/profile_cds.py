"""Probe supported dynamic CDS with a separate class-link fixture, never a game launch."""
from pathlib import Path
import json,os,subprocess,time
root=Path(__file__).resolve().parents[2]
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
receipt=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/runtime-integrity.json'
rows=json.loads(receipt.read_text())['files']
jars=[data/row['path'] for row in rows if row['path'].lower().endswith('.jar')]
client=[p for p in jars if '/versions/' in p.as_posix()]
assert len(client)==1 and all(p.is_file() for p in jars)
java=list((data/'java/temurin-25-x64').rglob('java.exe'));assert len(java)==1
base=root/'Build/desktop-speed0415/cds-fixture';base.mkdir(parents=True,exist_ok=True)
classes=base/'classes';classes.mkdir(exist_ok=True)
tool=Path(r'D:\SPUDZWARE\TOOLS\jdk21\bin')
subprocess.run([str(tool/'javac.exe'),'--release','8','-d',str(classes),str(root/'scripts/desktop-speed0415/ClassArchiveProbe.java')],check=True,capture_output=True,timeout=30)
probe=base/'probe.jar'
subprocess.run([str(tool/'jar.exe'),'cf',str(probe),'-C',str(classes),'.'],check=True,capture_output=True,timeout=30)
classpath=os.pathsep.join(map(str,[*jars,probe]))
archive=base/'app.jsa'
assert not archive.exists(), 'Retain an existing experiment; use a new directory for changed fixtures'
options=['-Xshare:auto','-XX:+AutoCreateSharedArchive','-XX:SharedArchiveFile='+str(archive)]
samples=[]
for mode in ['baseline','train','cached','baseline','cached','baseline','cached']:
    start=time.monotonic()
    command=[str(java[0]),'-Xms64M','-Xmx256M',*(options if mode!='baseline' else []),'-cp',classpath,'ClassArchiveProbe',str(client[0])]
    try:
        result=subprocess.run(command,capture_output=True,text=True,timeout=30)
    except subprocess.TimeoutExpired:
        report={'status':'inconclusive','scope':'Isolated class-link fixture only; no game launch',
                'completedSamples':samples,'timedOutMode':mode,'deadlineSeconds':30,
                'ownedChildStopped':True,'settingsChanged':False,'productionArchiveCreated':False}
        (root/'Reports/desktop-speed0415/CDS-PROFILE.json').write_text(json.dumps(report,indent=2))
        print(json.dumps(report,indent=2))
        raise SystemExit(1)
    samples.append({'mode':mode,'wallMs':round((time.monotonic()-start)*1000),'exit':result.returncode,
                    'result':[line for line in result.stdout.splitlines() if line.startswith('PROBE ')],
                    'archiveExists':archive.is_file(),'archiveBytes':archive.stat().st_size if archive.is_file() else 0})
    assert result.returncode==0, result.stderr[-2000:]
assert archive.is_file()
# Corrupt only this disposable fixture archive. -Xshare:auto must preserve normal startup.
archive.write_bytes(b'invalid disposable archive')
result=subprocess.run([str(java[0]),'-Xms64M','-Xmx256M',*options,'-cp',classpath,'ClassArchiveProbe',str(client[0])],capture_output=True,text=True,timeout=30)
report={'scope':'Existing game/libraries read only; class linking with initialize=false, never Minecraft main',
        'samples':samples,'corruptFixtureArchiveExit':result.returncode,
        'gameLaunched':False,'settingsChanged':False,'productionArchiveCreated':False}
(root/'Reports/desktop-speed0415/CDS-PROFILE.json').write_text(json.dumps(report,indent=2))
print(json.dumps(report,indent=2))
