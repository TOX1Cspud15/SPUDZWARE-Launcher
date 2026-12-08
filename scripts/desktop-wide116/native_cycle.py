"""Launch an owned local candidate and observe its normal UI close.

The visible close is performed separately through Computer Use. This harness
only holds process handles and observes shutdown; it never kills any process.
"""
from pathlib import Path
from ctypes import wintypes as w
import ctypes,json,os,subprocess,sys,time,hashlib
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-wide116'
number=int(sys.argv[1]);assert 1<=number<=8
exe=root/'Build/desktop-launch-fix/cargo/release/spudzware-launcher.exe'
env=os.environ.copy();env['SPUDZWARE_STARTUP_TRACE']='1';env.pop('WEBVIEW2_USER_DATA_FOLDER',None)
if number==1:env['WEBVIEW2_USER_DATA_FOLDER']=str(report/'native-browser-profile')
trace=Path(env.get('TEMP',env['LOCALAPPDATA']))/'spudzware-startup-diagnostics/logs/startup-trace.log'
offset=trace.stat().st_size if trace.exists() else 0
class Entry(ctypes.Structure):
    _fields_=[('size',w.DWORD),('usage',w.DWORD),('pid',w.DWORD),('heap',ctypes.c_size_t),('module',w.DWORD),('threads',w.DWORD),('parent',w.DWORD),('priority',w.LONG),('flags',w.DWORD),('name',w.WCHAR*260)]
k=ctypes.WinDLL('kernel32',use_last_error=True)
k.CreateToolhelp32Snapshot.argtypes=[w.DWORD,w.DWORD];k.CreateToolhelp32Snapshot.restype=w.HANDLE
k.Process32FirstW.argtypes=[w.HANDLE,ctypes.POINTER(Entry)];k.Process32NextW.argtypes=k.Process32FirstW.argtypes
k.OpenProcess.argtypes=[w.DWORD,w.BOOL,w.DWORD];k.OpenProcess.restype=w.HANDLE
k.WaitForSingleObject.argtypes=[w.HANDLE,w.DWORD];k.WaitForSingleObject.restype=w.DWORD;k.CloseHandle.argtypes=[w.HANDLE]
def snapshot():
    snap=k.CreateToolhelp32Snapshot(2,0);entry=Entry();entry.size=ctypes.sizeof(entry);rows=[]
    try:
        if not k.Process32FirstW(snap,ctypes.byref(entry)):raise ctypes.WinError(ctypes.get_last_error())
        while True:
            rows.append((entry.pid,entry.parent,entry.name))
            if not k.Process32NextW(snap,ctypes.byref(entry)):break
        return rows
    finally:k.CloseHandle(snap)
assert not any(name.lower() in ('spudzware-launcher.exe','spudzware launcher.exe') for pid,parent,name in snapshot()),'Close the previous launcher normally first'
start=time.monotonic();process=subprocess.Popen([str(exe)],cwd=root,env=env,stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,creationflags=subprocess.CREATE_NO_WINDOW)
record={'cycle':number,'pid':process.pid,'executable':str(exe),'executableSha256':hashlib.sha256(exe.read_bytes()).hexdigest(),'browserProfile':'isolated' if number==1 else 'existing default','stages':[],'browsers':[],'status':'running','gameStarted':False,'serverStarted':False,'installed':False}
handles={};closed_at=None;boot=False
def save(): (report/f'native-cycle-{number}.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
save();print(json.dumps({'cycle':number,'pid':process.pid,'status':'launched'}),flush=True)
try:
    while time.monotonic()-start<300:
        if trace.exists():
            with trace.open(encoding='utf-8') as f:
                f.seek(offset);lines=f.readlines();offset=f.tell()
            for line in lines:
                row=json.loads(line);stage=row.get('message','');record['stages'].append(stage)
                if stage=='bootstrap-complete' and not boot:
                    boot=True;record['bootstrapSeconds']=round(time.monotonic()-start,2);save();print(json.dumps({'cycle':number,'status':'bootstrap-complete','seconds':record['bootstrapSeconds']}),flush=True)
                if stage.startswith('interface-close-complete:') or stage.startswith('interface-close-capture:'):
                    closed_at=closed_at or time.monotonic()
        rows=snapshot();family={process.pid}
        while True:
            children={pid for pid,parent,name in rows if parent in family and name.lower()=='msedgewebview2.exe'}-family
            if not children:break
            family.update(children)
        for pid in family-{process.pid}:
            if pid not in handles:
                handle=k.OpenProcess(0x100000,False,pid)
                if handle:handles[pid]=handle
        if process.poll() is not None:break
        time.sleep(.1)
    record['exitCode']=process.poll();record['browsers']=sorted(handles)
    record['browserHandlesSignalled']=all(k.WaitForSingleObject(h,2000)==0 for h in handles.values())
    record['elapsedSeconds']=round(time.monotonic()-start,2)
    record['status']='passed' if boot and process.returncode==0 and handles and record['browserHandlesSignalled'] and any(s.startswith('interface-close-complete:') for s in record['stages']) else 'failed'
    save();print(json.dumps(record),flush=True)
    if record['status']!='passed':sys.exit(1)
finally:
    for handle in handles.values():k.CloseHandle(handle)
    # No taskkill, profile deletion, settings reset or automatic app/game input.
