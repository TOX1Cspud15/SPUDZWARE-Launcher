from pathlib import Path
import ctypes,json,shutil
from ctypes import wintypes as w
class Memory(ctypes.Structure):
    _fields_=[('length',w.DWORD),('load',w.DWORD)]+[(n,ctypes.c_ulonglong) for n in ('total','available','commitTotal','commitFree','virtualTotal','virtualFree','extended')]
m=Memory();m.length=ctypes.sizeof(m);ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(m))
class Entry(ctypes.Structure):
    _fields_=[('size',w.DWORD),('usage',w.DWORD),('pid',w.DWORD),('heap',ctypes.c_size_t),('module',w.DWORD),('threads',w.DWORD),('parent',w.DWORD),('priority',w.LONG),('flags',w.DWORD),('name',w.WCHAR*260)]
k=ctypes.WinDLL('kernel32',use_last_error=True)
k.CreateToolhelp32Snapshot.argtypes=[w.DWORD,w.DWORD];k.CreateToolhelp32Snapshot.restype=w.HANDLE
k.Process32FirstW.argtypes=[w.HANDLE,ctypes.POINTER(Entry)];k.Process32NextW.argtypes=k.Process32FirstW.argtypes
k.CloseHandle.argtypes=[w.HANDLE]
snap=k.CreateToolhelp32Snapshot(2,0);entry=Entry();entry.size=ctypes.sizeof(entry);rows=[];allrows={}
if k.Process32FirstW(snap,ctypes.byref(entry)):
    while True:
        allrows[entry.pid]=entry.name
        if entry.name.lower() in ('msedgewebview2.exe','spudzware launcher.exe','spudzware-launcher.exe','java.exe','javaw.exe'):
            rows.append(dict(pid=entry.pid,parent=entry.parent,name=entry.name))
        if not k.Process32NextW(snap,ctypes.byref(entry)):break
k.CloseHandle(snap)
for row in rows:row['parentName']=allrows.get(row['parent'],'absent')
result={'availableRamMiB':m.available//1024**2,'freeCommitMiB':m.commitFree//1024**2,'freeDiskGiB':round(shutil.disk_usage('D:/SPUDZWARE/New').free/1024**3,2),'processes':rows}
print(json.dumps(result))
