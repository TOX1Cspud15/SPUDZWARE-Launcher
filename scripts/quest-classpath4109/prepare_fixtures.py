"""Retain real metadata and the exact failing receipt; read-only/public inputs only."""
from pathlib import Path
import json,hashlib,urllib.request,subprocess,zipfile,datetime
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-classpath4109';store=root/'Build/quest-classpath4109/inputs';store.mkdir(parents=True,exist_ok=True)
def read(url,limit=4*1024*1024):
    with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE-classpath-reproduction/4109'}),timeout=35) as response:raw=response.read(limit+1)
    assert len(raw)<=limit;return raw
def retain(name,url,sha1=None):
    path=store/name
    if not path.exists():path.write_bytes(read(url))
    data=path.read_bytes()
    if sha1:assert hashlib.sha1(data).hexdigest()==sha1
    return {'path':str(path),'url':url,'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)}
base=['C:/Users/dmcgu/AppData/Local/Android/Sdk/platform-tools/adb.exe','-s','340YC10G9Z02D1','exec-out','run-as','net.spudzware.launcher.quest','head','-c','2097152']
iid='44d552db-f272-47d0-a405-7aa0fc00a658';folder='files/native-content/'+iid+'/runtime4010/'
def device(path):
    result=subprocess.run(base+[path],capture_output=True,timeout=15);assert result.returncode==0 and len(result.stdout)<2097152;return json.loads(result.stdout)
current=device(folder+'current.json');generation=current['generation'];assert len(generation)==36 and all(c in 'abcdef0123456789-' for c in generation)
receipt=device(folder+'generations/'+generation+'/installed.json');metadata=device(receipt['metadataPath']);assert metadata['id']=='1.21.10'
(dest/'FAILING_RECEIPT.json').write_text(json.dumps(receipt,indent=2));(dest/'FAILING_METADATA.json').write_text(json.dumps(metadata,indent=2))
index=json.loads(read('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'));versions={r['id']:r for r in index['versions']};confirmed=json.loads((root/'native/quest/src/main/assets/quest-confirmed-play.json').read_text())['profiles'];witnesses={}
for pin in confirmed:
    game=pin['minecraftVersion'];version=versions[game];witnesses[game]=retain('MC_'+game+'.json',version['url'],version['sha1'])
mc_asm=next(r for r in metadata['libraries'] if r['name']=='org.ow2.asm:asm:9.6')['downloads']['artifact'];witnesses['asmOld']=retain('asm-9.6.jar',mc_asm['url'],mc_asm['sha1'])
loader=receipt['loaderMetadata'];asm=next(r for r in loader['libraries'] if r['name'].startswith('org.ow2.asm:asm:'));fabric=next(r for r in loader['libraries'] if r['name'].startswith('net.fabricmc:fabric-loader:'))
for label,library in [('asmSelected',asm),('fabricLoader',fabric)]:
    parts=library['name'].split(':');url=library.get('url','https://maven.fabricmc.net/').rstrip('/')+'/'+parts[0].replace('.','/')+'/'+parts[1]+'/'+parts[2]+'/'+parts[1]+'-'+parts[2]+'.jar';row=retain(label+'.jar',url)
    pin=receipt['questRecipe']['loaderChecksums'][library['name']]['checksum'].split(':')[-1];algorithm={40:'sha1',64:'sha256',128:'sha512'}[len(pin)];assert hashlib.new(algorithm,Path(row['path']).read_bytes()).hexdigest()==pin;witnesses[label]=row
    with zipfile.ZipFile(row['path']) as jar:assert jar.testzip() is None
record={'createdUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'readOnlyDevice':True,'receiptGeneration':generation,'witnesses':witnesses,'gameOrServerStarted':False}
(dest/'FIXTURE_INPUTS.json').write_text(json.dumps(record,indent=2));print('Retained exact failing receipt, metadata, real ASM9.6/selected ASM/Fabric loader and six official confirmed-version metadata witnesses')
for game in [p['minecraftVersion'] for p in confirmed]:
    data=json.loads(Path(witnesses[game]['path']).read_text());print(game,'base ASM:',[x['name'] for x in data['libraries'] if x['name'].startswith('org.ow2.asm:')])
