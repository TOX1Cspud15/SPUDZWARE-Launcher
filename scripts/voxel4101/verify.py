"""Deliver scenery-only4100 only after proving its frozen game-launch boundary."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,xml.etree.ElementTree as ET,zipfile
from PIL import Image,ImageChops
R=Path(__file__).resolve().parents[2];D=R/'Reports/voxel4101';B=R/'Build/loader-readiness';BASE='checkpoint/quest4100-valley-detail-candidate'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
prior=R/'Output/SPUDZWARE-QUEST-4100-VALLEY-DETAIL-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='ffe089edac1709793ad047ead0712f66a15ccd6739581f6fc73bc2c93342f3a4'
home='lib/arm64-v8a/libspudzware_quest.so';native=R/'Build/voxel4101/native/libspudzware_quest.so'
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 def stable(n):return not n.endswith('/') and n!='AndroidManifest.xml' and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 before={n for n in old.namelist() if stable(n)};after={n for n in new.namelist() if stable(n)};assert before==after
 changed={n for n in before if old.read(n)!=new.read(n)};assert changed=={home},changed
 assert hashlib.sha256(new.read(home)).hexdigest()==sha(native)
 natives={n:hashlib.sha256(new.read(n)).hexdigest() for n in before if n.startswith('lib/')};assert len(natives)==18
 assert len([n for n in before if n.startswith('assets/')])==94
 reference=R/'Build/voxel4101/home4100.so';reference.write_bytes(old.read(home))
(D/'NATIVE_HASHES.json').write_text(json.dumps(natives,indent=2))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');tools=sdk/'build-tools/35.0.0';jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-Xmx128m','-jar',tools/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(tools/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4101'" in badging;(D/'BADGING.txt').write_text(badging)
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
 assert before.keys()==after.keys();changed=[n for n in before if before[n]!=after[n]]
 assert set(changed)<={prefix+'BuildConfig.class',prefix+'QuestActivity.class'},(module,changed)
 assert module!='shared' or not changed
 classChanges.append(dict(module=module,unchanged=len(before)-len(changed),changed=changed,added=[]))
 for n in changed:
  name=Path(n).stem
  code=run(jdk/'javap.exe','-J-Dfile.encoding=UTF-8','-p','-c','-constants','-s',folder/n)
  (D/f'CURRENT_{name}.javap').write_text(code,encoding='utf-8')
  normalized=code.replace('0.7.0-quest-voxel-world101','0.7.0-quest-valley-detail100').replace('VERSION_CODE = 4101;','VERSION_CODE = 4100;').replace('// int 4101','// int 4100')
  assert normalized==(D/f'BASELINE_{name}.javap').read_text(encoding='utf-8'),('Non-version compiled operation changed',name)

allowed={'native/quest/build.gradle','native/quest/src/main/cpp/vr_enchanted_valley.h','native/quest/src/main/cpp/vr_valley_shaders.h',
 'native/quest/src/main/cpp/shaders/valley.vert','native/quest/src/main/cpp/shaders/valley.frag',
 'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestValley4101RenderTest.java'}
changes=run('git','diff','--name-only',BASE,'--','native').splitlines();assert set(changes)<=allowed,changes
frozen=['native/quest/src/main/java','native/shared','native/phone','native/quest/src/main/AndroidManifest.xml',
 'native/quest/src/main/cpp/vr_home.cpp','native/quest/src/main/cpp/vr_environment.h',
 'native/quest/src/main/cpp/vr_player_renderer.h','native/quest/src/main/cpp/vr_player_mesh.h','native/quest/src/main/cpp/vr_home_appearance.h']
assert not run('git','diff',BASE,'--',*frozen).strip(),'Frozen launch/UI/graphics source changed'
oldBuild=run('git','show',BASE+':native/quest/build.gradle')
assert (R/'native/quest/build.gradle').read_text()==oldBuild.replace('versionCode 4100','versionCode 4101').replace('0.7.0-quest-valley-detail100','0.7.0-quest-voxel-world101')
ndk=sdk/'ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin'
def needed(p):return sorted(re.findall(r'Shared library: \[(.*?)\]',run(ndk/'llvm-readelf.exe','-d',p)))
def jni(p):return sorted(set(n.split()[-1] for n in run(ndk/'llvm-nm.exe','-D','--defined-only',p).splitlines() if n.split()[-1].startswith('Java_')))
assert needed(reference)==needed(native) and jni(reference)==jni(native)
boundary=dict(baseline=BASE,allProductionJavaSourceByteIdentical=True,allCompiledOperationsIdenticalExceptVersionMetadata=True,
 playValidationLoadingScreensHandoffAndRuntimeFlagsUnchanged=True,manifestUnchangedExceptVersion=True,
 nativeRendererSessionCompositionEglInputLifecycleCodeByteIdentical=True,legacyGeometrySourceByteIdentical=True,
 dynamicDependenciesUnchanged=needed(native),jniExportsUnchanged=jni(native),nativeSourceChanges=changes,
 newRendererOrFramework=False,newDeviceOperations=False)
(D/'SOURCE_BOUNDARY.json').write_text(json.dumps(boundary,indent=2))
tests=[];verified=D/'verified-tests';verified.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
 a=ET.parse(p).getroot().attrib;assert int(a['failures'])==int(a['errors'])==int(a['skipped'])==0,a
 shutil.copy2(p,verified/p.name);tests.append(dict(suite=a['name'],tests=int(a['tests'])))
assert sum(x['tests'] for x in tests)==79,tests
(D/'TESTS.json').write_text(json.dumps(dict(tests=79,failures=0,skipped=0,suites=tests),indent=2))
assert json.loads((D/'GRADLE_BUILD.json').read_text())['result']=='PASSED'
assert json.loads((D/'NATIVE_BUILD.json').read_text())['result']=='PASSED'
geometry=json.loads((D/'GEOMETRY_METRICS.json').read_text());assert len(geometry)==12
assert 'PASS:12 legacy scene meshes byte-identical' in (D/'GEOMETRY_CHECKS.txt').read_text()
assert all(e['vertices']<=[160000,280000,390000][e['quality']] and e['waterfalls']==3 and e['materialKindsPresent']==16 and e['integerGrassTerracesAndWaterShore'] for e in geometry)
gpu=json.loads((D/'GLES_PREVIEW.json').read_text());assert gpu['legacyAndHomeProgramsCompiledAndLinked'] and gpu['retainedLegacyShaderMatchesOldProgramPixelForPixel'] and gpu['productionPanelAndSkinRenderedInSixExistingPlacements']
assert gpu['productionShaderAnimationChangesTheRenderedFrame']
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
target=R/'Output/SPUDZWARE-QUEST-4101-VOXEL-WORLD-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Refusing to overwrite delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4101,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,installed=False,
 gameNativeLibrariesByteIdenticalTo4100=17,onlyChangedNativeLibrary=home,all94AssetsProfilesAndPhysicalPinsIdentical=True,productionClasses=classChanges,
 sourceBoundary=str(D/'SOURCE_BOUNDARY.json'),javaTestsPassed=79,geometryVariantsPassed=12,legacyGeometryByteIdenticalVariants=12,
 realGlesShaderAndRenderChecksPassed=True,legacyLoadingShaderPixelEquivalentOnHost=True,stereoHostCapturesDifferent=True,
 original4065AndProtectedBuildsUnchanged=True,questModelPerformance='UNVERIFIED;72FPS requires physical Quest2 profiling',
 hardwareAppearanceAndMinecraftRegression='NOT_TESTED;exact-APK permission required before installation')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-4101-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps(record,indent=2))
