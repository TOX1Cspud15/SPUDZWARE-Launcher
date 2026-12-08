from pathlib import Path
import hashlib,json,re,subprocess,zipfile,xml.etree.ElementTree as ET,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/loader-catalog4094';B=R/'Build/loader-readiness';old=R/'Output/SPUDZWARE-QUEST-4093-LOADER-READINESS-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],encoding='utf-8',stderr=subprocess.STDOUT)
assert sha(old)=='27f53a31608d2926de0feedab1a8285d76ba2724dfc20ca14c68b2253a81bbd6'
newassets={x['newAsset'] for x in json.loads((D/'FAMILY_PACKAGES.json').read_text())}
allowed={'assets/quest-vr-profiles.json','assets/quest-confirmed-play.json','assets/quest-vivecraft-components.json','assets/spudzware-runtime.json','AndroidManifest.xml'}
with zipfile.ZipFile(old) as a,zipfile.ZipFile(built) as b:
 assert b.testzip() is None
 def stable(n):return not n.endswith('/') and n not in allowed and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 left={n for n in a.namelist() if stable(n)};right={n for n in b.namelist() if stable(n)}
 assert right-left=={'assets/'+n for n in newassets};assert not left-right
 for n in left:assert a.read(n)==b.read(n),'Unrelated payload changed: '+n
 natives=[n for n in left if n.startswith('lib/')];assert len(natives)==18
 prior=json.loads(a.read('assets/spudzware-runtime.json'));current=json.loads(b.read('assets/spudzware-runtime.json'));overrides=current['nativeGenerations']['ANDROID_LWJGL34']['javaAssetsByMinecraft']
 for mc in ['26.1','26.1.1']:
  entry=overrides.pop(mc)[0];oldentry=prior['nativeGenerations']['ANDROID_LWJGL34']['javaAssetsByMinecraft']['26.1.2'][0];assert entry==oldentry|{'minecraftVersion':mc}
 assert prior==current,'Existing runtime selection changed'
 prior=json.loads(a.read('assets/quest-vr-profiles.json'));current=json.loads(b.read('assets/quest-vr-profiles.json'));lookup={(x['minecraftVersion'],x['loaderType']):x for x in current['profiles']}
 for x in prior['profiles']:assert x==lookup[(x['minecraftVersion'],x['loaderType'])]
 assert len(current['profiles'])==62 and len(b.read('assets/quest-vr-profiles.json'))<4*1024*1024
 prior=json.loads(a.read('assets/quest-confirmed-play.json'));current=json.loads(b.read('assets/quest-confirmed-play.json'));assert current['profiles'][:2]==prior['profiles'];assert {(x['minecraftVersion'],x['loaderType']) for x in current['profiles']}=={(mc,'fabric') for mc in ['1.21.11','26.3','26.2','26.1.2']}
 prior=json.loads(a.read('assets/quest-vivecraft-components.json'));current=json.loads(b.read('assets/quest-vivecraft-components.json'));assert current['components'][:len(prior['components'])]==prior['components'];assert len(current['components'])==len(prior['components'])+3
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
sig=run(jdk/'java.exe','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert 'certificate SHA-256 digest: '+cert in sig;(D/'SIGNATURE.txt').write_text(sig)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4094'" in badging;(D/'BADGING.txt').write_text(badging);assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
base=R/'Build/openal-events4092';manifest=Path('quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml')
def contract(p):
 x=ET.parse(p).getroot()
 for k in list(x.attrib):
  if k.endswith('versionCode') or k.endswith('versionName'):x.attrib.pop(k)
 return ET.tostring(x)
assert contract(base/manifest)==contract(B/manifest)
classes='intermediates/javac/release/compileReleaseJavaWithJavac/classes';changes=[]
allowedclasses={'quest':{'BuildConfig','QuestActivity','QuestReleasePolicy'},'shared':{'NativeCatalog','QuestVersionManifest','QuestHostVersionAdmission','QuestRuntimeHost','QuestRuntimeHost$Home','FabricResolver','LoaderLibraries','NeoForgeResolver'}}
for mod in ['quest','shared']:
 l={p.relative_to(base/mod/classes).as_posix():p for p in (base/mod/classes).rglob('*.class')};r={p.relative_to(B/mod/classes).as_posix():p for p in (B/mod/classes).rglob('*.class')};assert not set(l)-set(r);assert set(r)-set(l)<=({'net/spudzware/nativecore/runtime/loader/QuestHostLoaderContract.class'} if mod=='shared' else set())
 changed=[n for n in l if sha(l[n])!=sha(r[n])];debugonly=[]
 for n in changed:
  if mod=='quest' and Path(n).stem.startswith('QuestActivity$'):
   import tempfile
   tool=R/'Build/loader-readiness/method-check';cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');asmcp=';'.join(str(next((cache/k/'9.9').rglob('*.jar'))) for k in ['asm','asm-tree']);tool.mkdir(exist_ok=True)
   run(jdk/'javac.exe','-cp',asmcp,'-d',tool,R/'scripts/openal-events4092/NormalizeClass.java')
   assert run(jdk/'java.exe','-Xmx128m','-cp',str(tool)+';'+asmcp,'NormalizeClass',l[n])==run(jdk/'java.exe','-Xmx128m','-cp',str(tool)+';'+asmcp,'NormalizeClass',r[n]),n
   debugonly.append(n)
 assert {Path(n).stem for n in changed if n not in debugonly}<=allowedclasses[mod],changed
 changes.append({'module':mod,'changedComparedTo4092':changed,'debugOnly':debugonly,'unchangedClasses':len(l)-len(changed)})
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');cp=';'.join(str(next((cache/k/'9.9').rglob('*.jar'))) for k in ['asm','asm-tree']);out=B/'method-check';out.mkdir(exist_ok=True);run(jdk/'javac.exe','-cp',cp,'-d',out,R/'scripts/quest-release4091/MethodHashes.java')
name=Path('quest')/classes/'net/spudzware/launcher/quest/QuestActivity.class'
def methods(p):return dict(line.rsplit(' ',1) for line in run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'MethodHashes',p).splitlines())
l=methods(base/name);r=methods(B/name);changed=[m for m in l if l[m]!=r.get(m)];allowedmethods={'<init>','chooseLoader','publicPlayAllowed','savedPlayCandidate','runtimeActionAllowed','selected','draw','home','overall','stateLabel','installationPage','readyDetails'}
assert all(m.split('(')[0] in allowedmethods or 'refreshLoaderChoices' in m for m in changed),changed
(D/'ACTIVITY_METHODS.json').write_text(json.dumps({'changed':changed,'added':sorted(set(r)-set(l)),'allOtherMethodsIdenticalTo4092':True},indent=2))
for path,pin in json.loads((R/'Reports/openal-events4092/CHECKPOINT.json').read_text())['protected'].items():assert sha(path)==pin,path
for row in json.loads((D/'FAMILY_PACKAGES.json').read_text()):
 p=R/'native/quest/src/main/assets'/row['newAsset'];assert sha(p)==row['sha256']
 with zipfile.ZipFile(row['source']) as a,zipfile.ZipFile(p) as b:
  assert set(a.namelist())==set(b.namelist());assert [n for n in a.namelist() if a.read(n)!=b.read(n)]==row['changedEntries']
target=R/'Output/SPUDZWARE-QUEST-4094-LOADERS-AND-MENUS-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Never overwrite delivered APK'
else:shutil.copy2(built,target)
record={'apk':str(target),'sha256':sha(target),'bytes':target.stat().st_size,'versionCode':4094,'certificateSha256':cert,'nativeLibrariesByteIdentical':18,'allExistingGraphicsAndVivecraftBinaryAssetsUnchanged':True,'newVivecraftCandidateCompiledClassesUnchanged':True,'manifestLifecycleUnchangedExceptVersion':True,'existingProfilesUnchanged':51,'totalProfiles':62,'confirmedFabricVersions':['1.21.11','26.3','26.2','26.1.2'],'newLoaderHeadsetTesting':'NOT VERIFIED','menuPhysicalLatency':'NOT TESTED','installed':False,'protectedCheckpointsUnchanged':True,'classes':changes}
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-4094-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n');print(json.dumps({k:v for k,v in record.items() if k!='classes'},indent=2))
