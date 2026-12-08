"""Inspect public upstream metadata only, never install or execute a modpack."""
from pathlib import Path
import hashlib,json,urllib.request,urllib.parse,zipfile,io
root=Path(__file__).resolve().parents[2];out=root/'Reports/desktop-wide116/modpack';out.mkdir(parents=True,exist_ok=True)
def get(url,limit=8*1024**2):
    assert urllib.parse.urlparse(url).hostname in ('api.modrinth.com','cdn.modrinth.com')
    req=urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE/1.1.6 compatibility inspection (spudzware.net)'})
    with urllib.request.urlopen(req,timeout=40) as f:
        data=f.read(limit+1);assert len(data)<=limit,'Metadata/archive exceeds inspection bound';return data
url='https://api.modrinth.com/v2/project/inside-the-darkness/version'
versions=json.loads(get(url));(out/'VERSIONS.json').write_text(json.dumps(versions,indent=2),encoding='utf-8')
versions.sort(key=lambda v:v['date_published'],reverse=True)
v=next((v for v in versions if v['version_type']=='release'),versions[0]);f=next((f for f in v['files'] if f['primary']),v['files'][0]);assert f['filename'].endswith('.mrpack') and f['size']<96*1024**2
target=out/f['filename']
if not target.exists():target.write_bytes(get(f['url'],96*1024**2))
data=target.read_bytes();assert hashlib.sha512(data).hexdigest()==f['hashes']['sha512']
with zipfile.ZipFile(io.BytesIO(data)) as z:manifest=json.loads(z.read('modrinth.index.json'))
(out/'PACK-INDEX.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
tokens=['amendments','moonlight','continuity','eating','mru-','fzzy','kotlin','connector','puzzles','groovy','particle_core','netherchested']
selected=[f for f in manifest['files'] if f['path'].startswith('mods/') and any(t in f['path'].lower() for t in tokens)]
(out/'SELECTED-FILES.json').write_text(json.dumps(selected,indent=2),encoding='utf-8')
print(json.dumps({'pack':manifest['name'],'version':manifest['versionId'],'requirements':manifest['dependencies'],'archive':str(target),'selectedFiles':[f['path'] for f in selected],'installed':False}))
