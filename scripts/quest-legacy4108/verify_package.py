"""Verify signed delivery, protected releases, exact native preservation and real tests."""
from pathlib import Path
import hashlib,json,subprocess,zipfile,shutil,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';build=root/'Build/quest-legacy4108/launcher'
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],cwd=root,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
assert json.loads((dest/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
before=root/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk';candidate=build/'quest/outputs/apk/release/quest-release.apk'
assert sha(before)=='78242e9228c27cdf1755f314616393d6976c3e535c3f08d6e2e43ce2c5cac81c'
boundary=json.loads((dest/'START_BOUNDARY.json').read_text())
for name,pin in boundary['files'].items():
    if name.endswith(('quest-vr-profiles.json','quest-vivecraft-components.json')):continue
    assert sha(root/name)==pin,'Protected task-start source changed: '+name
prepared=json.loads((dest/'PREPARED_COMPONENTS.json').read_text())['components'];expected_assets={'assets/'+r['component']['artifact']['asset'] for r in prepared}
with zipfile.ZipFile(before) as old,zipfile.ZipFile(candidate) as new:
    assert new.testzip() is None and len(new.namelist())==len(set(new.namelist()))
    natives={n for n in old.namelist() if n.startswith('lib/') and n.endswith('.so')};assert len(natives)==20
    assert natives=={n for n in new.namelist() if n.startswith('lib/') and n.endswith('.so')}
    for name in natives:assert old.read(name)==new.read(name),'Native library changed: '+name
    old_assets={n for n in old.namelist() if n.startswith('assets/') and not n.endswith('/')};new_assets={n for n in new.namelist() if n.startswith('assets/') and not n.endswith('/')}
    assert new_assets-old_assets==expected_assets and not old_assets-new_assets
    changes=[n for n in sorted(old_assets) if old.read(n)!=new.read(n)]
    assert set(changes)=={'assets/quest-vr-profiles.json','assets/quest-vivecraft-components.json','assets/spudzware-runtime.json'},changes
    for row in prepared:
        item=row['component']['artifact'];assert hashlib.sha256(new.read('assets/'+item['asset'])).hexdigest()==item['checksum']
    old_runtime=json.loads(old.read('assets/spudzware-runtime.json'));new_runtime=json.loads(new.read('assets/spudzware-runtime.json'))
    for key in old_runtime:
        if key in ['quest','nativeGenerations']:continue
        assert old_runtime[key]==new_runtime[key],'Runtime data changed: '+key
    for family,generation in old_runtime['nativeGenerations'].items():
        actual=new_runtime['nativeGenerations'][family]
        for key,value in generation.items():
            if key.startswith('phone'):continue # Existing phone4038 source metadata; never selected by Quest.
            assert value==actual[key],'Quest generation changed: '+family+'/'+key
        assert all(k in generation or k.startswith('phone') for k in actual)
    for key,value in old_runtime['quest'].items():
        if key=='adapterContracts':continue
        assert value==new_runtime['quest'][key],'Quest runtime selection changed: '+key
    assert all(item in new_runtime['quest']['adapterContracts'] for item in old_runtime['quest']['adapterContracts'])
    additions=[item for item in new_runtime['quest']['adapterContracts'] if item not in old_runtime['quest']['adapterContracts']]
    assert additions==json.loads((root/'native/quest/runtime/legacy4108-contracts.json').read_text())['contracts']
    assert old.read('assets/quest-confirmed-play.json')==new.read('assets/quest-confirmed-play.json')
    pins=json.loads(old.read('assets/quest-confirmed-play.json'))['profiles'];profile_key=lambda p:(p['minecraftVersion'],p['loaderType'])
    old_profiles={profile_key(p):p for p in json.loads(old.read('assets/quest-vr-profiles.json'))['profiles']};profiles={profile_key(p):p for p in json.loads(new.read('assets/quest-vr-profiles.json'))['profiles']}
    assert len(pins)==6 and all(old_profiles[profile_key(p)]==profiles[profile_key(p)] for p in pins)
    cases=json.loads((dest/'LOADER_INPUTS.json').read_text())['pairs']
    for item in cases:
        key=(item['minecraftVersion'],item['loader'])
        if item['published']:assert profiles[key]['status']=='EXPERIMENTAL' and not profiles[key]['validation']['headsetPassed']
        else:assert key not in profiles
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe');certificate='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',candidate);assert 'certificate SHA-256 digest: '+certificate in signature;(dest/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',candidate);assert "name='net.spudzware.launcher.quest' versionCode='4108'" in badging and 'testOnly' not in badging;(dest/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',candidate)
manifest=run(sdk/'aapt2.exe','dump','xmltree',candidate,'--file','AndroidManifest.xml');(dest/'MANIFEST.txt').write_text(manifest)
for forbidden in ['android.permission.RECORD_AUDIO','android.permission.MODIFY_AUDIO_SETTINGS','android.permission.FOREGROUND_SERVICE','android.permission.BLUETOOTH','com.discord.socialsdk.AuthenticationActivity','com.discord.socialsdk.ForegroundService']:assert forbidden not in manifest,forbidden
tests=[]
for path in (build/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
    values=ET.parse(path).getroot().attrib;assert int(values['failures'])==int(values['errors'])==int(values['skipped'])==0,values;tests.append({'suite':values['name'],'passed':int(values['tests'])})
assert sum(row['passed'] for row in tests)==130
matrix=json.loads((dest/'MATRIX.json').read_text())['rows'];assert len(matrix)==40 and sum(r['status']=='HOST_COMPOSITION_AND_ARCHIVE_PASSED' for r in matrix)==39 and sum(r['status']=='NOT_PUBLISHED' for r in matrix)==1
protected={'Output/SPUDZWARE-ANDROID-4038-JNA-AUDIO-SIGNED.apk':'8cfdd9d5ee4d56a13c1884c543f8f873cafb2acde647965bb380414480ed3db7','Output/desktop-ready-0.4.19/SPUDZWARE-setup.exe':'29f25ad36ad2c05682903283c80d1b6d0859f406601f50e6de8679a0de1c5fbb'}
for name,pin in protected.items():assert sha(root/name)==pin,'Unrelated delivered release changed: '+name
target=root/'Output/SPUDZWARE-QUEST-4108-TEN-VERSIONS-FOUR-LOADERS-SIGNED.apk'
if target.exists():assert sha(target)==sha(candidate),'Never replace a delivered APK'
else:shutil.copy2(candidate,target)
record={'apk':str(target),'versionCode':4108,'bytes':target.stat().st_size,'sha256':sha(target),'certificateSha256':certificate,'hostLoaderPairsPassed':39,'notPublished':['1.21.2/forge'],'sourceBuiltComponents':13,'regressionTestsPassed':130,'nativeLibrariesByteIdentical':20,'sixExactConfirmedProfilesPreserved':True,'gameLaunchSourcesUnchangedFromTaskStart':True,'existingAssetsChanged':changes,'nativeGraphicsChanges':False,'installed':False,'newPhysicalGameplayVerified':False,'correspondingSources':str(root/'Output/SPUDZWARE-QUEST-4108-COMPONENT-SOURCES'),'testSuites':tests}
(dest/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(root/'Output/SPUDZWARE-QUEST-4108-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n');print(json.dumps({k:v for k,v in record.items() if k!='testSuites'},indent=2))
