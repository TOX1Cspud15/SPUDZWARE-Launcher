"""Verify the signed Quest component fix against the published 4137 baseline."""
from pathlib import Path
import hashlib,json,re,shutil,sys,xml.etree.ElementTree as ET,zipfile
R=Path('D:/SPUDZWARE/New');B=R/'Build/quest-fresh4138';REPORT=R/'Reports/quest-fresh-install4138'
sys.path.insert(0,str(R/'scripts/serverpc-releases'))
from verify_apk import CERT,JAVA,SDK,manifest_without_version,payload,run,sha
BASE=R/'Output/Meta-4137/SPUDZWARE Launcher Meta.apk';APK=B/'launcher/quest/outputs/apk/release/quest-release.apk'
assert sha(BASE)=='d90854f39c9b350a7a6df7d84ba0ec7da7f55d94bff7c18923d03433d7a3e81e'
with zipfile.ZipFile(BASE) as old,zipfile.ZipFile(APK) as new:
 assert new.testzip() is None
 changed={}
 for prefix in ['assets/','lib/','res/']:
  a,b=payload(old,prefix),payload(new,prefix)
  changed[prefix]=sorted(n for n in a.keys()|b.keys() if a.get(n)!=b.get(n))
 assert all(not v for v in changed.values()),changed
 assert old.read('resources.arsc')==new.read('resources.arsc')
 native_count=len(payload(new,'lib/'));asset_count=len(payload(new,'assets/'))
signature=run(JAVA,'-Xmx128m','-jar',SDK/'lib/apksigner.jar','verify','--verbose','--print-certs',APK)
assert f'Signer #1 certificate SHA-256 digest: {CERT}' in signature and 'Number of signers: 1' in signature
badging=run(SDK/'aapt2.exe','dump','badging',APK)
assert "name='net.spudzware.launcher.quest' versionCode='4138' versionName='0.7.26'" in badging
normalize=lambda p:[re.sub(r' \(line=\d+\)$','',v) for v in manifest_without_version(p)]
assert normalize(BASE)==normalize(APK),'Unexpected permissions or manifest change'
run(SDK/'zipalign.exe','-c','4',APK)
tests=[]
for project in ['quest','shared']:
 for p in (B/f'launcher/{project}/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
  x=ET.parse(p).getroot();assert int(x.attrib['failures'])==0 and int(x.attrib['errors'])==0 and int(x.attrib['skipped'])==0,str(p)
  tests.append({'suite':x.attrib['name'],'tests':int(x.attrib['tests'])});shutil.copy2(p,REPORT/p.name)
assert any(t['suite'].endswith('QuestSessionFrames4138Test') and t['tests']==8 for t in tests)
assert any(t['suite'].endswith('QuestSurfaceHandoff4137Test') and t['tests']==9 for t in tests)
assert any(t['suite'].endswith('QuestRuntimeComponentUpgradeTest') and t['tests']==3 for t in tests)
matrix=json.loads((REPORT/'PROVIDER-MATRIX.json').read_text())
assert len(matrix['providers'])==40 and all(p['lifecyclePassed'] and p['startupWaitsAudited']==1 for p in matrix['providers'])
baseline=json.loads((REPORT/'BASELINE.json').read_text());assert baseline['failures']==6
def classes(folder):
 result={}
 for project in ['quest','shared']:
  jar=folder/f'{project}/intermediates/compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar'
  if jar.exists():
   with zipfile.ZipFile(jar) as z:
    for n in z.namelist():
     if n.endswith('.class'):result[project+'/'+n]=hashlib.sha256(z.read(n)).hexdigest()
  path=folder/f'{project}/intermediates/javac/release/compileReleaseJavaWithJavac/classes'
  for f in path.rglob('*.class'):result[project+'/'+f.relative_to(path).as_posix()]=sha(f)
 return result
before=classes(R/'Build/quest-surface4137/launcher');after=classes(B/'launcher');assert before and after
changes=sorted(n for n,v in before.items() if after.get(n)!=v)
assert set(changes)=={'shared/net/spudzware/nativecore/runtime/vr/VrArchivePort.class','quest/net/spudzware/launcher/quest/BuildConfig.class'},changes
added=sorted(after.keys()-before.keys());removed=sorted(before.keys()-after.keys());assert not removed,removed
assert added==['shared/net/spudzware/nativecore/runtime/vr/QuestRunningFramePatch.class'],added
dest=R/'Output/Meta-4138';dest.mkdir(exist_ok=True);target=dest/'SPUDZWARE Launcher Meta.apk'
if target.exists():assert sha(target)==sha(APK),'Do not overwrite a different release'
else:shutil.copy2(APK,target)
notes='Quest Minecraft startup and VR resume fix: keep the OpenXR frame loop running while the headset prepares to display the game. Retain stopped-session protection and automatically refresh the managed VR component for existing instances. Worlds, mods, settings, renderer and native libraries are preserved.'
(dest/'RELEASE-NOTES.txt').write_text(notes+'\n',encoding='utf-8');(dest/'SHA256SUMS.txt').write_text(sha(target)+'  '+target.name+'\n')
proof={'version':'0.7.26','versionCode':4138,'packageId':'net.spudzware.launcher.quest','artifact':str(target),'size':target.stat().st_size,'sha256':sha(target),'signerSha256':CERT,'unchangedPayload':changed,'nativeLibrariesByteIdentical':native_count,'assetsByteIdentical':asset_count,'resourcesByteIdentical':True,'changedClasses':changes,'newClasses':added,'automatedTests':sum(t['tests'] for t in tests),'testSuites':tests,'providerLifecycleChecks':40,'baselineFailuresReproduced':6,'physicalHeadsetVerified':False,'headsetFailureLogCaptured':False,'installed':False,'published':False}
(REPORT/'VERIFIED.json').write_text(json.dumps(proof,indent=2));(REPORT/'SIGNATURE.txt').write_text(signature);(REPORT/'BADGING.txt').write_text(badging)
print(json.dumps(proof,indent=2))
