from pathlib import Path
import hashlib,json,urllib.request,urllib.parse,zipfile,io,tomllib
root=Path(__file__).resolve().parents[2];out=root/'Reports/desktop-wide116/modpack';cache=root/'Build/desktop-wide116/upstream-mods';cache.mkdir(parents=True,exist_ok=True)
selected=json.loads((out/'SELECTED-FILES.json').read_text());report=[]
for f in selected:
    url=f['downloads'][0];assert urllib.parse.urlparse(url).hostname=='cdn.modrinth.com';assert f['fileSize']<64*1024**2
    target=cache/Path(f['path']).name
    if not target.exists():
        req=urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE/1.1.6 static compatibility inspection'})
        with urllib.request.urlopen(req,timeout=45) as stream:data=stream.read(64*1024**2+1)
        assert len(data)==f['fileSize'];assert hashlib.sha512(data).hexdigest()==f['hashes']['sha512'];target.write_bytes(data)
    data=target.read_bytes();assert hashlib.sha512(data).hexdigest()==f['hashes']['sha512']
    def inspect(data,depth=0):
        assert depth<5
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            rows={}
            for n in ('META-INF/mods.toml','META-INF/neoforge.mods.toml','fabric.mod.json','META-INF/MANIFEST.MF','META-INF/jarjar/metadata.json'):
                if n in z.namelist():
                    assert z.getinfo(n).file_size<1024**2;value=z.read(n).decode('utf-8')
                    if n.endswith('.toml'):
                        d=tomllib.loads(value);rows[n]={k:d[k] for k in ('modLoader','loaderVersion','mods','dependencies','properties') if k in d}
                    elif n.endswith('.json'):rows[n]=json.loads(value)
                    else:rows[n]=[x for x in value.splitlines() if any(k in x.lower() for k in ('version','fml','title','module'))]
            services={n:z.read(n).decode('utf-8') for n in z.namelist() if n.startswith('META-INF/services/') and z.getinfo(n).file_size<10000};rows['services']=services
            nested=[]
            for j in rows.get('META-INF/jarjar/metadata.json',{}).get('jars',[]):
                n=j['path'];assert z.getinfo(n).file_size<64*1024**2
                nested.append({'path':n,'metadata':inspect(z.read(n),depth+1)})
            if nested:rows['nested']=nested
            return rows
    report.append({'file':target.name,'sha512':f['hashes']['sha512'],'source':url,'metadata':inspect(data)})
(out/'UPSTREAM-MOD-METADATA.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
for row in report:
    m=row['metadata'];print(json.dumps({'file':row['file'],'mods':[x.get('modId') for x in m.get('META-INF/mods.toml',{}).get('mods',[])],'jarjar':[x['path'] for x in m.get('nested',[])],'services':list(m['services']),'dependencies':m.get('META-INF/mods.toml',{}).get('dependencies',{})}))
