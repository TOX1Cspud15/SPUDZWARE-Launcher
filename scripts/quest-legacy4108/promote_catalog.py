"""Promote only a complete measured host matrix; never grant physical acceptance."""
from pathlib import Path
import json,hashlib,zipfile,shutil
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';assets=root/'native/quest/src/main/assets'
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def encode(value):return json.dumps(value,ensure_ascii=False,indent=2)+'\n'
boundary=json.loads((dest/'START_BOUNDARY.json').read_text());matrix=json.loads((dest/'MATRIX.json').read_text())['rows'];expected=json.loads((dest/'LOADER_INPUTS.json').read_text())['pairs']
assert len(matrix)==len(expected)==40
for item in matrix:assert item['status']==('HOST_COMPOSITION_AND_ARCHIVE_PASSED' if item['published'] else 'NOT_PUBLISHED'),item
recipes=json.loads((dest/'RESOLVED_PROFILES.json').read_text())['profiles'];assert len(recipes)==39
key=lambda p:(p['minecraftVersion'],p['loaderType'])
assert {key(p) for p in recipes}=={(p['minecraftVersion'],p['loader']) for p in expected if p['published']}
assert all(p['status']=='EXPERIMENTAL' and not p['validation']['headsetPassed'] for p in recipes)
for name in ['quest-vr-profiles.json','quest-vivecraft-components.json','quest-confirmed-play.json']:
    assert sha(assets/name)==boundary['files']['native/quest/src/main/assets/'+name],'Inspect current source instead of overwriting another edit: '+name
before=json.loads((assets/'quest-vr-profiles.json').read_text());old={key(p):p for p in before['profiles']};merged=dict(old)
for recipe in recipes:merged[key(recipe)]=recipe
after=dict(before,revision='quest4108-ten-version-four-loader-components',profiles=list(merged.values()))
assert all(merged[k]==v for k,v in old.items() if k not in {key(p) for p in recipes})
confirmed=json.loads((assets/'quest-confirmed-play.json').read_text())['profiles'];assert len(confirmed)==6
assert all(merged[key(p)]==old[key(p)] for p in confirmed)
fixture=json.loads((dest/'MATRIX_FIXTURE.json').read_text());catalog=fixture['componentCatalog'];prepared=json.loads((dest/'PREPARED_COMPONENTS.json').read_text())['components']
with zipfile.ZipFile(root/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk') as apk:baseline=json.loads(apk.read('assets/spudzware-runtime.json'))
known=[baseline['quest']['adapterContract']]+baseline['quest']['adapterContracts'];contracts=[]
for row in prepared:
    contract=row['component']['adapterContract']
    if contract not in known and contract not in contracts:contracts.append(contract)
profile_bytes=encode(after).encode();catalog_bytes=encode(catalog).encode();assert len(profile_bytes)<=8*1024*1024 and len(catalog_bytes)<=4*1024*1024
for row in prepared:
    artifact=row['component']['artifact'];source=Path(row['preparedJar']);assert sha(source)==artifact['checksum'];target=assets/artifact['asset'];assert target.resolve().is_relative_to(assets.resolve());target.parent.mkdir(parents=True,exist_ok=True)
    if target.exists():assert sha(target)==sha(source)
    else:shutil.copy2(source,target)
(assets/'quest-vr-profiles.json').write_bytes(profile_bytes);(assets/'quest-vivecraft-components.json').write_bytes(catalog_bytes)
contract_path=root/'native/quest/runtime/legacy4108-contracts.json';contract_path.write_text(encode({'schemaVersion':1,'contracts':contracts}))
assert sha(assets/'quest-confirmed-play.json')==boundary['files']['native/quest/src/main/assets/quest-confirmed-play.json']
result={'sourceBuiltComponents':len(prepared),'completeHostRecipes':39,'notPublished':['1.21.2/forge'],'totalProfiles':len(after['profiles']),'profileBytes':len(profile_bytes),'catalogBytes':len(catalog_bytes),'newExactContracts':len(contracts),'sixConfirmedConfigurationsPreserved':True,'hardwareTested':False}
(dest/'CHECKED_METADATA_PROMOTION.json').write_text(encode(result));print(json.dumps(result,indent=2))
