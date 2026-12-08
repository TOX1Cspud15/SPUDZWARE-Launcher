"""Deliver home time4102 only after proving its frozen game-launch boundary."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,xml.etree.ElementTree as ET,zipfile
from PIL import Image,ImageChops
from source_boundary import verify_source,compare_compiled_activity
R=Path(__file__).resolve().parents[2];D=R/'Reports/time4102';B=R/'Build/loader-readiness';BASE='checkpoint/quest4101-voxel-world-candidate'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
prior=R/'Output/SPUDZWARE-QUEST-4101-VOXEL-WORLD-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='22d1e97ceefe85f442327ac072011109d97584cca6bf2bfdc67548ecafff1e05'
home='lib/arm64-v8a/libspudzware_quest.so';native=R/'Build/time4102/native/libspudzware_quest.so'
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 def stable(n):return not n.endswith('/') and n!='AndroidManifest.xml' and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 before={n for n in old.namelist() if stable(n)};after={n for n in new.namelist() if stable(n)};assert before==after
 changed={n for n in before if old.read(n)!=new.read(n)};assert changed=={home},changed
 assert hashlib.sha256(new.read(home)).hexdigest()==sha(native)
 natives={n:hashlib.sha256(new.read(n)).hexdigest() for n in before if n.startswith('lib/')};assert len(natives)==18
 assert len([n for n in before if n.startswith('assets/')])==94
 reference=R/'Build/time4102/home4101.so';reference.write_bytes(old.read(home))
(D/'NATIVE_HASHES.json').write_text(json.dumps(natives,indent=2))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');tools=sdk/'build-tools/35.0.0';jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-Xmx128m','-jar',tools/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(tools/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4102'" in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(tools/'zipalign.exe','-c','-v','4',built)
def manifest(p):
 x=ET.parse(p).getroot()
 for k in list(x.attrib):
  if k.endswith('versionCode') or k.endswith('versionName'):x.attrib.pop(k)
 return ET.tostring(x)
assert manifest(D/'BASELINE_MANIFEST.xml')==manifest(B/'quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml')
classChanges=[];prefix='net/spudzware/launcher/quest/'
for module,before in json.loads((D/'BASELINE_CLASSES.json').read_text()).items():
 folder=B/module/'intermediates/javac/release/compileReleaseJavaWithJavac/classes';after={p.relative_to(folder).as_posix():sha(p) for p in folder.rglob('*.class')}
 assert before.keys()<=after.keys();changed=[n for n in before if before[n]!=after[n]];added=sorted(after.keys()-before.keys())
 assert set(changed)<={prefix+n+'.class' for n in ['BuildConfig','QuestActivity','QuestActivity$1','QuestActivity$2','QuestActivity$3']},(module,changed)
 assert set(added)<={prefix+'QuestEnvironmentTime.class'},(module,added)
 assert module!='shared' or not changed+added
 classChanges.append(dict(module=module,unchanged=len(before)-len(changed),changed=changed,added=added))
 for n in changed:
  name=Path(n).stem
  code=run(jdk/'javap.exe','-J-Dfile.encoding=UTF-8','-p','-c','-constants','-s',folder/n)
  (D/f'CURRENT_{name}.javap').write_text(code,encoding='utf-8')
  baseline=(D/f'BASELINE_{name}.javap').read_text(encoding='utf-8')
  if name=='BuildConfig':
   normalized=code.replace('0.7.0-quest-day-night102','0.7.0-quest-voxel-world101').replace('VERSION_CODE = 4102;','VERSION_CODE = 4101;').replace('// int 4102','// int 4101')
   assert normalized==baseline
  elif name=='QuestActivity':
   (D/'COMPILED_ACTIVITY_METHOD_BOUNDARY.json').write_text(json.dumps(compare_compiled_activity(baseline,code),indent=2))
  else:assert code==baseline,('Anonymous class operations changed',name)
boundary=verify_source()
ndk=sdk/'ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin'
def needed(p):return sorted(re.findall(r'Shared library: \[(.*?)\]',run(ndk/'llvm-readelf.exe','-d',p)))
def jni(p):return sorted(set(n.split()[-1] for n in run(ndk/'llvm-nm.exe','-D','--defined-only',p).splitlines() if n.split()[-1].startswith('Java_')))
extra='Java_net_spudzware_launcher_quest_QuestActivity_nativeEnvironmentTime'
assert needed(reference)==needed(native) and set(jni(native))==set(jni(reference))|{extra}
boundary.update(dynamicDependenciesUnchanged=needed(native),existingJniExportsPreserved=True,newJniExports=[extra])
(D/'SOURCE_BOUNDARY.json').write_text(json.dumps(boundary,indent=2))
tests=[];verified=D/'verified-tests';verified.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
 a=ET.parse(p).getroot().attrib;assert int(a['failures'])==int(a['errors'])==int(a['skipped'])==0,a
 shutil.copy2(p,verified/p.name);tests.append(dict(suite=a['name'],tests=int(a['tests'])))
assert sum(x['tests'] for x in tests)==83,tests
(D/'TESTS.json').write_text(json.dumps(dict(tests=83,failures=0,skipped=0,suites=tests),indent=2))
assert json.loads((D/'GRADLE_BUILD.json').read_text())['result']=='PASSED'
assert json.loads((D/'NATIVE_BUILD.json').read_text())['result']=='PASSED'
geometry=json.loads((D/'GEOMETRY_METRICS.json').read_text());assert len(geometry)==12
assert 'PASS:12 legacy scene meshes byte-identical' in (D/'GEOMETRY_CHECKS.txt').read_text()
assert all(e['vertices']<=[160000,280000,390000][e['quality']] and e['waterfalls']==3 and e['materialKindsPresent']==16 and e['integerGrassTerracesAndWaterShore'] for e in geometry)
gpu=json.loads((D/'GLES_PREVIEW.json').read_text());assert gpu['legacyAndHomeProgramsCompiledAndLinked'] and gpu['retainedLegacyShaderMatchesOldProgramPixelForPixel'] and gpu['productionPanelAndSkinRenderedInSixExistingPlacements']
assert gpu['productionShaderAnimationChangesTheRenderedFrame']
assert gpu['loadingShaderPixelEquivalentForAll3TimePresets'] and gpu['threeHomeTimePresetsRenderDistinctlyWithNightEmissiveLanterns']
assert gpu['allThreePresetsHaveDistinctStereoViews']
for mode in ['DAY','SUNSET','NIGHT']:assert (D/f'ENVIRONMENT_{mode}.png').exists() and (D/f'APPEARANCE_{mode}.png').exists()
assert gpu['all16ProductionMaterialKindsRenderedWithoutGlErrors'] and (D/'MATERIAL_SWATCHES.png').exists()
binary=native.read_bytes()
for name in ['legacy.vert','legacy.frag','home.vert','home.frag']:assert (D/name).read_text().encode() in binary,('Shader missing from native package',name)
assert all(r['glError']==0 for r in gpu['results']) and not gpu['hardwareQuestTested']
left=Image.open(D/'ENVIRONMENT_LEFT.png').convert('RGB');right=Image.open(D/'ENVIRONMENT_RIGHT.png').convert('RGB');assert ImageChops.difference(left,right).getbbox() is not None
for side in ['LEFT','RIGHT']:
 for pose in ['STANDING','SITTING','FENCE']:
  im=Image.open(D/f'LAUNCHER_{side}_{pose}.png');assert im.size==(1280,720) and len(im.getcolors(10000000))>1000
for n in ['DECK_DETAIL','VILLAGE','ISLAND']:assert (D/f'ENVIRONMENT_{n}.png').exists()
protected=json.loads((R/'Reports/deck4098/CHECKPOINT.json').read_text())['protected']
for p,pin in protected.items():assert sha(p)==pin,p
target=R/'Output/SPUDZWARE-QUEST-4102-DAY-NIGHT-OPTIMIZED-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Refusing to overwrite delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4102,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,installed=False,
 gameNativeLibrariesByteIdenticalTo4101=17,onlyChangedNativeLibrary=home,all94AssetsProfilesAndPhysicalPinsIdentical=True,productionClasses=classChanges,
 sourceBoundary=str(D/'SOURCE_BOUNDARY.json'),allThreeTimePresetsAndPreferencesLocallyTested=True,javaTestsPassed=83,geometryVariantsPassed=12,legacyGeometryByteIdenticalVariants=12,
 realGlesShaderAndRenderChecksPassed=True,legacyLoadingShaderPixelEquivalentOnHost=True,stereoHostCapturesDifferent=True,
 original4065AndProtectedBuildsUnchanged=True,questModelPerformance='UNVERIFIED;72FPS requires physical Quest2 profiling',
 hardwareAppearanceAndMinecraftRegression='NOT_TESTED;exact-APK permission required before installation')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-4102-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps(record,indent=2))
