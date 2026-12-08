"""Deliver4096 only after exact APK, ABI, source and preservation checks."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,zipfile,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/legacy-fml4096';B=R/'Build/loader-readiness'
prior=R/'Output/SPUDZWARE-QUEST-4095-VERSION-AND-LOADER-CATALOG-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],encoding='utf-8',stderr=subprocess.STDOUT)
assert sha(prior)=='8a68c620d8922df1f7475bbfe7c0e2dbfda50d2aa64c525f8b5e1092f7c4d226'
component_report=json.loads((D/'COMPONENTS.json').read_text());components=component_report['components'];new_assets={'assets/'+c['artifact']['asset'] for c in components};assert len(new_assets)==2
metadata={'assets/spudzware-runtime.json','assets/quest-vivecraft-components.json','assets/quest-loader-support.json'}
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
    assert new.testzip() is None
    def stable(n):return not n.endswith('/') and n!='AndroidManifest.xml' and n not in metadata and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
    left={n for n in old.namelist() if stable(n)};right={n for n in new.namelist() if stable(n)}
    assert right-left==new_assets and not left-right
    for name in left:assert old.read(name)==new.read(name),'Unrelated asset/native/resource changed: '+name
    assert len([n for n in left if n.startswith('lib/')])==18
    before=json.loads(old.read('assets/spudzware-runtime.json'));after=json.loads(new.read('assets/spudzware-runtime.json'))
    pin=json.loads((R/'native/quest/runtime/legacy-fml-contract.json').read_text())
    assert after['quest']['adapterContracts'].pop()==pin and after==before,'Prior runtime metadata changed'
    assert len(new.read('assets/spudzware-runtime.json'))<1024*1024
    a=json.loads(old.read('assets/quest-vivecraft-components.json'));b=json.loads(new.read('assets/quest-vivecraft-components.json'))
    assert b['components'][:len(a['components'])]==a['components'] and len(b['components'])==len(a['components'])+2
    b.pop('components');a.pop('components');b.pop('revision');a.pop('revision');assert a==b
    a=json.loads(old.read('assets/quest-loader-support.json'));b=json.loads(new.read('assets/quest-loader-support.json'))
    changed=[]
    for before,after in zip(a['rows'],b['rows']):
        if before!=after:
            assert after['status']=='SOURCE_COMPONENT_AVAILABLE' and not after['physicalVerified'];changed.append((after['minecraftVersion'],after['loader']))
    assert set(changed)=={('1.21.9','forge'),('1.21.10','forge'),('1.21.10','neoforge')}
    for c in components:
        data=new.read('assets/'+c['artifact']['asset']);assert hashlib.sha256(data).hexdigest()==c['artifact']['checksum']
    assert old.read('assets/quest-confirmed-play.json')==new.read('assets/quest-confirmed-play.json')
    assert old.read('assets/quest-vr-profiles.json')==new.read('assets/quest-vr-profiles.json')
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert 'certificate SHA-256 digest: '+cert in signature
(D/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4096'" in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
base=R/'Build/openal-events4092';manifest=Path('quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml')
def window_contract(p):
    x=ET.parse(p).getroot()
    for k in list(x.attrib):
        if k.endswith('versionCode') or k.endswith('versionName'):x.attrib.pop(k)
    return ET.tostring(x)
assert window_contract(base/manifest)==window_contract(B/manifest),'Activity/window/task contract changed'
source=Path('native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java')
assert (R/source).read_text()==run('git','-C',R,'show','checkpoint/quest4095-version-menu-candidate:'+source.as_posix()).replace('\r\n','\n'),'Launcher/handoff source changed'
classes=Path('intermediates/javac/release/compileReleaseJavaWithJavac/classes')
allowed={'quest':{'BuildConfig','QuestActivity','QuestReleasePolicy','QuestVersionBrowser'},'shared':{'NativeCatalog','QuestVersionManifest','QuestHostVersionAdmission','QuestRuntimeHost','QuestRuntimeHost$Home','FabricResolver','LoaderLibraries','NeoForgeResolver','VrArchivePort'}}
asm=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');cp=';'.join(str(next((asm/n/'9.9').rglob('*.jar'))) for n in ['asm','asm-tree'])
tool=B/'method-check';tool.mkdir(exist_ok=True)
run(jdk/'javac.exe','-J-Xmx128m','-cp',cp,'-d',tool,R/'scripts/openal-events4092/NormalizeClass.java',R/'scripts/quest-release4091/MethodHashes.java')
class_changes=[]
for module in ['quest','shared']:
    l={p.relative_to(base/module/classes).as_posix():p for p in (base/module/classes).rglob('*.class')};r={p.relative_to(B/module/classes).as_posix():p for p in (B/module/classes).rglob('*.class')}
    assert not set(l)-set(r)
    added={'net/spudzware/launcher/quest/QuestLoaderSupport.class','net/spudzware/launcher/quest/QuestMenuLatest.class','net/spudzware/launcher/quest/QuestMenuLatest$Source.class'} if module=='quest' else {'net/spudzware/nativecore/runtime/loader/QuestHostLoaderContract.class'}
    assert set(r)-set(l)<=added
    changed=[n for n in l if sha(l[n])!=sha(r[n])];debug=[]
    for name in changed:
        if module=='quest' and Path(name).stem.startswith('QuestActivity$'):
            assert run(jdk/'java.exe','-Xmx64m','-cp',str(tool)+';'+cp,'NormalizeClass',l[name])==run(jdk/'java.exe','-Xmx64m','-cp',str(tool)+';'+cp,'NormalizeClass',r[name]),name
            debug.append(name)
    assert {Path(n).stem for n in changed if n not in debug}<=allowed[module],changed
    class_changes.append(dict(module=module,changedComparedTo4092=changed,debugOnly=debug))
def methods(p):return dict(line.rsplit(' ',1) for line in run(jdk/'java.exe','-Xmx64m','-cp',str(tool)+';'+cp,'MethodHashes',p).splitlines())
archive=Path('shared')/classes/'net/spudzware/nativecore/runtime/vr/VrArchivePort.class'
a,b=methods(base/archive),methods(B/archive);archive_changes=[n for n in a if a[n]!=b.get(n)]
assert set(a)==set(b) and len(archive_changes)==1 and archive_changes[0].startswith('rewrite('),archive_changes
activity=Path('quest')/classes/'net/spudzware/launcher/quest/QuestActivity.class';a,b=methods(base/activity),methods(B/activity)
prior_methods=json.loads((R/'Reports/version-rollout4095/ACTIVITY_METHODS.json').read_text())
assert [n for n in a if a[n]!=b.get(n)]==prior_methods['changedSince4092'],'An additional launcher method changed'
for p,pin in json.loads((R/'Reports/openal-events4092/CHECKPOINT.json').read_text())['protected'].items():assert sha(p)==pin,p
rows=json.loads((D/'HOST_FINAL_CHECKS.json').read_text())['rows'];assert len(rows)==3 and all(x['status']=='HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED' and not x['hardwareVerified'] for x in rows)
assert sha(component_report['sourceArchive'])==component_report['sourceArchiveSha256']
target=R/'Output/SPUDZWARE-QUEST-4096-LEGACY-LOADERS-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Never overwrite a delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),sha256=sha(target),bytes=target.stat().st_size,versionCode=4096,certificateSha256=cert,
    installed=False,hardwareTested=False,newNativeFmlChoices=[dict(minecraftVersion=x['minecraftVersion'],loader=x['loader'],loaderVersion=x['loaderVersion']) for x in rows],
    nativeLibrariesByteIdenticalTo4095=18,allPriorGameGraphicsRuntimeBinaryAssetsIdentical=True,all63PriorBundledProfilesIdentical=True,
    allFourPhysicalAcceptancePinsIdentical=True,manifestWindowLifecycleUnchanged=True,launcherActivitySourceIdenticalTo4095=True,
    archiveMethodChanges=archive_changes,classChanges=class_changes,protected4065Unchanged=True,
    sourceBundle=component_report['sourceArchive'],additionalContractOnly=True,newLoaderGameplay='UNVERIFIED')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-4096-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps({k:v for k,v in record.items() if k!='classChanges'},indent=2))
