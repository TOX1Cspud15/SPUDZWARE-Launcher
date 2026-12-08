"""Read-only isolated timing of the game's existing optional hardware library.

No launcher/profile loading, game launch, OS setting, account or hardware-value output.
Any properties apply only to this disposable Java fixture, never the user's game.
"""
from pathlib import Path
import json,os,subprocess,time
root=Path(__file__).resolve().parents[2]
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
receipt=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/runtime-integrity.json'
rows=json.loads(receipt.read_text())['files']
libraries=[data/row['path'] for row in rows if '/libraries/' in row['path'] and
           any('/'+name+'/' in row['path'] for name in ['oshi-core','jna','jna-platform','slf4j-api'])]
assert len(libraries)==4 and all(p.is_file() for p in libraries)
java=list((data/'java/temurin-25-x64').rglob('java.exe'))
assert len(java)==1
build=root/'Build/desktop-speed0415/hardware-fixture'
build.mkdir(parents=True,exist_ok=True)
classpath=os.pathsep.join(map(str,libraries))
subprocess.run([r'D:\SPUDZWARE\TOOLS\jdk21\bin\javac.exe','--release','8','-cp',classpath,'-d',str(build),str(root/'scripts/desktop-speed0415/OshiTiming.java')],check=True,capture_output=True,timeout=30)
samples=[]
for mode,args in [('default',[]),('bounded-wmi',['-Doshi.util.wmi.timeout=1000']),('pdh',['-Doshi.os.windows.hkeyperfdata=false'])]:
    start=time.monotonic()
    try:
        p=subprocess.run([str(java[0]),'-Xms16M','-Xmx256M',*args,'-cp',str(build)+os.pathsep+classpath,'OshiTiming'],capture_output=True,text=True,timeout=15)
        sample={'mode':mode,'wallMs':round((time.monotonic()-start)*1000),'exit':p.returncode,
                'stages':[line for line in p.stdout.splitlines() if line.startswith('TIMING ')],
                'missingPerflibWarning':'Perflib' in p.stderr,'settingChanged':False}
    except subprocess.TimeoutExpired:
        sample={'mode':mode,'timedOut':True,'settingChanged':False}
    samples.append(sample)
result={'scope':'Existing OSHI/JNA libraries, isolated Java fixture; only timings/error types retained','samples':samples,'gameLaunched':False,'osOrGameSettingsChanged':False}
(root/'Reports/desktop-speed0415/HARDWARE-PROFILE.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
