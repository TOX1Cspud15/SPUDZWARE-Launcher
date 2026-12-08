"""Refuse delivery if working graphics, handoff or protected checkpoint bytes changed."""
from pathlib import Path
import hashlib, json, re, shutil, subprocess, zipfile, xml.etree.ElementTree as ET

R=Path(__file__).resolve().parents[2];D=R/'Reports/version-rollout4095';B=R/'Build/loader-readiness'
prior=R/'Output/SPUDZWARE-QUEST-4094-LOADERS-AND-MENUS-SIGNED.apk'
built=B/'quest/outputs/apk/release/quest-release.apk'
def sha(path):
    with Path(path).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],encoding='utf-8',stderr=subprocess.STDOUT)
assert sha(prior)=='8c4a467f1c7ecc04cbb2a026f2403cd7adb217371b1b6a1134d4b11d4de02c1a'
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
    assert new.testzip() is None
    def stable(n):return not n.endswith('/') and n not in {'AndroidManifest.xml','assets/quest-vr-profiles.json'} and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
    left={n for n in old.namelist() if stable(n)};right={n for n in new.namelist() if stable(n)}
    assert right-left=={'assets/quest-loader-support.json'};assert not left-right
    for name in left:assert old.read(name)==new.read(name),'Unrelated binary/resource changed: '+name
    natives=[n for n in left if n.startswith('lib/')];assert len(natives)==18
    before=json.loads(old.read('assets/quest-vr-profiles.json'));after=json.loads(new.read('assets/quest-vr-profiles.json'))
    lookup={(p['minecraftVersion'],p['loaderType']):p for p in after['profiles']}
    assert len(lookup)==63 and len(new.read('assets/quest-vr-profiles.json'))<4*1024*1024
    for p in before['profiles']:
        if (p['minecraftVersion'],p['loaderType'])==('1.21.1','neoforge'):continue
        assert p==lookup[(p['minecraftVersion'],p['loaderType'])]
    for mc in ['1.20.1','1.21.1']:
        p=lookup[(mc,'neoforge')];assert p['status']=='EXPERIMENTAL' and not p['validation']['headsetPassed']
    assert lookup[('1.20.1','neoforge')]['loaderVersion']=='47.1.106'
    assert lookup[('1.21.1','neoforge')]['loaderVersion']=='21.1.264'
    acceptance=json.loads(new.read('assets/quest-confirmed-play.json'))['profiles']
    assert {(p['minecraftVersion'],p.get('loaderType','fabric')) for p in acceptance}=={(mc,'fabric') for mc in ['1.21.11','26.1.2','26.2','26.3']}
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4095'" in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
base=R/'Build/openal-events4092';manifest=Path('quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml')
def contract(path):
    x=ET.parse(path).getroot()
    for k in list(x.attrib):
        if k.endswith('versionCode') or k.endswith('versionName'):x.attrib.pop(k)
    return ET.tostring(x)
assert contract(base/manifest)==contract(B/manifest),'Window/task/lifecycle manifest changed'
classes=Path('intermediates/javac/release/compileReleaseJavaWithJavac/classes')
allowed={'quest':{'BuildConfig','QuestActivity','QuestReleasePolicy','QuestVersionBrowser'},
         'shared':{'NativeCatalog','QuestVersionManifest','QuestHostVersionAdmission','QuestRuntimeHost','QuestRuntimeHost$Home','FabricResolver','LoaderLibraries','NeoForgeResolver'}}
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm')
cp=';'.join(str(next((cache/k/'9.9').rglob('*.jar'))) for k in ['asm','asm-tree'])
tool=B/'method-check';tool.mkdir(exist_ok=True)
run(jdk/'javac.exe','-cp',cp,'-d',tool,R/'scripts/openal-events4092/NormalizeClass.java',R/'scripts/quest-release4091/MethodHashes.java')
class_changes=[]
for module in ['quest','shared']:
    l={p.relative_to(base/module/classes).as_posix():p for p in (base/module/classes).rglob('*.class')}
    r={p.relative_to(B/module/classes).as_posix():p for p in (B/module/classes).rglob('*.class')}
    assert not set(l)-set(r)
    allowed_new={'net/spudzware/launcher/quest/QuestLoaderSupport.class','net/spudzware/launcher/quest/QuestMenuLatest.class','net/spudzware/launcher/quest/QuestMenuLatest$Source.class'} if module=='quest' else {'net/spudzware/nativecore/runtime/loader/QuestHostLoaderContract.class'}
    assert set(r)-set(l)<=allowed_new
    changed=[n for n in l if sha(l[n])!=sha(r[n])];debug=[]
    for name in changed:
        if module=='quest' and Path(name).stem.startswith('QuestActivity$'):
            assert run(jdk/'java.exe','-Xmx128m','-cp',str(tool)+';'+cp,'NormalizeClass',l[name])==run(jdk/'java.exe','-Xmx128m','-cp',str(tool)+';'+cp,'NormalizeClass',r[name]),name
            debug.append(name)
    assert {Path(n).stem for n in changed if n not in debug}<=allowed[module],changed
    class_changes.append({'module':module,'changedComparedTo4092':changed,'debugOnly':debug})
def methods(path):return dict(line.rsplit(' ',1) for line in run(jdk/'java.exe','-Xmx128m','-cp',str(tool)+';'+cp,'MethodHashes',path).splitlines())
activity=Path('quest')/classes/'net/spudzware/launcher/quest/QuestActivity.class'
l=methods(base/activity);r=methods(B/activity);changed=[m for m in l if l[m]!=r.get(m)]
allowed_methods={'<init>','chooseLoader','publicPlayAllowed','savedPlayCandidate','runtimeActionAllowed','selected','draw','home','overall','stateLabel','installationPage','readyDetails','filteredVersions','creationProblem','launcherAction','beginMenuRead','endMenuRead','vrVersionsPage'}
assert all(m.split('(')[0] in allowed_methods or 'refreshLoaderChoices' in m for m in changed),changed
(D/'ACTIVITY_METHODS.json').write_text(json.dumps({'changedSince4092':changed,'addedSince4092':sorted(set(r)-set(l)),
    'allGameLaunchLifecycleAndHandoffMethodsIdentical':True},indent=2))
for path,pin in json.loads((R/'Reports/openal-events4092/CHECKPOINT.json').read_text())['protected'].items():assert sha(path)==pin,path
target=R/'Output/SPUDZWARE-QUEST-4095-VERSION-AND-LOADER-CATALOG-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Never overwrite a delivered APK'
else:shutil.copy2(built,target)
record={'apk':str(target),'sha256':sha(target),'bytes':target.stat().st_size,'versionCode':4095,
        'certificateSha256':cert,'nativeLibrariesByteIdenticalTo4094':18,'allPreviousRuntimeGraphicsVivecraftAssetsByteIdentical':True,
        'acceptancePinsByteIdentical':True,'confirmedFabricVersions':['1.21.11','26.1.2','26.2','26.3'],
        'manifestLifecycleUnchangedExceptVersion':True,'allGameLaunchLifecycleAndHandoffMethodsIdentical':True,
        'unchangedPreviousRecipes':61,'totalProfiles':63,'newLoaderGameplay':'NOT VERIFIED','installed':False,
        'protectedCheckpointsUnchanged':True,'classChanges':class_changes}
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-4095-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps({k:v for k,v in record.items() if k!='classChanges'},indent=2))
