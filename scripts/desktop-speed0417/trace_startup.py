"""Observe the selected game's startup threads; never launch/stop a game or read args."""
from pathlib import Path
import json,os,re,subprocess,time
root=Path(__file__).resolve().parents[2]
report=root/'Reports/desktop-speed0417'
data=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
game=data/'instances/c8d7ab02-7b9a-4001-90e2-4b6a81320d9a/.minecraft'
marker=game/'running.json'
start=time.time();deadline=time.monotonic()+90
owned_pid=None
print('Ready for one normal Play launch.',flush=True)
while time.monotonic()<deadline:
    try:
        if marker.stat().st_mtime>=start:
            record=json.loads(marker.read_text());candidate=int(record['pid'])
            if candidate>0:owned_pid=candidate;break
    except (OSError,ValueError,KeyError):pass
    time.sleep(.15)
samples=[]
if owned_pid:
    attached=time.monotonic()
    for at in [0,2,4,6,8,10,12,14,16,18,20,22,24]:
        remaining=at-(time.monotonic()-attached)
        if remaining>0:time.sleep(remaining)
        began=time.monotonic()
        try:
            result=subprocess.run([r'D:\SPUDZWARE\TOOLS\jdk21\bin\jcmd.exe',str(owned_pid),'Thread.print'],capture_output=True,text=True,timeout=4,creationflags=subprocess.CREATE_NO_WINDOW)
            blocks=re.split(r'\n(?=")',result.stdout)
            selected=[]
            for block in blocks:
                if not re.match(r'^"(?:main|Render thread)"',block):continue
                # Retain only thread label/state/method frames, never user data,
                # arguments, environment variables or local variable values.
                label=re.match(r'^"([^"]+)"',block)[1]
                frames=[line.strip() for line in block.splitlines() if line.lstrip().startswith(('java.lang.Thread.State:','at '))][:32]
                selected.append({'thread':label,'frames':frames})
            sample={'secondsAfterMarker':round(began-attached,3),'diagnosticMs':round((time.monotonic()-began)*1000),'exit':result.returncode,'threads':selected}
            samples.append(sample)
            if result.returncode:break
        except subprocess.TimeoutExpired:
            samples.append({'secondsAfterMarker':round(began-attached,3),'diagnosticTimedOut':True});break
record={'scope':'Read-only Thread.print attached to the newly recorded selected game PID; only main/render method frames retained','gameStartedByScript':False,'gameStoppedByScript':False,'persistentSettingsChanged':False,'fullLaunchBenchmark':False,'diagnosticOverheadPresent':True,'pidObserved':owned_pid is not None,'samples':samples}
(report/'STARTUP-THREADS.json').write_text(json.dumps(record,indent=2))
print(json.dumps(record,indent=2),flush=True)
