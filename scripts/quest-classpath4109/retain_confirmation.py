"""Retain an exact user-confirmed recipe for a later reviewed APK; never edit the device/catalog."""
from pathlib import Path
import json,subprocess,re,datetime
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-classpath4109';case=json.loads((dest/'DEVICE_TEST_RESULTS.json').read_text())
assert case.get('physicalGameplayConfirmed') and case['physicalResult']=='World is playable in both eyes'
base=['C:/Users/dmcgu/AppData/Local/Android/Sdk/platform-tools/adb.exe','-s','340YC10G9Z02D1','exec-out','run-as','net.spudzware.launcher.quest','head','-c','2097152']
def read(path):
    result=subprocess.run(base+[path],capture_output=True,timeout=15);assert result.returncode==0 and len(result.stdout)<2097152;return json.loads(result.stdout)
iid=case['instanceId'];sid=case['sessionId'];assert re.fullmatch(r'[a-f0-9-]{36}',iid) and re.fullmatch(r'\d{8}-\d{6}-[a-f0-9-]{36}',sid)
launch=read('files/native-content/'+iid+'/launches/'+sid+'/instance.json');generation=launch['receiptGeneration'];assert re.fullmatch(r'[a-f0-9-]{36}',generation)
receipt=read('files/native-content/'+iid+'/runtime4010/generations/'+generation+'/installed.json');recipe=receipt['questRecipe'];vr=recipe['questVivecraft'];java=recipe['javaRuntime'];renderer=recipe['questRenderer']
assert launch['minecraftVersion']==case['minecraftVersion']==recipe['minecraftVersion'] and launch['loader']==case['loader']==recipe['loaderType'] and launch['loaderVersion']==case['loaderVersion']==recipe['loaderVersion']
pin={'minecraftVersion':case['minecraftVersion'],'loaderType':case['loader'],'loaderVersion':case['loaderVersion'],'javaMajor':java['majorVersion'],'javaArtifactSha256':java['artifact']['checksum'],'nativeGeneration':renderer['nativeGeneration'],'windowSystem':renderer['windowSystem'],'vivecraftVersion':vr['version'],'vivecraftSha256':vr['checksum'],'vivecraftReleaseTagRevision':vr['sourceRevision'],'userConfirmed':True,'testedDevice':'Quest3S','testedBuild':case['versionCode'],'testedApkSha256':'9983c0d98f78b8ecbbb36de59e821b0e764e2392529830f17f825bfc4256d4b7','testedSessionId':sid,'evidence':'User explicitly reported world playable in BOTH physical eyes on Quest4109 after normal Play; exact session'+sid,'recipe':recipe}
path=dest/'RETAINED_USER_CONFIRMATIONS.json';data=json.loads(path.read_text()) if path.exists() else {'schemaVersion':1,'scope':'Exact physical confirmations retained for a later APK; no source/device catalog edited','profiles':[]}
key=lambda p:(p['minecraftVersion'],p['loaderType'],p['loaderVersion'])
old=next((p for p in data['profiles'] if key(p)==key(pin)),None)
if old:assert old==pin
else:data['profiles'].append(pin)
path.write_text(json.dumps(data,indent=2));(dest/('TESTED_RECEIPT_'+case['minecraftVersion']+'.json')).write_text(json.dumps(receipt,indent=2))
print('Retained exact tested recipe:',case['minecraftVersion'],case['loader'],case['loaderVersion'],'from actual generation',generation,'; source/device catalog unchanged')
