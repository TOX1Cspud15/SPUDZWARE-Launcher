"""Freeze exact accepted4083 native payload. Never rebuild a renderer for discovery."""
from pathlib import Path
import hashlib,zipfile,json
R=Path(__file__).resolve().parents[2];apk=R/'Output/SPUDZWARE-QUEST-4083-VERSION-DISCOVERY-SIGNED.apk'
with apk.open('rb') as f:pin=hashlib.file_digest(f,'sha256').hexdigest()
assert pin=='e5afaf80a7e95c5ee1e55861ee4cd7217952b19adc80a8017f36815b32cd0a20','Protected4083 APK changed'
stage=R/'Build/host4084/frozen-libs';stage.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(apk) as z:
 names=[n for n in z.namelist() if n.startswith('lib/') and not n.endswith('/')];assert len(names)==18
 hashes={}
 for n in names:
  p=stage/Path(n).relative_to('lib');p.parent.mkdir(parents=True,exist_ok=True);data=z.read(n);p.write_bytes(data);hashes[n]=hashlib.sha256(data).hexdigest()
(R/'Build/host4084/frozen-native-receipt.json').write_text(json.dumps({'baselineApkSha256':pin,'libraries':hashes},indent=2))
print('Exact18 native libraries extracted from protected4082; no source/device settings changed')
