"""Promote only successfully resolved recipes; never manufacture physical acceptance."""
from pathlib import Path
import collections, datetime, hashlib, json, zipfile

ROOT=Path(__file__).resolve().parents[2]
D=ROOT/'Reports/version-rollout4095'
A=ROOT/'native/quest/src/main/assets'
BASE=ROOT/'Output/SPUDZWARE-QUEST-4094-LOADERS-AND-MENUS-SIGNED.apk'
assert hashlib.file_digest(BASE.open('rb'),'sha256').hexdigest()=='8c4a467f1c7ecc04cbb2a026f2403cd7adb217371b1b6a1134d4b11d4de02c1a'
with zipfile.ZipFile(BASE) as apk:
    baseline=json.loads(apk.read('assets/quest-vr-profiles.json'))
    confirmed=json.loads(apk.read('assets/quest-confirmed-play.json'))['profiles']
rows=json.loads((D/'MATRIX.json').read_text())['rows']
assert len(rows)==116
resolved=json.loads((D/'RESOLVED_PROFILES.json').read_text())['profiles']
key=lambda row:(row['minecraftVersion'],row.get('loaderType',row.get('loader')))
recipes={key(p):p for p in baseline['profiles']}
candidates={key(p):p for p in resolved}
changed=[]
for target in [('1.20.1','neoforge'),('1.21.1','neoforge')]:
    p=candidates[target]
    assert p['status']=='EXPERIMENTAL' and not p['validation']['headsetPassed']
    assert p['complete'] and p['integrationImplemented']
    assert p['compatibilityRuntime']['type']=='SINYTRA_CONNECTOR'
    before=recipes.get(target)
    if before:
        assert before['status']=='EXPERIMENTAL' and not before['validation']['headsetPassed']
        assert p['questVivecraft']==before['questVivecraft']
    recipes[target]=p
    changed.append({'minecraftVersion':target[0],'loader':target[1],
                    'previousLoaderVersion':None if before is None else before['loaderVersion'],
                    'loaderVersion':p['loaderVersion'],'reason':'Resolve the actual publisher loader and compatible Connector dependency requirements; no renderer or Vivecraft binary change.'})
for original in baseline['profiles']:
    if key(original)!=('1.21.1','neoforge'):assert original==recipes[key(original)]
data=baseline|{'revision':'quest4095-requested-release-loader-audit','profiles':list(recipes.values())}
encoded=json.dumps(data,ensure_ascii=False,separators=(',',':')).encode()
assert len(encoded)<4*1024*1024
(A/'quest-vr-profiles.json').write_bytes(encoded)
now=datetime.datetime.now().astimezone()
index=[]
physical={(p['minecraftVersion'],p.get('loaderType','fabric')):p for p in confirmed}
for row in rows:
    target=key(row);p=recipes.get(target);pin=physical.get(target)
    verified=p is not None and pin is not None and p['loaderVersion']==pin['loaderVersion'] and p['questVivecraft']['checksum']==pin['vivecraftSha256']
    record={'minecraftVersion':target[0],'loader':target[1],
            'upstreamAvailable':row.get('upstreamAvailable'),
            'publishedVersionCount':row.get('publishedVersionCount'),
            'physicalVerified':verified,'loaderVersion':p['loaderVersion'] if p else row.get('resolvedLoaderVersion','')}
    if p and row['status']=='RECIPE_VALIDATED':
        record.update(status='PHYSICALLY_VERIFIED' if verified else 'RECIPE_VALIDATED_UNTESTED',
                      reason='Exact user-confirmed Quest3S recipe.' if verified else 'Pinned Minecraft/Java/loader/Android OpenXR components resolved. Android installer execution and physical headset gameplay still require testing.')
    elif row.get('publishedVersionCount')==0:
        record.update(status='NOT_PUBLISHED',reason='The publisher does not list this loader for this Minecraft release. No substituted loader is installed.')
    elif not any(k[0]==target[0] for k in recipes):
        record.update(status='VR_PORT_REQUIRED',reason='No reviewed Android OpenXR Vivecraft component targets this game. A version-specific port is required; desktop Vivecraft and legacy YVR/Zink artifacts are not interchangeable.')
    elif 'does not satisfy' in row.get('reason',''):
        record.update(status='DEPENDENCY_REQUIRED',reason=row['reason'].split(': ',2)[-1]+'. A compatible bridge or native Android port is required.')
    elif 'No stable loader release' in row.get('reason',''):
        record.update(status='PRERELEASE_AND_VR_REVIEW_REQUIRED',reason='Only explicitly selectable prerelease loader metadata was found. A matching Android VR component and dependency recipe are still required.')
    else:
        record.update(status='DEPENDENCY_REQUIRED',reason='A loader is published, but no complete compatible native Android Vivecraft or Connector dependency recipe was resolved for this exact selection.')
    index.append(record)
support={'schemaVersion':1,'revision':'quest4095','checkedDate':now.date().isoformat(),
         'scope':'Publisher availability and recipe checks are separate from physical Quest acceptance. No device installation or gameplay test was performed.', 'rows':index}
payload=json.dumps(support,ensure_ascii=False,separators=(',',':')).encode()
assert len(payload)<256*1024
(A/'quest-loader-support.json').write_bytes(payload)
(D/'SUPPORT_MATRIX.json').write_text(json.dumps(support,indent=2))
(D/'CATALOG.json').write_text(json.dumps({'profiles':len(recipes),'bytes':len(encoded),'changed':changed,
    'unchangedPreviousRecipes':61,'runtimeBinariesChanged':0,'statusCounts':dict(collections.Counter(x['status'] for x in index)),
    'note':'Saved instances are never rewritten by this catalogue generation. Verified status is not broadened to untested loaders.'},indent=2))
targets=json.loads((D/'TARGETS.json').read_text())
lines=['SPUDZWARE QUEST 4095 - VERSION / LOADER CHECKS',
       'Ready means a resolved component recipe, not a claim of tested VR gameplay.',
       'Verified applies only to the exact user-tested Fabric combinations.',
       'Pre-1.19 releases are hidden from new Quest selection. Saved instances/worlds are retained.',
       '', 'Minecraft | Fabric | Quilt | Forge | NeoForge']
short={'PHYSICALLY_VERIFIED':'VERIFIED','RECIPE_VALIDATED_UNTESTED':'READY / UNTESTED','VR_PORT_REQUIRED':'ANDROID VR PORT NEEDED',
       'NOT_PUBLISHED':'NOT PUBLISHED','DEPENDENCY_REQUIRED':'VR DEPENDENCY NEEDED','PRERELEASE_AND_VR_REVIEW_REQUIRED':'PRERELEASE / VR REVIEW'}
for mc in targets['preserveConfirmedVersions']+targets['requestedVersions']:
    values={row['loader']:short[row['status']] for row in index if row['minecraftVersion']==mc}
    lines.append(mc+' | '+' | '.join(values[loader] for loader in ['fabric','quilt','forge','neoforge']))
lines+=['', 'Local scope: real production dependency resolvers and hash/ABI/metadata contracts. No Android processor or headset execution.',
        'Remaining ports: 1.21.3, 1.21.2, 1.20.2, 1.19.3, 1.19.1, 1.19 have no reviewed current Android OpenXR component.',
        'Native FML source modules compile. Packaging and Android ABI admission remain separate checks; see NATIVE_FML_PLAN.md and the timestamped probe reports. No output was accepted into this application.',
        'All existing native graphics, EGL/OpenXR, VLoader/Vivecraft binaries and working loading/handoff paths must remain unchanged.',
        'The original protected 4065 ZIP/APK and Old are not edited. No APK is installed by this workflow.']
(D/'SUPPORT_TABLE.txt').write_text('\n'.join(lines)+'\n')
print(json.dumps(json.loads((D/'CATALOG.json').read_text()),indent=2))
