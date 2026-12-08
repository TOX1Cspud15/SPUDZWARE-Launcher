"""Bounded, app-UID-only log capture. Never starts/stops a game or server."""
from pathlib import Path
import subprocess,time,datetime,json,queue,threading,re,os
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-versions4036';ADB='C:/Users/dmcgu/AppData/Local/Android/Sdk/platform-tools/adb.exe';SERIAL='R5CX927HTPX';PACKAGE='net.spudzware.launcher.mobile'
details=subprocess.check_output([ADB,'-s',SERIAL,'shell','cmd','package','list','packages','-U',PACKAGE],text=True)
match=re.search(r'^package:'+re.escape(PACKAGE)+r'\s+uid:(\d+)\s*$',details,re.M);assert match,details
uid=int(match.group(1));assert uid>=10000
start=datetime.datetime.now(datetime.timezone.utc);out=D/('PHONE4036-'+start.strftime('%Y%m%d-%H%M%SZ')+'.log');meta=D/'LIVE_CAPTURE.json'
state=dict(startedUtc=start.isoformat(),pid=os.getpid(),appUid=uid,serial=SERIAL,log=str(out),durationLimitSeconds=900,byteLimit=20*1024*1024,status='starting',gameOrServerLaunchedAutomatically=False,otherAppsCaptured=False)
meta.write_text(json.dumps(state,indent=2))
p=subprocess.Popen([ADB,'-s',SERIAL,'logcat','-b','all','-v','threadtime','--uid='+str(uid),'-T','1'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding='utf-8',errors='replace',creationflags=subprocess.CREATE_NO_WINDOW)
q=queue.Queue(maxsize=4096)
def read():
 for line in p.stdout:
  try:q.put(line,timeout=.2)
  except queue.Full:pass
 try:q.put(None,timeout=.2)
 except queue.Full:pass
threading.Thread(target=read,daemon=True).start();state.update(status='capturing',collectorAdbPid=p.pid);meta.write_text(json.dumps(state,indent=2));n=0;deadline=time.monotonic()+900
try:
 with out.open('w',encoding='utf-8',newline='\n') as f:
  while time.monotonic()<deadline and n<state['byteLimit']:
   try:line=q.get(timeout=.5)
   except queue.Empty:
    if p.poll() is not None:break
    continue
   if line is None:break
   if re.search(r'(?i)(access.?token|refresh.?token|authorization|client.?secret|--accessToken|device_code|user_code|password|sessionid)',line):line='[credential-bearing log line omitted]\n'
   line=re.sub(r'(?i)Bearer\s+[^\s]+','Bearer [redacted]',line);f.write(line);f.flush();n+=len(line.encode('utf-8'))
finally:
 if p.poll() is None:
  p.terminate()
  try:p.wait(timeout=3)
  except subprocess.TimeoutExpired:p.kill()
 state.update(status='finished',finishedUtc=datetime.datetime.now(datetime.timezone.utc).isoformat(),bytes=n);meta.write_text(json.dumps(state,indent=2))
