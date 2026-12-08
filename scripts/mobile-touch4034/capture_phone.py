"""Bounded read-only text capture; never starts or stops Minecraft."""
from pathlib import Path
import subprocess,time,datetime,json,queue,threading,re,os
r=Path(__file__).resolve().parents[2];d=r/'Reports/mobile-touch4034';adb='C:/Users/dmcgu/AppData/Local/Android/Sdk/platform-tools/adb.exe';serial='R5CX927HTPX'
start=datetime.datetime.now(datetime.timezone.utc);stem='PHONE_TEST-'+start.strftime('%Y%m%d-%H%M%SZ');out=d/(stem+'.log');meta=d/'LIVE_CAPTURE.json'
state={'startedUtc':start.isoformat(),'pid':os.getpid(),'log':str(out),'durationLimitSeconds':900,'byteLimit':20*1024*1024,'status':'starting','gameLaunchedAutomatically':False}
meta.write_text(json.dumps(state,indent=2),encoding='utf-8')
tags=['SPUDZWARE-JAVA-OUT:V','SPUDZWARE-JAVA-ERR:V','SPUDZWARE-JAVA-EXIT:V','SPUDZWARE-JVM:V','SPUDZWARE-RUNTIME:V','SPUDZWARE-JLI:V','SDL:V','AndroidRuntime:E','DEBUG:E','libc:F','ActivityManager:I','ActivityTaskManager:I','input_bridge_v3.c:D','*:S']
p=subprocess.Popen([adb,'-s',serial,'logcat','-b','all','-v','threadtime','-T','1']+tags,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding='utf-8',errors='replace',creationflags=subprocess.CREATE_NO_WINDOW)
q=queue.Queue(maxsize=4096)
def read():
    for line in p.stdout:
        try:q.put(line,timeout=.2)
        except queue.Full:pass
    q.put(None)
threading.Thread(target=read,daemon=True).start();state['status']='capturing';state['collectorAdbPid']=p.pid;meta.write_text(json.dumps(state,indent=2),encoding='utf-8')
n=0;deadline=time.monotonic()+900
try:
    with out.open('w',encoding='utf-8',newline='\n') as f:
        while time.monotonic()<deadline and n<state['byteLimit']:
            try:line=q.get(timeout=.5)
            except queue.Empty:
                if p.poll() is not None:break
                continue
            if line is None:break
            if re.search(r'(?i)(access.?token|refresh.?token|authorization|client.?secret|--accessToken|device_code|user_code|password|sessionid)',line):line='[credential-bearing log line omitted]\n'
            line=re.sub(r'(?i)Bearer\s+[^\s]+','Bearer [redacted]',line)
            f.write(line);f.flush();n+=len(line.encode('utf-8'))
finally:
    if p.poll() is None:
        p.terminate()
        try:p.wait(timeout=3)
        except subprocess.TimeoutExpired:p.kill()
    state.update(status='finished',finishedUtc=datetime.datetime.now(datetime.timezone.utc).isoformat(),bytes=n)
    meta.write_text(json.dumps(state,indent=2),encoding='utf-8')
