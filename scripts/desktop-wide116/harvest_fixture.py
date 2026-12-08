"""Metadata-only reproducer from the SHA-512 verified published pack files."""
from pathlib import Path
import io,json,zipfile,hashlib
r=Path(__file__).resolve().parents[2];report=r/'Reports/desktop-wide116/modpack'
selected=json.loads((report/'SELECTED-FILES.json').read_text())
def harvest(data,depth=0):
    assert depth<=4
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        entries={};nested={}
        for n in ['META-INF/mods.toml','META-INF/neoforge.mods.toml','fabric.mod.json','META-INF/MANIFEST.MF','META-INF/jarjar/metadata.json','META-INF/services/net.minecraftforge.forgespi.locating.IModLocator']:
            if n in z.namelist():
                text=z.read(n).decode('utf-8')
                if n.endswith('MANIFEST.MF'):
                    kept=[];include=False
                    for line in text.replace('\r','').splitlines():
                        if not line:break
                        if not line.startswith(' '):include=line.split(':',1)[0].lower() in {'manifest-version','implementation-version','embedded-dependencies-mod','fmlmodtype'}
                        if include:kept.append(line)
                    text='\r\n'.join(kept)+'\r\n\r\n'
                entries[n]=text
        paths=[j['path'] for j in json.loads(entries.get('META-INF/jarjar/metadata.json','{"jars":[]}'))['jars']]
        manifest=entries.get('META-INF/MANIFEST.MF','').replace('\r','').replace('\n ','')
        for line in manifest.splitlines():
            if line.startswith('Embedded-Dependencies-Mod: '):paths.append(line.split(': ',1)[1])
        for p in paths:nested[p]=harvest(z.read(p),depth+1)
        return dict(entries=entries,nested=nested)
rows=[]
for f in selected:
    name=Path(f['path']).name;data=(r/'Build/desktop-wide116/upstream-mods'/name).read_bytes();assert hashlib.sha512(data).hexdigest()==f['hashes']['sha512']
    rows.append(dict(file=name,source=f['downloads'][0],sha512=f['hashes']['sha512'],jar=harvest(data)))
p=r/'tests/fixtures/forge-pack116.json';p.parent.mkdir(exist_ok=True);p.write_text(json.dumps(rows,indent=2),encoding='utf-8')
print('Metadata fixture:',len(rows),'verified upstream files;',p.stat().st_size,'bytes; no class files or executable code copied.')
