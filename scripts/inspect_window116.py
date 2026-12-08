"""Read display work areas and the single saved window record; no account data."""
import ctypes,json,sqlite3
from ctypes import wintypes as w
from pathlib import Path
u=ctypes.WinDLL('user32',use_last_error=True)
try:u.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
except AttributeError:pass
class Info(ctypes.Structure):_fields_=[('size',w.DWORD),('monitor',w.RECT),('work',w.RECT),('flags',w.DWORD)]
callback=ctypes.WINFUNCTYPE(w.BOOL,w.HANDLE,w.HDC,ctypes.POINTER(w.RECT),w.LPARAM)
u.GetMonitorInfoW.argtypes=[w.HANDLE,ctypes.POINTER(Info)];u.EnumDisplayMonitors.argtypes=[w.HDC,ctypes.c_void_p,callback,w.LPARAM]
monitors=[]
def collect(handle,dc,rect,data):
    info=Info();info.size=ctypes.sizeof(info)
    if u.GetMonitorInfoW(handle,ctypes.byref(info)):
        monitors.append({key:{n:getattr(getattr(info,key),n) for n in ('left','top','right','bottom')} for key in ('monitor','work')})
    return True
u.EnumDisplayMonitors(None,None,callback(collect),0)
path=Path.home()/'AppData/Local/net.spudzware.launcher/launcher.sqlite'
with sqlite3.connect(path.as_uri()+'?mode=ro',uri=True) as db:
    record=db.execute("SELECT json_extract(data,'$.window') FROM settings WHERE id='app'").fetchone()
result={'monitors':monitors,'savedWindow':json.loads(record[0]) if record and record[0] else None,'readOnly':True}
target=Path('Reports/mobile-startup4044-pc116/WINDOW-EVIDENCE.json');target.write_text(json.dumps(result,indent=2),encoding='utf-8');print(json.dumps(result))
