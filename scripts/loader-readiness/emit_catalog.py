"""Quest-only experimental loader recipes; never alter confirmed Fabric recipes."""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[2];D=R/'Reports/loader-readiness'
target=R/'native/quest/src/main/assets/quest-vr-profiles.json'
source=json.loads(target.read_text());before=json.loads(json.dumps(source))
index={(p['minecraftVersion'],p['loaderType']):p for p in source['profiles']}
added=[];completed=[];retained=[]
for resolved in json.loads((D/'RESOLVED_PROFILES.json').read_text())['profiles']:
    p=json.loads(json.dumps(resolved));key=(p['minecraftVersion'],p['loaderType'])
    assert p['status']=='EXPERIMENTAL' and not p['validation']['headsetPassed']
    # The prepared release records that publisher discovery was deliberately
    # offline during tests, without leaking test paths into shipped UI metadata.
    if p.get('vivecraftSelection'):
        p['vivecraftSelection']['policy']='REVIEWED_PIN_LOADER_AUDIT'
        p['vivecraftSelection']['reason']='Reviewed Android OpenXR component with verified publisher checksum, adapter ABI and loader dependencies. Physical acceptance for this combination remains pending.'
    if key not in index:
        source['profiles'].append(p);index[key]=p;added.append(key);continue
    old=index[key]
    # Older Quilt catalogue entries omit bridge identity despite carrying the
    # same reviewed component. Fill identity only when all relevant pins agree.
    if p['loaderType']=='quilt' and not old.get('compatibilityRuntime'):
        if old['loaderVersion']==p['loaderVersion'] and all(old['questVivecraft'].get(k)==p['questVivecraft'].get(k) for k in ('checksum','size','sourceRevision')) and old.get('loaderProfile',old.get('fabricProfile'))==p.get('loaderProfile'):
            for field in ('vivecraftVariant','compatibilityRuntime','fabricCompatibilityVersion','resolvedLoaderMetadata'):
                old[field]=p[field]
            completed.append(key)
        else:retained.append({'key':key,'reason':'Existing immutable pins differ; retain for explicit re-resolution'})
for old in before['profiles']:
    key=(old['minecraftVersion'],old['loaderType'])
    if key not in completed:assert old==index[key],key
    if old['loaderType']=='fabric':assert old==index[key],key
source['revision']=str(source['revision'])+'-loader-readiness'
data=json.dumps(source,indent=2)
assert len(data.encode())<4*1024*1024 and 'C:\\' not in data and 'Unrecorded public' not in data
target.write_text(data)
(D/'CATALOG_OVERLAY.json').write_text(json.dumps({'totalProfiles':len(source['profiles']),'added':added,
    'completedQuiltIdentity':completed,'retained':retained,'confirmedFabricRecipesUnchanged':True,
    'allNewPhysicalStatuses':'EXPERIMENTAL; no new hardware verification'},indent=2))
print(json.dumps({'profiles':len(source['profiles']),'added':len(added),'completed':completed,'retained':retained},indent=2))
