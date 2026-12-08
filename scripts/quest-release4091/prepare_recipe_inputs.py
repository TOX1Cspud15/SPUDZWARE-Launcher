"""Record public Fabric metadata and checksum-verified libraries for offline production-resolver tests."""
from pathlib import Path
import json,hashlib,urllib.request,concurrent.futures,datetime
R=Path(__file__).resolve().parents[2];D=R/'Reports/compatibility-release4091';B=R/'Build/compatibility-release4091/recipe-inputs';B.mkdir(parents=True,exist_ok=True)
components=json.loads((D/'COMPONENT_AUDIT.json').read_text())['rows']
versions=sorted({v for c in components if c['loader']=='fabric/quilt/vanilla' for v in c['minecraftVersions']})
records={};artifacts={}
def fetch(url):
    key=hashlib.sha256(url.encode()).hexdigest();path=B/key
    if path.is_file():data=path.read_bytes()
    else:
        req=urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE/4091 (pinned recipe integration checks)'})
        with urllib.request.urlopen(req,timeout=40) as response:data=response.read(32*1024*1024+1)
        assert len(data)<=32*1024*1024;path.write_bytes(data)
    return url,path,data
urls=[]
for mc in versions:urls.extend(['https://meta.fabricmc.net/v2/versions/loader/'+mc,'https://meta.fabricmc.net/v2/versions/loader/'+mc+'/0.19.5/profile/json'])
profiles=[]
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    for url,path,data in pool.map(fetch,urls):
        records[url]={'path':str(path),'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)}
        value=json.loads(data)
        if url.endswith('/profile/json'):profiles.append(value)
libraries={}
for profile in profiles:
    assert profile['inheritsFrom'] in versions
    for lib in profile['libraries']:
        coordinate=lib['name'];g,a,v=coordinate.split(':');relative=g.replace('.','/')+'/'+a+'/'+v+'/'+a+'-'+v+'.jar';url=lib.get('url','https://repo.maven.apache.org/maven2/').rstrip('/')+'/'+relative
        libraries[url]=lib
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    for url,path,data in pool.map(fetch,[u+'.sha1' for u in libraries]):records[url]={'path':str(path),'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)}
    for url,path,data in pool.map(fetch,list(libraries)):
        expected=Path(records[url+'.sha1']['path']).read_text().strip().split()[0].lower();actual=hashlib.sha1(data).hexdigest();assert actual==expected,'Maven hash mismatch '+url
        artifacts[actual]=str(path);artifacts[hashlib.sha256(data).hexdigest()]=str(path)
        records[url]={'path':str(path),'sha1':actual,'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)}
for component in components:
    if component['integrityVerified']:artifacts[component['sha256']]=component['path']
official=D/'upstream/vivecraft.json'
if official.is_file():records['https://api.modrinth.com/v2/project/wGoQDPN5/version?include_changelog=false']={'path':str(official),'sha256':hashlib.sha256(official.read_bytes()).hexdigest(),'bytes':official.stat().st_size}
index={'recordedAt':datetime.datetime.now().astimezone().isoformat(),'versions':versions,'loader':'fabric','loaderVersion':'0.19.5','responses':records,'artifacts':artifacts,'note':'Public metadata/artifact test inputs only. No game installation or headset change. Quest publisher discovery is deliberately unavailable in offline fixture; production resolver retains reviewed pins and reports that limitation.'}
(D/'RECIPE_INPUTS.json').write_text(json.dumps(index,indent=2));print(json.dumps({'versions':len(versions),'metadataResponses':len(records),'uniqueMavenLibraries':len(libraries)},indent=2))
