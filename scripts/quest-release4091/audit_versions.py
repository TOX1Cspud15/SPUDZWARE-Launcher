"""Refresh the existing complete metadata audit, reusing only hash-matching immutable responses.
No device writes, account access, game launch or certification of untested versions.
"""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[2]
original=R/'scripts/quest-version4083/discover.py'
source=original.read_text()
source=source.replace("D=R/'Reports/version-support4083'", "D=R/'Reports/compatibility-release4091'")
source=source.replace("SPUDZWARE/4083 (local compatibility audit)","SPUDZWARE/4091 (local compatibility audit)")
reuse='''
 if key.startswith('mc-') and 'manifest' in globals() and manifest:
  old=R/'Reports/version-support4083/upstream'/(key+'.json')
  oldReceipt=old.with_name(key+'.receipt.json')
  entry=next((e for e in manifest['versions'] if e['url']==url),None)
  if old.is_file() and oldReceipt.is_file() and entry and entry.get('sha1'):
   data=old.read_bytes();saved=json.loads(oldReceipt.read_text())
   if saved.get('url')==url and hashlib.sha1(data).hexdigest()==entry['sha1']:
    p.write_bytes(data)
    receipt.write_text(json.dumps({'url':url,'reusedImmutableResponse':str(old),'sha1':entry['sha1'],'sha256':hashlib.sha256(data).hexdigest()},indent=2))
    return json.loads(data)
'''
needle=" p=S/(key+'.json');receipt=S/(key+'.receipt.json')\n"
assert source.count(needle)==1
source=source.replace(needle,needle+reuse)
source=source[:source.index("print(json.dumps({'official':")]
print('Refreshing official Minecraft, loader and Vivecraft metadata; preserving prior hash-verified responses',flush=True)
scope={'__file__':str(original),'__name__':'__main__'}
exec(compile(source,str(original),'exec'),scope)
D=R/'Reports/compatibility-release4091'
p=D/'COMPATIBILITY_MATRIX.json';matrix=json.loads(p.read_text())
for version in matrix['versions']:
    mc=version['minecraftVersion']
    version['userConfirmedQuestGameplay']=mc in ('1.21.11','26.3')
    version['confirmedCombination']=None
    if mc in ('1.21.11','26.3'):
        version['confirmedCombination']={'loader':'fabric','loaderVersion':'0.19.5','hardware':'Quest3S','evidence':'User-confirmed playable normal gameplay;26.3 on exact4090;1.21.11 historical working baseline','otherLoadersVerified':False}
        version['loaders']['fabric']['physicalStatus']='USER_CONFIRMED_PLAYABLE_EXACT_COMBINATION'
matrix['note']+=' Current user-confirmed combinations:1.21.11/Fabric0.19.5 and26.3/Fabric0.19.5 on Quest3S. Other rows remain unverified; native/shared component checks are not physical gameplay tests.'
p.write_text(json.dumps(matrix,indent=2))
print(json.dumps({'officialVersions':matrix['totalOfficial'],'stableReleases':matrix['stableCount'],'latest':matrix['latest'],'userConfirmedVersions':['1.21.11','26.3'],'report':str(p)},indent=2))
