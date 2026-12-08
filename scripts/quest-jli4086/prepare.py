"""Freeze exact accepted4085 native payload. Never rebuild a renderer for SDL JVM path correction."""
from pathlib import Path
import hashlib,zipfile,json
R=Path(__file__).resolve().parents[2];apk=R/'Output/SPUDZWARE-QUEST-4085-SDL-THREAD-SIGNED.apk'
with apk.open('rb') as f:pin=hashlib.file_digest(f,'sha256').hexdigest()
assert pin=='c75aaf81a4347748f37b101b758711c6aa018918e074381f25ab81684c3019f9','Protected4085 APK changed'
stage=R/'Build/jli4086/frozen-libs';stage.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(apk) as z:
 names=[n for n in z.namelist() if n.startswith('lib/') and not n.endswith('/')];assert len(names)==18
 hashes={}
 for n in names:
  p=stage/Path(n).relative_to('lib');p.parent.mkdir(parents=True,exist_ok=True);data=z.read(n);p.write_bytes(data);hashes[n]=hashlib.sha256(data).hexdigest()
(R/'Build/jli4086/frozen-native-receipt.json').write_text(json.dumps({'baselineApkSha256':pin,'libraries':hashes},indent=2),encoding='utf-8')
print('Exact18 native libraries extracted from protected4085; no source/device settings changed')
