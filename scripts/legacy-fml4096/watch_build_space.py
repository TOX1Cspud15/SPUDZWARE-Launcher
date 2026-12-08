"""Guard only a verified, explicitly supplied build client PID; never targets applications."""
from pathlib import Path
import ctypes,ctypes.wintypes as w,datetime,json,shutil,subprocess,sys,time
R=Path(__file__).resolve().parents[2];pid=int(sys.argv[1])
k=ctypes.WinDLL('kernel32',use_last_error=True)
k.OpenProcess.argtypes=[w.DWORD,w.BOOL,w.DWORD];k.OpenProcess.restype=w.HANDLE
k.GetExitCodeProcess.argtypes=[w.HANDLE,ctypes.POINTER(w.DWORD)];k.CloseHandle.argtypes=[w.HANDLE]
handle=k.OpenProcess(0x1000,False,pid)
if not handle:raise SystemExit('Build client already ended; no process action taken.')
result='BUILD_CLIENT_ENDED';start=time.monotonic();minimum=shutil.disk_usage(R).free
try:
    while True:
        status=w.DWORD();k.GetExitCodeProcess(handle,ctypes.byref(status))
        if status.value!=259:break
        free=shutil.disk_usage(R).free;minimum=min(minimum,free)
        if free<640*1024*1024 or time.monotonic()-start>8*60:
            result='STOPPED_OWNED_BUILD_LOW_SPACE' if free<640*1024*1024 else 'STOPPED_OWNED_BUILD_BOUNDED_TIMEOUT'
            subprocess.run(['taskkill.exe','/PID',str(pid),'/T','/F'],creationflags=subprocess.CREATE_NO_WINDOW,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            break
        time.sleep(2)
finally:k.CloseHandle(handle)
record=dict(clientPid=pid,result=result,minimumFreeBytes=minimum,seconds=round(time.monotonic()-start,2),time=datetime.datetime.now().astimezone().isoformat(),scope='Only the already verified current Gradle client and its children; no device/game process')
(R/'Reports/legacy-fml4096'/f'SPACE_GUARD_{pid}.json').write_text(json.dumps(record,indent=2));print(json.dumps(record,indent=2))
