"""Write a reproducible source checkpoint without local caches, credentials, or build outputs."""
import argparse, zipfile
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('destination');a=p.parse_args();root=Path(__file__).resolve().parents[1];dest=Path(a.destination).resolve();dest.parent.mkdir(parents=True,exist_ok=True)
exclude={'.git','.gradle','.cxx','node_modules','build','matrix-download-cache','matrix-metadata','__pycache__'}
with zipfile.ZipFile(dest,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
    for f in sorted(root.rglob('*')):
        rel=f.relative_to(root)
        if not f.is_file() or f.resolve()==dest or any(part in exclude for part in rel.parts):continue
        if f.name in {'local.properties','.env'} or f.suffix in {'.keystore','.jks','.key','.p12','.pem'}:continue
        data=f.read_bytes();info=zipfile.ZipInfo('Source/SpudzwareLauncher/'+str(rel),(1980,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=(0o755 if f.stat().st_mode&0o111 else 0o644)<<16;z.writestr(info,data)
print(dest.name,dest.stat().st_size)
