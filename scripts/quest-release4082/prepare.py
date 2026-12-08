"""Freeze accepted4081 native payload for release rebuilding; no signing secrets or device operations."""
from pathlib import Path
import hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[2]
APK=ROOT/'Output/SPUDZWARE-QUEST-4081-NORMAL-LOADING-CANDIDATE-SIGNED.apk'
EXPECTED='40a23f76fbca06c5e6c892d002191663bb11d0ff60d7c47e91d048898fd96e04'
with APK.open('rb') as f: actual=hashlib.file_digest(f,'sha256').hexdigest()
if actual!=EXPECTED:raise SystemExit('Accepted4081 APK missing or changed; refusing substitute native payload')
stage=ROOT/'Build/release4082/frozen-libs';stage.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(APK) as z:
 names=[n for n in z.namelist() if n.startswith('lib/arm64-v8a/') and not n.endswith('/')]
 if len(names)!=18:raise SystemExit('Unexpected native payload')
 hashes={}
 for name in names:
  relative=Path(name).relative_to('lib');target=stage/relative;target.parent.mkdir(parents=True,exist_ok=True)
  data=z.read(name);target.write_bytes(data);hashes[str(relative)]=hashlib.sha256(data).hexdigest()
(stage.parent/'frozen-native-receipt.json').write_text(json.dumps({'baselineApkSha256':actual,'libraries':hashes},indent=2))
print('Prepared18 exact4081 native libraries; no APK/device/source/settings changes.')
