"""Freeze exact accepted4084 native payload. Never rebuild a renderer for SDL thread correction."""
from pathlib import Path
import hashlib,zipfile,json
R=Path(__file__).resolve().parents[2];apk=R/'Output/SPUDZWARE-QUEST-4084-HOST-ADMISSION-SIGNED.apk'
with apk.open('rb') as f:pin=hashlib.file_digest(f,'sha256').hexdigest()
assert pin=='47d88a9fc543c3957e51599a682edcfca1a391532cffdce0b230abf991194c5a','Protected4084 APK changed'
stage=R/'Build/sdl4085/frozen-libs';stage.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(apk) as z:
 names=[n for n in z.namelist() if n.startswith('lib/') and not n.endswith('/')];assert len(names)==18
 hashes={}
 for n in names:
  p=stage/Path(n).relative_to('lib');p.parent.mkdir(parents=True,exist_ok=True);data=z.read(n);p.write_bytes(data);hashes[n]=hashlib.sha256(data).hexdigest()
(R/'Build/sdl4085/frozen-native-receipt.json').write_text(json.dumps({'baselineApkSha256':pin,'libraries':hashes},indent=2),encoding='utf-8')
print('Exact18 native libraries extracted from protected4084; no source/device settings changed')
