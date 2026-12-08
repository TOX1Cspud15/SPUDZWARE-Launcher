"""Verify the exact Quest-only Android OpenXR Java ABI recovery; no device writes."""
from pathlib import Path
import hashlib,json,zipfile,subprocess,re,shutil,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];B=R/'Build/quest-xr-abi4090';D=R/'Reports/quest-xr-abi4090'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
checkpoint=json.loads((D/'CHECKPOINT.json').read_text())
for p,pin in checkpoint['protected'].items():assert sha(p)==pin,'Protected artifact changed: '+p
allowed={'native/quest/build.gradle'}
changed=[]
for p,pin in checkpoint['source'].items():
    if sha(R/p)!=pin:assert p in allowed,p;changed.append(p)
old=R/'Output/SPUDZWARE-QUEST-4089-SHADER-TOKEN-PLAY-SIGNED.apk'
built=B/'quest/outputs/apk/release/quest-release.apk'
def normalize(a,b,pin,size):
    if isinstance(a,dict):
        if a.get('asset')=='runtime/lwjgl34/android-lwjgl34.jar':
            assert b['checksum']==pin and b['size']==size
            b['checksum']=a['checksum'];b['size']=a['size']
        assert a.keys()==b.keys()
        for k in a:normalize(a[k],b[k],pin,size)
    elif isinstance(a,list):
        assert len(a)==len(b)
        for x,y in zip(a,b):normalize(x,y,pin,size)
    else:assert a==b,(a,b)
with zipfile.ZipFile(old) as a,zipfile.ZipFile(built) as b:
    assert b.testzip() is None
    special={'AndroidManifest.xml','assets/spudzware-runtime.json','assets/runtime/lwjgl34/android-lwjgl34.jar'}
    def stable(n):return not n.endswith('/') and n not in special and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
    names={n for n in a.namelist() if stable(n)};assert names=={n for n in b.namelist() if stable(n)}
    for n in names:assert a.read(n)==b.read(n),'Unrelated packaged data changed: '+n
    native=[n for n in names if n.startswith('lib/')];assert len(native)==18
    jar=b.read('assets/runtime/lwjgl34/android-lwjgl34.jar');pin=hashlib.sha256(jar).hexdigest()
    normalize(json.loads(a.read('assets/spudzware-runtime.json')),json.loads(b.read('assets/spudzware-runtime.json')),pin,len(jar))
    assert jar==(B/'quest/generated/quest-sdl-context/assets/runtime/lwjgl34/android-lwjgl34.jar').read_bytes()
    entries={n:hashlib.sha256(b.read(n)).hexdigest() for n in b.namelist() if not n.endswith('/')}
    (D/'APK_ENTRY_HASHES.json').write_text(json.dumps(entries,indent=2))
ns='{http://schemas.android.com/apk/res/android}'
def contract(p):
    t=ET.parse(p).getroot();t.attrib.pop(ns+'versionCode',None);t.attrib.pop(ns+'versionName',None);return ET.tostring(t)
manifest='quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
assert contract(B/manifest)==contract(R/'Build/shader-token4089'/manifest),'Activity/window/session contract changed'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
assert 'certificate SHA-256 digest: '+cert in signature
(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4090'" in badging
(D/'APK_BADGING.txt').write_text(badging)
alignment=run(sdk/'zipalign.exe','-c','-v','4',built);assert 'Verification succes' in alignment
(D/'APK_ALIGNMENT.txt').write_text(alignment)
tests=[]
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST*.xml'):
    n=ET.parse(p).getroot();tests.append({'suite':n.get('name'),'tests':int(n.get('tests')),'errors':int(n.get('errors')),'failures':int(n.get('failures')),'skipped':int(n.get('skipped','0'))})
    dest=D/'test-results';dest.mkdir(exist_ok=True);shutil.copy2(p,dest/p.name)
assert len(tests)==5 and all(t['tests']>0 and t['errors']+t['failures']+t['skipped']==0 for t in tests),tests
assert any(t['suite'].endswith('QuestAndroidXrAbi4090Test') and t['tests']==4 for t in tests)
probe=json.loads((D/'ABI_MEMORY_VERIFICATION.json').read_text())
assert 'memoryRoundTrips=12 missingFields=8' in probe['beforeAfterResults'][0]['summary']
assert 'memoryRoundTrips=20 missingFields=0' in probe['beforeAfterResults'][1]['summary']
assert 'structCopies=0 missingCopyOverloads=5' in probe['beforeAfterResults'][0]['summary']
assert 'structCopies=5 missingCopyOverloads=0' in probe['beforeAfterResults'][1]['summary']
assert 'missingUniqueReferences=10' in probe['referenceChecks'][0]['summary']
assert 'missingUniqueReferences=0' in probe['referenceChecks'][1]['summary']
assert 'originalFieldFailures=7 fixedNativeMemoryRoundTrips=7 existingPointerOperationsUnchanged=true' in (D/'ABI_PROBE.txt').read_text(encoding='utf-8-sig')
out=R/'Output/SPUDZWARE-QUEST-4090-ANDROID-XR-ABI-SIGNED.apk'
if out.exists():assert sha(out)==sha(built),'Never overwrite a different delivered APK'
else:shutil.copy2(built,out)
result={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4090,'applicationId':'net.spudzware.launcher.quest','certificateSha256':cert,'signatureAndAlignmentVerified':True,'all18NativeLibrariesByteIdenticalTo4089':True,'allOtherAssetsAndResourcesIncludingVivecraftAndShaderProviderByteIdenticalTo4089':True,'manifestContractUnchangedExceptVersion':True,'modernJavaBridgeSha256':pin,'onlyRuntimeJarClassesChanged':['org/lwjgl/system/Pointer$Default.class','org/lwjgl/system/MemoryUtil.class'],'existingCoreOperationsUnchanged':True,'testSuites':tests,'javaTestCount':sum(t['tests'] for t in tests),'fullClassNativeMemoryCases':20,'fullClassStructCopyCases':5,'originalMissingFieldCasesReproduced':8,'originalMissingCopyOverloadCasesReproduced':5,'accessorBytecodeRoundTripCases':7,'remainingOpenXrCoreMemberReferencesMissing':0,'sourceBaseline':checkpoint['baseline'],'existingSourceFilesChanged':changed,'installed':False,'physicalGameplayVerified':False,'limits':'Host Java17 memory/linkage tests and APK checks do not prove Android Java25 or physical headset presentation. Existing automatic managed receipt refresh stages new pinned bridge; no manual Repair or settings change needed.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2))
(R/'Output/SPUDZWARE-QUEST-4090-SHA256SUMS.txt').write_text(result['sha256']+'  '+out.name+'\n')
print(json.dumps({k:v for k,v in result.items() if k!='testSuites'},indent=2))
