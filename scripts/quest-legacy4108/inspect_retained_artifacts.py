"""Verify retained published Android components and their actual dependency declarations."""
from pathlib import Path
import urllib.request,json,hashlib,zipfile
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';store=root/'Build/quest-legacy4108/inputs';store.mkdir(parents=True,exist_ok=True)
profiles=json.loads((root/'native/quest/src/main/assets/quest-vr-profiles.json').read_text())['profiles'];targets=json.loads((dest/'UPSTREAM_INVENTORY.json').read_text())['targets'];records=[]
for row in profiles:
    if row['minecraftVersion'] not in targets or row['loaderType']!='fabric':continue
    artifact=row['questVivecraft'];pin=artifact['checksum'];path=store/(pin+'.jar')
    if not path.exists():
        with urllib.request.urlopen(urllib.request.Request(artifact['url'],headers={'User-Agent':'SPUDZWARE-reviewed-component/4108'}),timeout=50) as response:raw=response.read(32*1024*1024+1)
        assert len(raw)==artifact['size'] and hashlib.sha256(raw).hexdigest()==pin;path.write_bytes(raw)
    with path.open('rb') as stream:assert hashlib.file_digest(stream,'sha256').hexdigest()==pin
    with zipfile.ZipFile(path) as jar:
        assert jar.testzip() is None;metadata=json.loads(jar.read('fabric.mod.json'))
        assert 'org/vivecraft/client_vr/provider/openxr/MCOpenXR.class' in jar.namelist()
        records.append({'minecraft':row['minecraftVersion'],'path':str(path),'sha256':pin,'url':artifact['url'],'modVersion':metadata['version'],'depends':metadata.get('depends',{}),'recommends':metadata.get('recommends',{}),'jars':metadata.get('jars',[]),'mixinConfigurations':metadata.get('mixins',[]),'headsetTested':False})
    print(row['minecraftVersion'],metadata['version'],'actual dependencies:',metadata.get('depends',{}),flush=True)
(dest/'RETAINED_ARTIFACTS.json').write_text(json.dumps(records,indent=2))
