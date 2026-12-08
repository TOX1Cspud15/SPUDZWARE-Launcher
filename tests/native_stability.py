"""Run the actual embedded Tauri interface with isolated local data under X11."""
import os,subprocess,time,json,sys,shutil
from pathlib import Path
root=Path(__file__).resolve().parents[1]
tools=root.parent/'toolchain';sysroot=tools/'sysroot'
artifacts=root/'tests/artifacts';artifacts.mkdir(exist_ok=True)
data=root/'tests/native-data';data.mkdir(exist_ok=True)
env=dict(os.environ,DISPLAY='127.0.0.1:101',GDK_BACKEND='x11',LIBGL_ALWAYS_SOFTWARE='1',LD_LIBRARY_PATH=f'{sysroot}/usr/lib/x86_64-linux-gnu:{sysroot}/lib/x86_64-linux-gnu')
xvfb=subprocess.Popen([str(sysroot/'usr/bin/Xvfb'),':101','-screen','0','1366x900x24','-nolisten','unix','-nolisten','local','-listen','tcp','-ac','-fp','built-ins'],env=env,stdout=subprocess.DEVNULL,stderr=open(artifacts/'xvfb-stability.log','w'))
xdotool=sysroot/'usr/bin/xdotool'
app=None
try:
 time.sleep(1)
 case=sys.argv[1] if len(sys.argv)>1 else 'fresh'
 home=data/case;home.mkdir(exist_ok=True)
 native_env=dict(env,XDG_DATA_HOME=str(home/'data'),XDG_CONFIG_HOME=str(home/'config'),XDG_CACHE_HOME=str(home/'cache'))
 log=open(artifacts/f'native-{case}.log','w')
 app=subprocess.Popen([str(root/'target/debug/spudzware-launcher')],env=native_env,stdout=log,stderr=log)
 window=None
 for n in range(100):
  if app.poll() is not None:raise RuntimeError(f'Native app exited: {app.returncode}')
  found=subprocess.run([str(xdotool),'search','--onlyvisible','--name','SPUDZWARE Launcher'],env=env,capture_output=True,text=True)
  if found.returncode==0 and found.stdout.strip():window=found.stdout.strip().splitlines()[-1];break
  time.sleep(.1)
 if not window:raise RuntimeError('Native window did not appear')
 time.sleep(float(os.environ.get("SPUDZWARE_NATIVE_CAPTURE_DELAY","12")))
 screenshot=artifacts/f'native-v02-{case}.png'
 subprocess.run(['/usr/bin/import','-display',env['DISPLAY'],'-window',window,str(screenshot)],check=True,env=env)
 print(json.dumps({'case':case,'window':window,'screenshot':str(screenshot),'data':str(home),'alive':app.poll() is None}),flush=True)
 if len(sys.argv)>2 and sys.argv[2]=='interactive':
  while True:
   line=sys.stdin.readline()
   if not line:break
   command=json.loads(line)
   if command.get('click'):
    x,y=command['click'];subprocess.run([str(xdotool),'mousemove','--window',window,str(x),str(y),'click','1'],check=True,env=env)
   if command.get('key'):subprocess.run([str(xdotool),'key',command['key']],check=True,env=env)
   time.sleep(command.get('wait',1))
   if command.get('capture'):
    file=artifacts/command['capture'];subprocess.run(['/usr/bin/import','-display',env['DISPLAY'],'-window',window,str(file)],check=True,env=env);print(str(file),flush=True)
   print(json.dumps({'alive':app.poll() is None}),flush=True)
   if app.poll() is not None:break
 else:
  subprocess.run([str(xdotool),'mousemove','--window',window,'1251','23','click','1'],check=True,env=env)
  try:app.wait(timeout=5)
  except subprocess.TimeoutExpired:raise RuntimeError('Clean window close did not finish')
  markers=list(home.rglob('session.json'))
  print(json.dumps({'clean_exit':app.returncode,'session':[json.loads(p.read_text()) for p in markers]}),flush=True)
finally:
 if app and app.poll() is None:app.terminate();app.wait(timeout=5)
 xvfb.terminate();xvfb.wait(timeout=5)
