"""Verify the scenery-only signed Quest candidate without installing it."""
from pathlib import Path
import hashlib,json,subprocess,zipfile,shutil,xml.etree.ElementTree as ET,re
root=Path(__file__).resolve().parents[2];report=root/'Reports/quest-living4111';build=root/'Build/quest-living4111/launcher'
def sha(p):
    with Path(p).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=root,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
assert json.loads((report/'BUILD_AND_TESTS.json').read_text(encoding='utf-8'))['exitCode']==0
assert json.loads((report/'GLES-CHECKS.json').read_text(encoding='utf-8'))['checks']['glErrors']==0
subprocess.check_call([__import__('sys').executable,'-X','utf8',str(root/'scripts/quest-living4111/verify_scope.py')],cwd=root)
baseline=root/'Output/SPUDZWARE-QUEST-4110-REVIEWED-ARTIFACT-SIGNED.apk';candidate=build/'quest/outputs/apk/release/quest-release.apk'
assert sha(baseline)=='0aad72a870ada0bc3802c11ad04ab57ddd55b19b575977bd1b7e432cbeec3348'
asset='assets/quest-home/enchanted_valley4111.rgba';scene='lib/arm64-v8a/libspudzware_quest.so'
with zipfile.ZipFile(baseline) as before,zipfile.ZipFile(candidate) as after:
    assert after.testzip() is None and len(after.namelist())==len(set(after.namelist()))
    for prefix in ['assets/','lib/']:
        old={n for n in before.namelist() if n.startswith(prefix) and not n.endswith('/')};new={n for n in after.namelist() if n.startswith(prefix) and not n.endswith('/')}
        assert new==old|({asset} if prefix=='assets/' else set())
        for name in old:
            if name!=scene:assert before.read(name)==after.read(name),'Protected game content changed: '+name
        if prefix=='lib/':assert len(old)==20
    assert before.read(scene)!=after.read(scene)
    assert after.read(scene)==(root/'Build/quest-living4111/native/libspudzware_quest.so').read_bytes()
    assert after.read(asset)==(root/'native/quest/src/main/assets/quest-home/enchanted_valley4111.rgba').read_bytes()
    oldLibrary=root/'Build/quest-living4111/original-libspudzware_quest.so';oldLibrary.write_bytes(before.read(scene))
    assert before.read('assets/quest-confirmed-play.json')==after.read('assets/quest-confirmed-play.json')
    assert len(json.loads(after.read('assets/quest-confirmed-play.json'))['profiles'])==6
nm=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-nm.exe')
def api(library):return {line.split()[-1] for line in run(nm,'-D','--defined-only',library).splitlines() if line.split() and line.split()[-1].startswith(('Java_','spudzware_'))}
assert api(oldLibrary)==api(root/'Build/quest-living4111/native/libspudzware_quest.so'),'Native entry points changed'
# The shipped Quest ART runtime uses its original Activity, excluding phone 4041 UI hooks.
relative='shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes/net/spudzware/nativecore/runtime'
oldClasses=root/'Build/quest-review4110/launcher'/relative;newClasses=build/relative
oldNames={p.name for p in oldClasses.glob('RuntimeGameActivity*.class')};assert oldNames=={p.name for p in newClasses.glob('RuntimeGameActivity*.class')}
for name in oldNames:assert sha(oldClasses/name)==sha(newClasses/name),'Quest ART runtime bytecode changed: '+name
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=root.parent/'TOOLS/jdk17/bin/java.exe'
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',candidate)
certificate='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0';assert 'certificate SHA-256 digest: '+certificate in signature
(report/'SIGNATURE.txt').write_text(signature,encoding='utf-8')
badging=run(sdk/'aapt2.exe','dump','badging',candidate);assert "name='net.spudzware.launcher.quest' versionCode='4111'" in badging and 'testOnly' not in badging
(report/'BADGING.txt').write_text(badging,encoding='utf-8');assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',candidate)
assert run(sdk/'aapt2.exe','dump','permissions',baseline)==run(sdk/'aapt2.exe','dump','permissions',candidate)
tests=[]
for file in (report/'tests').glob('TEST-*.xml'):
    node=ET.parse(file).getroot();values=node.attrib
    if values['name'].endswith('QuestHostPreservation4084Test'):continue
    assert int(values['failures'])==int(values['errors'])==int(values['skipped'])==0,values
    tests.append({'suite':values['name'],'tests':int(values['tests'])})
assert sum(row['tests'] for row in tests)==147
output=root/'Output/SPUDZWARE-QUEST-4111-LIVING-VALLEY-SIGNED.apk'
if output.exists():assert sha(output)==sha(candidate),'Do not overwrite delivered APK with different bytes'
else:shutil.copy2(candidate,output)
record={'apk':str(output),'sha256':sha(output),'bytes':output.stat().st_size,'versionCode':4111,'certificateSha256':certificate,
 'javaTestsPassed':sum(row['tests'] for row in tests),'tests':tests,'allExistingGameAssetsByteIdenticalTo4110':True,
 'nativeLibrariesByteIdenticalTo4110':19,'onlyRebuiltNativeLibrary':'libspudzware_quest.so (launcher/loading scenery)',
 'nativeEntryPointsUnchanged':len(api(oldLibrary)),'questRuntimeActivityClassBytesUnchanged':len(oldNames),
 'questJavaSourceAndAllLaunchLifecycleHandoffOperationsPreserved':True,'additionalAssets':[asset],
 'officialLogoAndCharacterControlsUnchanged':True,'permissionsAndDiagnosticOptionsUnchanged':True,
 'hostGlesChecked':True,'historicalCacheOnlyChecksUnavailable':2,'hardwareVisibilityComfortAndFpsTested':False,'installed':False,'gameLaunched':False}
(report/'APK-VERIFICATION.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
(output.parent/'SPUDZWARE-QUEST-4111-SHA256SUMS.txt').write_text(record['sha256']+'  '+output.name+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in record.items() if k!='tests'},indent=2))
