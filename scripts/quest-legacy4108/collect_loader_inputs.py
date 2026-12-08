"""Record actual publisher loader inputs for only the requested40 pairs."""
from pathlib import Path
import urllib.request,xml.etree.ElementTree as ET,json,hashlib,re,datetime
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';store=dest/'loader-inputs';store.mkdir(exist_ok=True)
targets=json.loads((dest/'UPSTREAM_INVENTORY.json').read_text())['targets'];inputs={};rows=[]
def fetch(url):
    name=hashlib.sha256(url.encode()).hexdigest();path=store/name
    if path.exists():raw=path.read_bytes()
    else:
        with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE-Quest-loader-inputs/4108'}),timeout=40) as response:raw=response.read(6*1024*1024+1)
        assert len(raw)<=6*1024*1024;path.write_bytes(raw)
    inputs[url]={'path':str(path),'sha256':hashlib.sha256(raw).hexdigest(),'size':len(raw)};return raw
forge=json.loads(fetch('https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.json'))
neo=ET.fromstring(fetch('https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml'));neo_versions=[x.text for x in neo.findall('./versioning/versions/version')]
def key(v):return tuple(int(x) for x in re.findall(r'\d+',v))
for game in targets:
    for kind,base,version in [('fabric','https://meta.fabricmc.net/v2/versions/loader/','0.19.5'),('quilt','https://meta.quiltmc.org/v3/versions/loader/','0.30.1')]:
        versions=json.loads(fetch(base+game));assert any(x['loader']['version']==version for x in versions)
        profile=json.loads(fetch(base+game+'/'+version+'/profile/json'));assert profile['inheritsFrom']==game
        rows.append({'minecraftVersion':game,'loader':kind,'loaderVersion':version,'publisherProfile':base+game+'/'+version+'/profile/json','published':True})
    choices=forge.get(game,[]);rows.append({'minecraftVersion':game,'loader':'forge','loaderVersion':max(choices,key=key).split('-',1)[1] if choices else None,'published':bool(choices)})
    tail=game.split('.')[2] if game.count('.')==2 else '0';prefix='21.'+tail+'.';choices=[x for x in neo_versions if x.startswith(prefix)];stable=[x for x in choices if re.fullmatch(r'\d+(\.\d+)+',x)];chosen=max(stable or choices,key=key) if choices else None
    rows.append({'minecraftVersion':game,'loader':'neoforge','loaderVersion':chosen,'published':bool(choices),'stablePublished':bool(stable),'prereleaseOnly':bool(choices) and not stable})
    print(game,'publisher loader choices recorded',flush=True)
(dest/'LOADER_INPUTS.json').write_text(json.dumps({'recordedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'responses':inputs,'pairs':rows},indent=2))
print('Pairs:',len(rows),'prerelease-only:',[(r['minecraftVersion'],r['loader'],r['loaderVersion']) for r in rows if r.get('prereleaseOnly')],flush=True)
