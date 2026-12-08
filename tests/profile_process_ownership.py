"""Real Windows handles, disposable fake browser processes. No user profile touched."""
from pathlib import Path
import ctypes,hashlib,json,os,shutil,subprocess,time
from ctypes import wintypes
root=Path(__file__).resolve().parents[1]
work=root/'Build/desktop-library111'
fixture=work/'ownership-fixture'
fixture.mkdir(exist_ok=True)
for name in ('parent.exe','msedgewebview2.exe','spudzware-launcher.exe'):
    shutil.copy2(work/'process-fixture.exe',fixture/name)
profile=fixture/'profile-one';other=fixture/'profile-two'
profile.mkdir(exist_ok=True);other.mkdir(exist_ok=True)
sentinel=profile/'preserve-me.txt';sentinel.write_bytes(b'fixture browser data must remain intact')
before=hashlib.sha256(sentinel.read_bytes()).hexdigest()
flags=subprocess.CREATE_NO_WINDOW
kernel=ctypes.WinDLL('kernel32',use_last_error=True)
class Entry(ctypes.Structure):
    _fields_=[('size',wintypes.DWORD),('usage',wintypes.DWORD),('pid',wintypes.DWORD),('heap',ctypes.c_size_t),('module',wintypes.DWORD),('threads',wintypes.DWORD),('parent',wintypes.DWORD),('priority',wintypes.LONG),('flags',wintypes.DWORD),('name',wintypes.WCHAR*260)]
kernel.CreateToolhelp32Snapshot.argtypes=[wintypes.DWORD,wintypes.DWORD]
kernel.CreateToolhelp32Snapshot.restype=wintypes.HANDLE
kernel.Process32FirstW.argtypes=[wintypes.HANDLE,ctypes.POINTER(Entry)]
kernel.Process32NextW.argtypes=kernel.Process32FirstW.argtypes
kernel.OpenProcess.argtypes=[wintypes.DWORD,wintypes.BOOL,wintypes.DWORD]
kernel.OpenProcess.restype=wintypes.HANDLE
kernel.WaitForSingleObject.argtypes=[wintypes.HANDLE,wintypes.DWORD]
kernel.WaitForSingleObject.restype=wintypes.DWORD
kernel.CloseHandle.argtypes=[wintypes.HANDLE]
kernel.QueryFullProcessImageNameW.argtypes=[wintypes.HANDLE,wintypes.DWORD,wintypes.LPWSTR,ctypes.POINTER(wintypes.DWORD)]
kernel.TerminateProcess.argtypes=[wintypes.HANDLE,wintypes.UINT]
def spawn(host,path):
    # A detached descendant can inherit an otherwise unused pipe handle on
    # Windows. Use an owned PID file so run() never waits for that pipe's EOF.
    pidfile=fixture/(host+'-'+path.name+'.pid')
    subprocess.run([str(fixture/'parent.exe'),'--parent',host,str(path),str(pidfile)],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,creationflags=flags,check=True,timeout=10)
    return int(pidfile.read_text())
def processes():
    snapshot=kernel.CreateToolhelp32Snapshot(2,0)
    if snapshot==wintypes.HANDLE(-1).value:raise ctypes.WinError(ctypes.get_last_error())
    try:
        entry=Entry();entry.size=ctypes.sizeof(entry)
        if not kernel.Process32FirstW(snapshot,ctypes.byref(entry)):raise ctypes.WinError(ctypes.get_last_error())
        rows=[]
        while True:
            if entry.name.lower()=='msedgewebview2.exe':
                handle=kernel.OpenProcess(0x1000,False,entry.pid)
                if handle:
                    try:
                        name=ctypes.create_unicode_buffer(32768);length=wintypes.DWORD(len(name))
                        if kernel.QueryFullProcessImageNameW(handle,0,name,ctypes.byref(length)) and Path(name.value)==fixture/'msedgewebview2.exe':
                            rows.append({'ProcessId':entry.pid,'ParentProcessId':entry.parent})
                    finally:kernel.CloseHandle(handle)
            if not kernel.Process32NextW(snapshot,ctypes.byref(entry)):
                if ctypes.get_last_error()!=18:raise ctypes.WinError(ctypes.get_last_error())
                return rows
    finally:kernel.CloseHandle(snapshot)
def alive(pid):
    handle=kernel.OpenProcess(0x100000,False,pid)
    if not handle:return False
    try:return kernel.WaitForSingleObject(handle,0)==258
    finally:kernel.CloseHandle(handle)
env=os.environ.copy();env['WEBVIEW2_USER_DATA_FOLDER']=str(profile)
def recover():
    result=subprocess.run([str(work/'recover-profile.exe')],env=env,capture_output=True,text=True,creationflags=flags,check=True)
    return result.stdout.strip()
checks=[];owned=[];host=None;start=time.monotonic()
try:
    target=spawn('spudzware-launcher.exe',profile);owned.append(target)
    wrong_host=spawn('SearchHost.exe',profile);owned.append(wrong_host)
    wrong_profile=spawn('spudzware-launcher.exe',other);owned.append(wrong_profile)
    time.sleep(.2)
    host=subprocess.Popen([str(fixture/'spudzware-launcher.exe'),'--sleep'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,creationflags=flags)
    result=recover();assert 'active_owner=true' in result,result
    assert alive(target) and alive(wrong_host) and alive(wrong_profile)
    checks.append('A live launcher blocks all recovery; no process was stopped')
    host.terminate();host.wait(timeout=5);host=None
    before_rows=processes();target_children=[p['ProcessId'] for p in before_rows if p['ParentProcessId']==target]
    assert target_children,'Fixture renderer missing'
    result=recover();assert 'active_owner=false' in result,result
    assert not alive(target) and all(not alive(pid) for pid in target_children),result
    checks.append('Only the orphaned matching-profile browser and its verified renderer were stopped')
    assert alive(wrong_host) and alive(wrong_profile)
    checks.append('An unrelated host and a different profile remain running')
    assert hashlib.sha256(sentinel.read_bytes()).hexdigest()==before
    checks.append('Browser-profile data retained byte for byte')
    again=recover();assert 'stopped=[]' in again,again
    checks.append('Recovery is a no-op after its own abandoned tree has exited')
    report={'status':'passed','scope':'Disposable fake processes only; not a real WebView or game','checks':checks,'recovery':result,'elapsedSeconds':round(time.monotonic()-start,2),'userDataChanged':False}
    (root/'Reports/desktop-library111/PROCESS-OWNERSHIP.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(json.dumps(report))
finally:
    if host and host.poll() is None:host.terminate();host.wait(timeout=5)
    # Stop only remaining test executables from this exact owned fixture path.
    for row in processes():
        handle=kernel.OpenProcess(0x1001,False,row['ProcessId'])
        if handle:
            try:
                name=ctypes.create_unicode_buffer(32768);length=wintypes.DWORD(len(name))
                if kernel.QueryFullProcessImageNameW(handle,0,name,ctypes.byref(length)) and Path(name.value)==fixture/'msedgewebview2.exe':
                    kernel.TerminateProcess(handle,0)
            finally:kernel.CloseHandle(handle)
