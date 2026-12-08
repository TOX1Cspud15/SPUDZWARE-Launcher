"""Fetch only exact pinned public components and inspect actual embedded metadata.
Artifacts are local test inputs; no headset installation or user files are touched.
"""
from pathlib import Path
import json,hashlib,urllib.request,concurrent.futures,zipfile,subprocess,datetime
R=Path(__file__).resolve().parents[2];D=R/'Reports/compatibility-release4091';B=R/'Build/compatibility-release4091/artifacts';B.mkdir(parents=True,exist_ok=True)
components=json.loads((R/'native/shared/src/main/assets/quest-vivecraft-components.json').read_text())['components']
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
paths=[R/p for p in subprocess.check_output(['rg','--files','Build','-g','*.jar'],cwd=R,text=True).splitlines()]
by_size={}
for p in paths:
    if p.is_file():by_size.setdefault(p.stat().st_size,[]).append(p)
def artifact(c):
    a=c['artifact'];pin=a['checksum']
    if a.get('asset'):
        p=R/'native/shared/src/main/assets'/a['asset']
        assert p.stat().st_size==a['size'] and sha(p)==pin
        return c,p,'BUNDLED'
    for p in by_size.get(a['size'],[]):
        if sha(p)==pin:return c,p,'REUSED_VERIFIED_LOCAL'
    p=B/(pin+'.jar')
    if not(p.is_file() and p.stat().st_size==a['size'] and sha(p)==pin):
        temporary=p.with_suffix('.partial')
        request=urllib.request.Request(a['url'],headers={'User-Agent':'SPUDZWARE/4091 (local Quest compatibility audit)'})
        total=0
        with urllib.request.urlopen(request,timeout=60) as src,temporary.open('wb') as dest:
            while block:=src.read(1024*1024):
                total+=len(block)
                if total>a['size']:raise ValueError('Pinned artifact exceeded expected size')
                dest.write(block)
        assert total==a['size'] and sha(temporary)==pin,'Artifact integrity mismatch'
        temporary.replace(p)
    return c,p,'PINNED_PUBLIC_DOWNLOAD'
rows=[]
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    futures={pool.submit(artifact,c):c for c in components}
    for future in concurrent.futures.as_completed(futures):
        c=futures[future];a=c['artifact'];base={'minecraftVersions':c['minecraftVersions'],'loader':c.get('nativeLoader','fabric/quilt/vanilla'),'version':a['version'],'sha256':a['checksum'],'bytes':a['size'],'license':a['license']}
        try:
            c,p,origin=future.result();row={**base,'path':str(p),'origin':origin,'integrityVerified':True}
            with zipfile.ZipFile(p) as z:
                assert z.testzip() is None
                if 'fabric.mod.json' in z.namelist():
                    mod=json.loads(z.read('fabric.mod.json'));row['fabricDepends']=mod.get('depends',{});row['declaredModVersion']=mod.get('version');row['nestedJars']=mod.get('jars',[])
                contract=c.get('adapterContract',{});rows_to_check=dict(contract.get('classes',{}));rows_to_check.update(contract.get('bindings',{}));rows_to_check.update(contract.get('bindingClasses',{}))
                for name,pin in rows_to_check.items():assert hashlib.sha256(z.read(name)).hexdigest()==pin,'ABI contract mismatch '+name
                row['adapterContractVerified']=True;row['classEntries']=sum(n.endswith('.class') for n in z.namelist())
            row['status']='PINNED_COMPONENT_AND_ADAPTER_CONTRACT_VALIDATED_NOT_HARDWARE_TESTED'
            print(a['version'],base['loader'],'validated',flush=True)
        except Exception as failure:
            row={**base,'integrityVerified':False,'status':'COMPONENT_AUDIT_BLOCKED','error':str(failure)};print(a['version'],'BLOCKED',str(failure),flush=True)
        rows.append(row)
rows.sort(key=lambda row:(row['version'],row['loader']))
result={'checkedAt':datetime.datetime.now().astimezone().isoformat(),'componentCount':len(rows),'rows':rows,'physicalGameplayConfirmedVersions':['26.3','1.21.11'],'note':'Hashes, declared requirements and Java ABI pins are not headset gameplay certification. Existing Java production resolver must still enforce Minecraft/loader/dependency constraints.'}
(D/'COMPONENT_AUDIT.json').write_text(json.dumps(result,indent=2))
print(json.dumps({'components':len(rows),'passed':sum(x['integrityVerified'] for x in rows),'blocked':sum(not x['integrityVerified'] for x in rows)},indent=2))
