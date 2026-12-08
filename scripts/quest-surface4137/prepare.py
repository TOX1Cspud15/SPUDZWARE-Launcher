"""Preserve the current source and generate a narrow Quest-only staging build."""
from pathlib import Path
import hashlib,json,shutil,zipfile
R=Path('D:/SPUDZWARE/New');REPORT=R/'Reports/quest-startup-passthrough-20261123';B=R/'Build/quest-surface4137'
REPORT.mkdir(exist_ok=True);B.mkdir(parents=True,exist_ok=True)
BASE=R/'Output/Meta-4136/SPUDZWARE Launcher Meta.apk'
assert hashlib.file_digest(BASE.open('rb'),'sha256').hexdigest()=='04154842f0fa84d4d438df4ed43053432154a21635b3ea292d42d06b0a0ceaf8'
before=REPORT/'before';before.mkdir(exist_ok=True)
items=['native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java','native/quest/build.gradle','Build/quest-living4111/shared-runtime/net/spudzware/nativecore/runtime/RuntimeGameActivity.java']
manifest={}
for name in items:
 p=R/name;q=before/name;q.parent.mkdir(parents=True,exist_ok=True)
 if q.exists():assert q.read_bytes()==p.read_bytes(),'Existing prechange backup differs'
 else:shutil.copy2(p,q)
 manifest[name]=hashlib.sha256(p.read_bytes()).hexdigest()
(before/'manifest.json').write_text(json.dumps(manifest,indent=2))
frozen=B/'shared-runtime/net/spudzware/nativecore/runtime/RuntimeGameActivity.java';frozen.parent.mkdir(parents=True,exist_ok=True)
if not frozen.exists():shutil.copy2(R/items[-1],frozen)
with zipfile.ZipFile(BASE) as z:
 for entry in z.infolist():
  if not entry.is_dir() and entry.filename.startswith(('lib/','assets/')):
   target=B/'baseline'/entry.filename;assert target.resolve().is_relative_to((B/'baseline').resolve())
   if not target.exists():target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(z.read(entry))
init=(R/'Build/cross-quest4136/staging.gradle').read_text()
init=init.replace('D:/SPUDZWARE/New/Build/cross-quest4136',B.as_posix())
init=init.replace((R/items[-1]).as_posix(),frozen.as_posix())
assert frozen.as_posix() in init and 'buildLauncherNative = false' in init
(B/'staging.gradle').write_text(init)
print('Verified source backups and signed baseline. Old source tree preserved; no source replacement or version change yet.')
