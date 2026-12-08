"""Freeze exact accepted4082 native payload. Never rebuild a renderer for discovery."""
from pathlib import Path
import hashlib,zipfile,json
R=Path(__file__).resolve().parents[2];apk=R/'Output/SPUDZWARE-QUEST-4082-RELEASE-CANDIDATE-SIGNED.apk'
with apk.open('rb') as f:pin=hashlib.file_digest(f,'sha256').hexdigest()
assert pin=='d6f7a7a7e7cc72fd33ffeb9c8dedd75ae02b348529e4975b24b94b9103876acd','Protected4082 APK changed'
stage=R/'Build/version4083/frozen-libs';stage.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(apk) as z:
 names=[n for n in z.namelist() if n.startswith('lib/') and not n.endswith('/')];assert len(names)==18
 hashes={}
 for n in names:
  p=stage/Path(n).relative_to('lib');p.parent.mkdir(parents=True,exist_ok=True);data=z.read(n);p.write_bytes(data);hashes[n]=hashlib.sha256(data).hexdigest()
(R/'Build/version4083/frozen-native-receipt.json').write_text(json.dumps({'baselineApkSha256':pin,'libraries':hashes},indent=2))
print('Exact18 native libraries extracted from protected4082; no source/device settings changed')
