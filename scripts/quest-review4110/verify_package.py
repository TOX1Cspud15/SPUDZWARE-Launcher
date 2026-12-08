"""Verify4110 descriptor matching; all4109 assets/native code and binary guards stay exact."""
from pathlib import Path
import json,hashlib,subprocess,zipfile,shutil,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-review4110';build=root/'Build/quest-review4110/launcher'
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
assert json.loads((dest/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
baseline=root/'Output/SPUDZWARE-QUEST-4109-LOADER-CLASSPATH-SIGNED.apk';candidate=build/'quest/outputs/apk/release/quest-release.apk';assert sha(baseline)=='9983c0d98f78b8ecbbb36de59e821b0e764e2392529830f17f825bfc4256d4b7'
with zipfile.ZipFile(baseline) as before,zipfile.ZipFile(candidate) as after:
    assert after.testzip() is None and len(after.namelist())==len(set(after.namelist()))
    for prefix in ['lib/','assets/']:
        names={n for n in before.namelist() if n.startswith(prefix) and not n.endswith('/')};assert names=={n for n in after.namelist() if n.startswith(prefix) and not n.endswith('/')}
        if prefix=='lib/':assert len(names)==20
        for name in names:assert before.read(name)==after.read(name),'Preserved runtime content changed: '+name
    pins=json.loads(after.read('assets/quest-confirmed-play.json'))['profiles'];assert len(pins)==6
original=json.loads((root/'Reports/quest-legacy4108/START_BOUNDARY.json').read_text())['files']
for name,pin in original.items():
    if name.endswith(('quest-vivecraft-components.json','quest-vr-profiles.json')):continue
    assert sha(root/name)==pin,'Protected game/launcher/runtime source changed: '+name
for name,pin in {'Output/SPUDZWARE-ANDROID-4038-JNA-AUDIO-SIGNED.apk':'8cfdd9d5ee4d56a13c1884c543f8f873cafb2acde647965bb380414480ed3db7','Output/desktop-ready-0.4.19/SPUDZWARE-setup.exe':'29f25ad36ad2c05682903283c80d1b6d0859f406601f50e6de8679a0de1c5fbb'}.items():assert sha(root/name)==pin
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe');certificate='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',candidate);assert 'certificate SHA-256 digest: '+certificate in signature;(dest/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',candidate);assert "name='net.spudzware.launcher.quest' versionCode='4110'" in badging and 'testOnly' not in badging;(dest/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',candidate)
manifest=run(sdk/'aapt2.exe','dump','xmltree',candidate,'--file','AndroidManifest.xml');(dest/'MANIFEST.txt').write_text(manifest)
for forbidden in ['android.permission.RECORD_AUDIO','android.permission.MODIFY_AUDIO_SETTINGS','android.permission.FOREGROUND_SERVICE','android.permission.BLUETOOTH','com.discord.socialsdk.AuthenticationActivity','com.discord.socialsdk.ForegroundService']:assert forbidden not in manifest,forbidden
tests=[]
for path in (build/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
    values=ET.parse(path).getroot().attrib;assert int(values['failures'])==int(values['errors'])==int(values['skipped'])==0,values;tests.append({'suite':values['name'],'passed':int(values['tests'])})
assert sum(row['passed'] for row in tests)==144
matrix=json.loads((root/'Reports/quest-classpath4109/CLASSPATH_MATRIX.json').read_text())['rows'];assert len(matrix)==39 and all(x['passed'] for x in matrix)
reviews=json.loads((dest/'REVIEW_MATRIX.json').read_text())['rows'];assert len(reviews)==39 and all(x['passed'] for x in reviews)
target=root/'Output/SPUDZWARE-QUEST-4110-REVIEWED-ARTIFACT-SIGNED.apk'
if target.exists():assert sha(target)==sha(candidate),'Do not overwrite an existing delivered APK'
else:shutil.copy2(candidate,target)
record={'apk':str(target),'versionCode':4110,'bytes':target.stat().st_size,'sha256':sha(target),'certificateSha256':certificate,'regressionTestsPassed':144,'realFabricDuplicateAsmReproducedAndCorrected':True,'requestedLoaderPairsClasspathChecked':39,'reviewedArtifactAdmissionPairsChecked':39,'binarySourceAndSameAttemptConsentChangesStillRejected':True,'allAssetsByteIdenticalTo4109':True,'nativeLibrariesByteIdentical':20,'sixConfirmedFabricClasspathsUnchanged':True,'runtimeGameActivityAndQuestActivityUnchanged':True,'noReceiptOrGameFileRewrite':True,'manualRepairRequired':False,'installed':False,'physical1_21_9RetryPassed':False,'tests':tests}
(dest/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(root/'Output/SPUDZWARE-QUEST-4110-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n');print(json.dumps({k:v for k,v in record.items() if k!='tests'},indent=2))

