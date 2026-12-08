"""Record public Quilt libraries/NeoForge installers for real offline recipe tests.

The older Fabric evidence is reused by reference, never rewritten. Executable
artifacts require an actual upstream digest; failed downloads remain unknown.
"""
from pathlib import Path
import concurrent.futures, hashlib, json, urllib.request, xml.etree.ElementTree as ET, zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/loader-readiness';B=R/'Build/loader-readiness/recipe-inputs';B.mkdir(parents=True,exist_ok=True)
old=json.loads((R/'Reports/compatibility-release4091/RECIPE_INPUTS.json').read_text())
records=dict(old['responses']);artifacts=dict(old['artifacts']);cases=[];failures=[]
def fetch(url):
    p=B/hashlib.sha256(url.encode()).hexdigest()
    if p.is_file():data=p.read_bytes()
    else:
        request=urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE Android/Quest loader integration checks'})
        with urllib.request.urlopen(request,timeout=30) as response:data=response.read(32*1024*1024+1)
        if len(data)>32*1024*1024:raise ValueError('Artifact exceeds preparation budget')
        p.write_bytes(data)
    return p,data
def record(url):
    p,data=fetch(url);records[url]={'path':str(p),'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)};return p,data
index=json.loads((D/'INPUTS.json').read_text())
for url,relative in index.items():
    p=R/relative;data=p.read_bytes();records[url]={'path':str(p),'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)}
matrix=json.loads((D/'MATRIX.json').read_text())
libraries={}
for mc in old['versions']:
    row=next(r for r in matrix['versions'] if r['minecraftVersion']==mc)['loaders']['quilt']
    if not row.get('profileResolved'):continue
    version=row['latestStable'];url='https://meta.quiltmc.org/v3/versions/loader/'+mc+'/'+version+'/profile/json'
    profile=json.loads(Path(records[url]['path']).read_bytes());cases.append({'minecraftVersion':mc,'loader':'quilt','loaderVersion':version})
    for library in profile['libraries']:
        g,a,v=library['name'].split(':');url=library.get('url','https://repo.maven.apache.org/maven2/').rstrip('/')+'/'+g.replace('.','/')+'/'+a+'/'+v+'/'+a+'-'+v+'.jar'
        libraries[url]=library
def pin_library(item):
    url,library=item
    try:
        pin=next((library[k] for k in ['sha512','sha256','sha1'] if k in library),None)
        side=None
        if not pin:
            p,b=fetch(url+'.sha1');side=(p,b);pin=b.decode().strip().split()[0].lower()
        p,b=fetch(url);actual=hashlib.new({40:'sha1',64:'sha256',128:'sha512'}[len(pin)],b).hexdigest();assert actual==pin,url
        return url,p,b,side,None
    except Exception as e:return url,None,None,None,str(e)
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    for url,p,b,side,error in pool.map(pin_library,libraries.items()):
        if error:failures.append({'url':url,'error':error});continue
        records[url]={'path':str(p),'sha256':hashlib.sha256(b).hexdigest(),'bytes':len(b)}
        for algorithm in ('sha1','sha256','sha512'):artifacts[hashlib.new(algorithm,b).hexdigest()]=str(p)
        if side:
            p,b=side;records[url+'.sha1']={'path':str(p),'sha256':hashlib.sha256(b).hexdigest(),'bytes':len(b)}
# All official NeoForge identities remain source metadata, not invented MC lists.
neo_url='https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml'
p,b=record(neo_url);versions=[x.text for x in ET.fromstring(b).findall('./versioning/versions/version')]
components=json.loads((R/'native/shared/src/main/assets/quest-vivecraft-components.json').read_text())['components']
native_versions=sorted({mc for c in components if c.get('nativeLoader')=='neoforge' for mc in c['minecraftVersions']})
for mc in native_versions:
    candidates=[v for v in versions if v.startswith(mc+'.') and not any(x in v.lower() for x in ('alpha','beta','rc','snapshot'))]
    if not candidates:
        failures.append({'minecraftVersion':mc,'loader':'neoforge','error':'No stable version in authoritative Maven index'});continue
    version=max(candidates,key=lambda v:tuple(map(int,v.split('.'))))
    url='https://maven.neoforged.net/releases/net/neoforged/neoforge/'+version+'/neoforge-'+version+'-installer.jar'
    try:
        _,b=record(url+'.sha1');pin=b.decode().strip().split()[0].lower();p,b=record(url);assert hashlib.sha1(b).hexdigest()==pin
        artifacts[pin]=str(p);artifacts[hashlib.sha256(b).hexdigest()]=str(p)
        with zipfile.ZipFile(p) as archive:
            launch=json.loads(archive.read('version.json'));install=json.loads(archive.read('install_profile.json'))
        assert launch['inheritsFrom']==mc and install['minecraft']==mc
        cases.append({'minecraftVersion':mc,'loader':'neoforge','loaderVersion':version})
    except Exception as e:failures.append({'url':url,'error':str(e)})
# Root inline digests newly used by production must resolve to the same old files.
for path in set(artifacts.values()):
    p=Path(path)
    if p.is_file():artifacts[hashlib.sha512(p.read_bytes()).hexdigest()]=path
output={'cases':cases,'responses':records,'artifacts':artifacts,'failures':failures,
    'scope':'Real recipe resolution only. No processor execution, game JVM or Android installation. Publisher failures are not gameplay failures.'}
(D/'RECIPE_INPUTS.json').write_text(json.dumps(output,indent=2))
print(json.dumps({'cases':len(cases),'responses':len(records),'libraries':len(libraries),'failures':failures},indent=2))
