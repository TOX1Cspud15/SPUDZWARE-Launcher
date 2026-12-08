"""Read-only geometry of this task's owned candidate and its saved window record."""
from pathlib import Path
from ctypes import wintypes as w
import ctypes,json,sqlite3,sys
r=Path(__file__).resolve().parents[2];report=r/'Reports/desktop-wide116';cycle=int(sys.argv[1]);record=json.loads((report/f'native-cycle-{cycle}.json').read_text());pid=record['pid']
u=ctypes.WinDLL('user32',use_last_error=True)
u.SetProcessDpiAwarenessContext.argtypes=[ctypes.c_void_p];u.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
class Info(ctypes.Structure):_fields_=[('size',w.DWORD),('monitor',w.RECT),('work',w.RECT),('flags',w.DWORD)]
u.GetWindowThreadProcessId.argtypes=[w.HWND,ctypes.POINTER(w.DWORD)];u.IsWindowVisible.argtypes=[w.HWND];u.IsZoomed.argtypes=[w.HWND];u.GetWindowTextW.argtypes=[w.HWND,w.LPWSTR,ctypes.c_int]
u.GetWindowRect.argtypes=[w.HWND,ctypes.POINTER(w.RECT)];u.GetClientRect.argtypes=u.GetWindowRect.argtypes;u.ClientToScreen.argtypes=[w.HWND,ctypes.POINTER(w.POINT)]
u.MonitorFromWindow.argtypes=[w.HWND,w.DWORD];u.MonitorFromWindow.restype=w.HANDLE;u.GetMonitorInfoW.argtypes=[w.HANDLE,ctypes.POINTER(Info)]
cb=ctypes.WINFUNCTYPE(w.BOOL,w.HWND,w.LPARAM);windows=[]
def enum(hwnd,data):
 owner=w.DWORD();u.GetWindowThreadProcessId(hwnd,ctypes.byref(owner))
 title=ctypes.create_unicode_buffer(256)
 if owner.value==pid and u.IsWindowVisible(hwnd):
  u.GetWindowTextW(hwnd,title,256)
  if title.value=='SPUDZWARE launcher':windows.append(hwnd)
 return True
u.EnumWindows.argtypes=[cb,w.LPARAM];u.EnumWindows(cb(enum),0);assert len(windows)==1,windows
hwnd=windows[0];outer=w.RECT();client=w.RECT();origin=w.POINT();info=Info();info.size=ctypes.sizeof(info)
assert u.GetWindowRect(hwnd,ctypes.byref(outer)) and u.GetClientRect(hwnd,ctypes.byref(client)) and u.ClientToScreen(hwnd,ctypes.byref(origin))
assert u.GetMonitorInfoW(u.MonitorFromWindow(hwnd,2),ctypes.byref(info))
def rect(x):return {k:getattr(x,k) for k in ['left','top','right','bottom']}
physical={'left':origin.x,'top':origin.y,'right':origin.x+client.right,'bottom':origin.y+client.bottom}
work=rect(info.work);inside=physical['left']>=work['left']-1 and physical['top']>=work['top']-1 and physical['right']<=work['right']+1 and physical['bottom']<=work['bottom']+1
dbpath=Path.home()/'AppData/Local/net.spudzware.launcher/launcher.sqlite'
with sqlite3.connect(dbpath.as_uri()+'?mode=ro',uri=True) as db:row=db.execute("SELECT json_extract(data,'$.window') FROM settings WHERE id='app'").fetchone()
result={'cycle':cycle,'pid':pid,'outer':rect(outer),'client':physical,'workArea':work,'maximized':bool(u.IsZoomed(hwnd)),'insideWorkArea':inside,'saved':json.loads(row[0]) if row and row[0] else None,'readOnly':True}
(report/f'GEOMETRY-{cycle}.json').write_text(json.dumps(result,indent=2));print(json.dumps(result));assert inside,'Candidate content extends beyond the display work area'
