"""Verify/deliver the scoped shader repair without accessing a headset."""
from pathlib import Path
import hashlib,json,zipfile,subprocess,re,shutil,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];B=R/'Build/shader-token4089';D=R/'Reports/shader-token4089'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
checkpoint=json.loads((D/'CHECKPOINT.json').read_text(encoding='utf-8'))
for name,pin in checkpoint['protected'].items():assert sha(name)==pin,'Protected artifact changed: '+name
allowed={'native/quest/build.gradle','native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeLaunchPlan.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeNativeBridge.java'}
changed=[]
for name,pin in checkpoint['source'].items():
    if sha(R/name)!=pin:
        changed.append(name);assert name in allowed,'Unexpected existing source change: '+name
original=R/'Output/SPUDZWARE-QUEST-4088-SDL-CONTEXT-PLAY-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
added={'assets/runtime/quest-sdl-mobileglues/'+n for n in ['libmobileglues.so','LICENSE.txt','SOURCE.txt']}
with zipfile.ZipFile(original) as old,zipfile.ZipFile(built) as new:
    assert new.testzip() is None
    special={'AndroidManifest.xml','assets/spudzware-runtime.json'}
    def stable(n):return not n.endswith('/') and n not in special and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
    names={n for n in old.namelist() if stable(n)}
    assert {n for n in new.namelist() if stable(n)}==names|added
    for name in names:assert old.read(name)==new.read(name),'Unrelated packaged data changed: '+name
    native=[n for n in names if n.startswith('lib/')];assert len(native)==18
    before=json.loads(old.read('assets/spudzware-runtime.json'));after=json.loads(new.read('assets/spudzware-runtime.json'))
    artifact=after['quest'].pop('sdlShaderCompilerFix');assert before==after
    for name in ['libmobileglues.so','LICENSE.txt','SOURCE.txt']:
        assert new.read('assets/runtime/quest-sdl-mobileglues/'+name)==(B/'provider'/name).read_bytes()
    assert artifact['checksum']==sha(B/'provider/libmobileglues.so')
    assert artifact['size']==(B/'provider/libmobileglues.so').stat().st_size
    entries={n:hashlib.sha256(new.read(n)).hexdigest() for n in new.namelist() if not n.endswith('/')}
    (D/'APK_ENTRY_HASHES.json').write_text(json.dumps(entries,indent=2),encoding='utf-8')
ns='{http://schemas.android.com/apk/res/android}'
def contract(p):
    tree=ET.parse(p).getroot();tree.attrib.pop(ns+'versionCode',None);tree.attrib.pop(ns+'versionName',None);return ET.tostring(tree)
manifest='quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
assert contract(B/manifest)==contract(R/'Build/sdl4088'/manifest),'Activity/window/session contract changed'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
assert 'certificate SHA-256 digest: '+cert in signature
(D/'APK_SIGNATURE.txt').write_text(signature,encoding='utf-8')
badging=run(sdk/'aapt2.exe','dump','badging',built)
assert "name='net.spudzware.launcher.quest' versionCode='4089'" in badging
(D/'APK_BADGING.txt').write_text(badging,encoding='utf-8')
alignment=run(sdk/'zipalign.exe','-c','-v','4',built);assert 'Verification succes' in alignment
(D/'APK_ALIGNMENT.txt').write_text(alignment,encoding='utf-8')
tests=[]
for module in ['shared','quest']:
    for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST*.xml'):
        node=ET.parse(p).getroot();tests.append({'suite':node.get('name'),'tests':int(node.get('tests')),'failures':int(node.get('failures')),'errors':int(node.get('errors')),'skipped':int(node.get('skipped','0'))})
        dest=D/'test-results'/module;dest.mkdir(parents=True,exist_ok=True);shutil.copy2(p,dest/p.name)
assert sum(t['tests'] for t in tests)==108 and sum(t['failures']+t['errors']+t['skipped'] for t in tests)==0,tests
host=json.loads((D/'UNIFORM_HOST_TESTS.json').read_text(encoding='utf-8'))
assert host['cases']==12 and host['failures']==0
assert all(host['cacheNamespaceCase'].values())
shader=[t for t in host['tests'] if t['shaderValidation']]
assert len(shader)==3 and all(t['shaderValidation']['original']['exitCode']!=0 and t['shaderValidation']['fixed']['exitCode']==0 for t in shader)
native=json.loads((D/'NATIVE_VERIFICATION.json').read_text(encoding='utf-8'))
assert native['changedObjects']==['CMakeFiles/mobileglues.dir/gl/glsl/glsl_for_es.cpp.o'] and native['unchangedObjects']==88
assert native['sameExportsAsRebuiltBaseline'] and not native['missingOriginalExports']
assert native['fixedStrippedSha256']==sha(B/'provider/libmobileglues.so')
out=R/'Output/SPUDZWARE-QUEST-4089-SHADER-TOKEN-PLAY-SIGNED.apk'
if out.exists():assert sha(out)==sha(built),'Never overwrite a different delivered APK'
else:shutil.copy2(built,out)
result={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4089,'certificateSha256':cert,'signatureVerified':True,'alignmentVerified':True,'originalNativeLibrariesByteIdenticalTo4088':18,'manifestIdenticalExceptVersion':True,'otherNonDexAssetsByteIdentical':True,'onlyNewPayload':sorted(added),'onlyCatalogAddition':'quest.sdlShaderCompilerFix','javaBridgeByteIdenticalTo4088':True,'changedExistingSourceFiles':changed,'tests':tests,'shaderProcessorCases':12,'shaderOriginalFailFixedPassCases':3,'correctedProviderSha256':native['fixedStrippedSha256'],'sourceBaseline':checkpoint['commit'],'providerSelection':'Quest ANDROID_LWJGL34 only; legacy/phone original library','installed':False,'headsetSettingsChanged':False,'physicalGameplayVerified':False,'nextTest':'Separate approval required: install in place, one existing26.3 normal Play/normal exit with read-only text capture; confirm provider selection and shader results before interpreting physical visibility.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
(R/'Output/SPUDZWARE-QUEST-4089-SHA256SUMS.txt').write_text(result['sha256']+'  '+out.name+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in result.items() if k!='tests'},indent=2))
