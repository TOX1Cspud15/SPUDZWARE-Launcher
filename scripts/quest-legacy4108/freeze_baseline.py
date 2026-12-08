"""Preserve every delivered native library directly from verified Quest4107."""
from pathlib import Path
import zipfile,hashlib,json
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';source=root/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk';frozen=root/'Build/quest-legacy4108/frozen-libs'
with source.open('rb') as stream:assert hashlib.file_digest(stream,'sha256').hexdigest()=='78242e9228c27cdf1755f314616393d6976c3e535c3f08d6e2e43ce2c5cac81c'
rows=[]
with zipfile.ZipFile(source) as apk:
    names=[n for n in apk.namelist() if n.startswith('lib/') and n.endswith('.so')];assert len(names)==20 and all(n.startswith('lib/arm64-v8a/') for n in names)
    for name in names:
        data=apk.read(name);path=frozen/name.removeprefix('lib/');assert path.resolve().is_relative_to(frozen.resolve());path.parent.mkdir(parents=True,exist_ok=True)
        if path.exists():assert path.read_bytes()==data
        else:path.write_bytes(data)
        rows.append({'path':name,'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)})
(dest/'FROZEN_NATIVE_LIBRARIES.json').write_text(json.dumps(rows,indent=2));print('Preserved all20 native libraries from verified4107; no native rebuild or device change')
