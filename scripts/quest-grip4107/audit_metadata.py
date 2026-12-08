from pathlib import Path
import json,hashlib,urllib.request,datetime,time
R=Path(__file__).resolve().parents[2];D=R/'Reports/quest-grip4107';D.mkdir(exist_ok=True,parents=True)
P=json.loads((R/'native/quest/src/main/assets/quest-vr-profiles.json').read_text())['profiles']
def digest(b):return hashlib.sha256(b).hexdigest()
def changes(a,b,p=''):
    if isinstance(a,dict) and isinstance(b,dict):
        rows=[]
        for k in sorted(set(a)|set(b)):
            if k.startswith('spudzware') or k=='javaVersion':continue
            if k not in a or k not in b:rows.append(p+'/'+k)
            else:rows+=changes(a[k],b[k],p+'/'+k)
        return rows
    if isinstance(a,list) and isinstance(b,list):
        if len(a)!=len(b):return [p+'/length']
        return [x for i in range(len(a)) for x in changes(a[i],b[i],p+'/'+str(i))]
    return [] if a==b else [p]
rows=[];cache=D/'upstream';cache.mkdir(exist_ok=True)
for recipe in P:
    loader=recipe['loaderType'];mc=recipe['minecraftVersion'];ref=recipe.get('loaderProfile',recipe.get('fabricProfile'))
    metadata=recipe.get('resolvedLoaderMetadata') or recipe.get('compatibilityRuntime',{}).get('launchMetadata')
    row={'minecraft':mc,'loader':loader,'version':recipe.get('loaderVersion'),'hasReviewedSnapshot':bool(metadata),'complete':recipe.get('complete',False)}
    if not isinstance(ref,dict) or not ref.get('url'):
        row['result']='NO_MUTABLE_PROFILE_DOWNLOAD';rows.append(row);continue
    url=ref['url'];row['url']=url;file=cache/(hashlib.sha256(url.encode()).hexdigest()+'.json')
    try:
        if file.exists():raw=file.read_bytes()
        else:
            with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE pinned Quest metadata audit'}),timeout=30) as res:raw=res.read(4*1024*1024)
            file.write_bytes(raw)
        fresh=json.loads(raw);expected=ref.get('checksum','');row.update(expectedSha256=expected,upstreamSha256=digest(raw),bytes=len(raw),matchesRecordedChecksum=digest(raw)==expected)
        if metadata:
            diff=changes(metadata,fresh);row['semanticChanges']=diff
            names=[x['name'] for x in metadata.get('libraries',[])];pins=recipe.get('loaderChecksums',{})
            row['allSnapshotLibraryPinsPresent']=bool(names) and len(set(names))==len(names) and all(x in pins and pins[x].get('size',0)>0 and len(pins[x].get('checksum',''))==64 for x in names)
            row['extraPins']=sorted(set(pins)-set(names))
            row['result']='DATE_ONLY_PROFILE_DRIFT' if diff and set(diff)<= {'/time','/releaseTime'} else 'SNAPSHOT_MATCHES_UPSTREAM' if not diff else 'EXECUTABLE_METADATA_CHANGED_REVIEW_REQUIRED'
        else:row['result']='SNAPSHOT_MISSING_NEEDS_REVIEWED_RECOVERY'
    except Exception as e:row['result']='UPSTREAM_UNAVAILABLE';row['error']=type(e).__name__+': '+str(e)
    rows.append(row);print(mc,loader,row['result'],flush=True)
(D/'METADATA_AUDIT.json').write_text(json.dumps({'timeUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'profiles':rows,'counts':{k:sum(x['result']==k for x in rows) for k in sorted(set(x['result'] for x in rows))},'physicalVerification':'No new gameplay verification from this audit'},indent=2))
print('Audited',len(rows),'recipes; report saved',flush=True)
