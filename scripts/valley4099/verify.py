"""Deliver4099 only when the environment-only boundary and captures pass."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,xml.etree.ElementTree as ET,zipfile
from PIL import Image,ImageChops
R=Path(__file__).resolve().parents[2];D=R/'Reports/valley4099';B=R/'Build/loader-readiness';BASE='checkpoint/quest4098-cherry-deck-candidate'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
def original(p):return run('git','show',BASE+':'+p)
prior=R/'Output/SPUDZWARE-QUEST-4098-CHERRY-DECK-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='084bea73092a3e37750e55f7e181e98f08fe731acce2a2e65e674e3e0df9490e'
home='lib/arm64-v8a/libspudzware_quest.so';native=R/'Build/valley4099/native/libspudzware_quest.so'
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 def stable(n):return not n.endswith('/') and n!='AndroidManifest.xml' and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 before={n for n in old.namelist() if stable(n)};after={n for n in new.namelist() if stable(n)};assert before==after
 changed={n for n in before if old.read(n)!=new.read(n)};assert changed=={home},changed
 assert hashlib.sha256(new.read(home)).hexdigest()==sha(native)
 natives={n:hashlib.sha256(new.read(n)).hexdigest() for n in before if n.startswith('lib/')};assert len(natives)==18
 assert len([n for n in before if n.startswith('assets/')])==94
 reference=R/'Build/valley4099/home4098.so';reference.write_bytes(old.read(home))
(D/'NATIVE_HASHES.json').write_text(json.dumps(natives,indent=2))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');tools=sdk/'build-tools/35.0.0';jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-Xmx128m','-jar',tools/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(tools/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4099'" in badging;(D/'BADGING.txt').write_text(badging)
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
 assert set(changed)<={prefix+'BuildConfig.class',prefix+'QuestActivity.class'},(module,changed)
 assert set(added)<={prefix+'QuestEnvironmentQuality.class'},(module,added)
 assert module!='shared' or not changed+added
 classChanges.append(dict(module=module,unchanged=len(before)-len(changed),changed=changed,added=added))

# Prove every UI, account, Play, installation and lifecycle operation is unchanged
# except the initial environment quality expression and environment name.
activity='native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java'
expected=original(activity).replace('comfort.edit().putInt("graphics",android.os.Build.MODEL.toLowerCase(Locale.ROOT).contains("quest 3")?1:0).apply()',
 'comfort.edit().putInt("graphics",QuestEnvironmentQuality.initial(android.os.Build.MODEL)).apply()').replace('CHERRY DECK · SUNSET','ENCHANTED VALLEY · SUNSET')
assert (R/activity).read_text()==expected,'Unrelated Activity operation changed'
assert not run('git','diff',BASE,'--','native/shared','native/phone','native/quest/src/main/AndroidManifest.xml').strip()
cpp='native/quest/src/main/cpp/vr_home.cpp';expected=original(cpp).replace('#include "vr_environment.h"','#include "vr_environment.h"\n#include "vr_valley_shaders.h"')
lines=expected.splitlines()
for stage,var in [('VERTEX','vs'),('FRAGMENT','fs')]:
 ids=[i for i,l in enumerate(lines) if l.strip().startswith('GLuint '+var+'=shader(GL_'+stage+'_SHADER,')];assert len(ids)==1
 lines[ids[0]]='        GLuint '+var+'=shader(GL_'+stage+'_SHADER,spudzware::environment'+('Vertex' if var=='vs' else 'Fragment')+'(!launchPanel.load()));'
expected='\n'.join(lines)+'\n'
expected=expected.replace('            if(current.graphics>0){float time=float(frame.predictedDisplayTime%100000000000LL)',
 '            if(!launchPanel){spudzware::enchantedValleyParticles(particles,current.graphics,float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f,sessionFocused&&frame.shouldRender);}else if(current.graphics>0){float time=float(frame.predictedDisplayTime%100000000000LL)')
expected=expected.replace('            if(current.graphics>0){float time=float(frame.predictedDisplayTime%1000000000000LL)',
 '            if(launchPanel&&current.graphics>0){float time=float(frame.predictedDisplayTime%1000000000000LL)')
expected=expected.replace('glUniform1f(glGetUniformLocation(program,"fogStart"),environment.fogStart);',
 'glUniform1f(glGetUniformLocation(program,"homeScene"),launchPanel?0.f:1.f);glUniform1f(glGetUniformLocation(program,"effectQuality"),float(current.graphics));glUniform1f(glGetUniformLocation(program,"fogStart"),environment.fogStart);')
assert (R/cpp).read_text()==expected,'XR/EGL/input/session/fade/handoff or unrelated native operation changed'
legacy=original('native/quest/src/main/cpp/vr_environment.h')
expected=legacy.replace('inline Environment buildEnvironment(int quality=1,int distance=1,bool cherryDeck=false){return BlockWorld().build(quality,distance,cherryDeck);}\n','')
expected+='#include "vr_enchanted_valley.h"\nnamespace spudzware {\ninline Environment buildEnvironment(int quality=1,int distance=1,bool cherryDeck=false){\n    return cherryDeck?buildEnchantedValley(quality,distance):BlockWorld().build(quality,distance,false);\n}\n}\n'
assert (R/'native/quest/src/main/cpp/vr_environment.h').read_text()==expected
changed=run('git','diff','--name-only',BASE,'--','native').splitlines()
newSource={'native/quest/src/main/cpp/vr_enchanted_valley.h','native/quest/src/main/cpp/vr_valley_shaders.h',
 'native/quest/src/main/cpp/shaders/valley.vert','native/quest/src/main/cpp/shaders/valley.frag',
 'native/quest/src/main/java/net/spudzware/launcher/quest/QuestEnvironmentQuality.java',
 'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestValley4099QualityTest.java',
 'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestValley4099RenderTest.java'}
assert set(changed)<={'native/quest/build.gradle',activity,cpp,'native/quest/src/main/cpp/vr_environment.h'}|newSource,changed
ndk=sdk/'ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin'
def needed(p):return sorted(re.findall(r'Shared library: \[(.*?)\]',run(ndk/'llvm-readelf.exe','-d',p)))
def jni(p):return sorted(set(n.split()[-1] for n in run(ndk/'llvm-nm.exe','-D','--defined-only',p).splitlines() if n.split()[-1].startswith('Java_')))
assert needed(reference)==needed(native) and jni(reference)==jni(native)
sourceBoundary=dict(existingActivityOperationsIdenticalExceptInitialQualityAndEnvironmentLabel=True,nativeHomeChangesRestrictedToShadersEffectsAndCosmeticUniforms=True,
 xrEglSessionCompositionInputLifecycleAndHandoffSourceUnchanged=True,legacyGeometrySourceUnchanged=True,manifestUnchangedExceptVersion=True,
 dynamicDependenciesUnchanged=needed(native),jniExportsUnchanged=jni(native),changedExistingNativeSources=[p for p in changed if p not in newSource],addedNativeSources=sorted(newSource))
(D/'SOURCE_BOUNDARY.json').write_text(json.dumps(sourceBoundary,indent=2))

tests=[];verified=D/'verified-tests';verified.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
 a=ET.parse(p).getroot().attrib;assert int(a['failures'])==int(a['errors'])==int(a['skipped'])==0,a
 shutil.copy2(p,verified/p.name);tests.append(dict(suite=a['name'],tests=int(a['tests'])))
assert sum(x['tests'] for x in tests)==79,tests
(D/'TESTS.json').write_text(json.dumps(dict(tests=79,failures=0,skipped=0,suites=tests),indent=2))
geometry=json.loads((D/'GEOMETRY_METRICS.json').read_text());assert len(geometry)==12
assert 'PASS:12 legacy scene meshes byte-identical' in (D/'GEOMETRY_CHECKS.txt').read_text()
gpu=json.loads((D/'GLES_PREVIEW.json').read_text());assert gpu['legacyAndHomeProgramsCompiledAndLinked'] and gpu['retainedLegacyShaderMatchesOldProgramPixelForPixel'] and gpu['productionPanelAndSkinRenderedInSixExistingPlacements']
assert gpu['productionShaderAnimationChangesTheRenderedFrame']
binary=native.read_bytes()
for name in ['legacy.vert','legacy.frag','home.vert','home.frag']:assert (D/name).read_text().encode() in binary,('Shader missing from native package',name)
assert all(r['glError']==0 for r in gpu['results']) and not gpu['hardwareQuestTested']
left=Image.open(D/'ENVIRONMENT_LEFT.png').convert('RGB');right=Image.open(D/'ENVIRONMENT_RIGHT.png').convert('RGB');assert ImageChops.difference(left,right).getbbox() is not None
for side in ['LEFT','RIGHT']:
 for pose in ['STANDING','SITTING','FENCE']:
  image=Image.open(D/f'LAUNCHER_{side}_{pose}.png');assert image.size==(1280,720) and len(image.getcolors(10000000))>1000
protected=json.loads((R/'Reports/deck4098/CHECKPOINT.json').read_text())['protected']
for p,pin in protected.items():assert sha(p)==pin,p
target=R/'Output/SPUDZWARE-QUEST-4099-ENCHANTED-VALLEY-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Refusing to overwrite delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4099,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,installed=False,
 gameNativeLibrariesByteIdenticalTo4098=17,onlyChangedNativeLibrary=home,all94AssetsProfilesAndPhysicalPinsIdentical=True,productionClasses=classChanges,
 sourceBoundary=str(D/'SOURCE_BOUNDARY.json'),javaTestsPassed=79,geometryVariantsPassed=12,legacyGeometryByteIdenticalVariants=12,
 realGlesShaderAndRenderChecksPassed=True,legacyLoadingShaderPixelEquivalentOnHost=True,stereoHostCapturesDifferent=True,
 original4065AndProtectedBuildsUnchanged=True,questModelPerformance='UNVERIFIED; target72FPS requires physical Quest2 profiling',
 hardwareAppearanceAndMinecraftRegression='NOT_TESTED; exact-APK permission required before installation')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-4099-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps(record,indent=2))
