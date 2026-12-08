"""Compare candidates to their physically accepted APKs; no device writes."""
from pathlib import Path
import datetime, hashlib, json, re, shutil, subprocess, sys, zipfile, xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/loader-readiness';B=R/'Build/loader-readiness'
platform=sys.argv[1] if len(sys.argv)>1 else 'quest'
quest=platform=='quest'
if not quest:B=R/'Build/mobile-hosting4020'
old=R/('Output/SPUDZWARE-QUEST-4092-AUDIO-STARTUP-SIGNED.apk' if quest else 'Output/SPUDZWARE-ANDROID-4029-LANDSCAPE-CONTROLLER-SIGNED.apk')
module='quest' if quest else 'android';version=4093 if quest else 4030
built=B/module/'outputs/apk/release'/f'{module}-release.apk'
name=f'SPUDZWARE-{"QUEST" if quest else "ANDROID"}-{version}-LOADER-READINESS-SIGNED.apk';target=R/'Output'/name
if not built.is_file() and target.is_file():built=target
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
expected_old='cd51b20e5b465408d985d4d82f9b7b5844bee2d829a7b593ddfbe2f09551ce55' if quest else '935ecaf2a1b50e7f5a28c3b611699ed37e11688eacad129dcbfa1bc840a01290'
assert sha(old)==expected_old
protected=json.loads((R/'Reports/openal-events4092/CHECKPOINT.json').read_text())['protected']
for path,pin in protected.items():assert sha(path)==pin,path
with zipfile.ZipFile(old) as a,zipfile.ZipFile(built) as b:
    assert b.testzip() is None
    special={'AndroidManifest.xml'}|({'assets/quest-vr-profiles.json'} if quest else set())
    def stable(n):return not n.endswith('/') and n not in special and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
    names={n for n in a.namelist() if stable(n)};assert names=={n for n in b.namelist() if stable(n)}
    for name in names:assert a.read(name)==b.read(name),'Unrelated APK payload: '+name
    native_count=sum(n.startswith('lib/') for n in names)
    assert native_count==(18 if quest else 36)
    if quest:
        prior=json.loads(a.read('assets/quest-vr-profiles.json'));current=json.loads(b.read('assets/quest-vr-profiles.json'))
        lookup={(x['minecraftVersion'],x['loaderType']):x for x in current['profiles']}
        completed={('1.21.9','quilt'),('1.21.10','quilt')}
        for recipe in prior['profiles']:
            key=(recipe['minecraftVersion'],recipe['loaderType']);new=json.loads(json.dumps(lookup[key]))
            if key in completed:
                for field in ('vivecraftVariant','compatibilityRuntime','fabricCompatibilityVersion','resolvedLoaderMetadata'):
                    assert field not in recipe and field in new;new.pop(field)
            assert recipe==new,'Existing recipe changed: '+str(key)
        assert len(current['profiles'])==51 and len(b.read('assets/quest-vr-profiles.json'))<4*1024*1024
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
certificate='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert 'certificate SHA-256 digest: '+certificate in signature
(D/f'{platform}-signature.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);pkg='net.spudzware.launcher.'+('quest' if quest else 'mobile');assert f"name='{pkg}' versionCode='{version}'" in badging
(D/f'{platform}-badging.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
# Actual merged Android window/lifecycle manifest contract, apart from app version.
baseline=R/('Build/openal-events4092' if quest else 'Build/loader-readiness/phone4029-baseline')
manifest=Path(module)/'intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
def contract(path):
    root=ET.parse(path).getroot()
    for k in list(root.attrib):
        if k.endswith('versionCode') or k.endswith('versionName'):root.attrib.pop(k)
    return ET.tostring(root)
assert contract(baseline/manifest)==contract(B/manifest),'Android manifest/lifecycle contract changed'
classes='intermediates/javac/release/compileReleaseJavaWithJavac/classes'
intent={'quest':{'net/spudzware/launcher/quest/BuildConfig.class'},'android':{'net/spudzware/launcher/mobile/BuildConfig.class'},'shared':{
    'net/spudzware/nativecore/runtime/loader/FabricResolver.class','net/spudzware/nativecore/runtime/loader/LoaderLibraries.class',
    *({'net/spudzware/nativecore/QuestVersionManifest.class','net/spudzware/nativecore/runtime/QuestHostVersionAdmission.class','net/spudzware/nativecore/runtime/QuestRuntimeHost.class','net/spudzware/nativecore/runtime/QuestRuntimeHost$Home.class'} if quest else set())}}
checks=[]
for mod in (module,'shared'):
    left={p.relative_to(baseline/mod/classes).as_posix():p for p in (baseline/mod/classes).rglob('*.class')}
    right={p.relative_to(B/mod/classes).as_posix():p for p in (B/mod/classes).rglob('*.class')}
    assert left and right
    added=set(right)-set(left);assert added<=({'net/spudzware/nativecore/runtime/loader/QuestHostLoaderContract.class'} if mod=='shared' else set()),added
    assert not set(left)-set(right)
    changed={n for n in left if sha(left[n])!=sha(right[n])};assert changed<=intent[mod],(mod,changed)
    checks.append({'module':mod,'unchangedClasses':len(left)-len(changed),'changed':sorted(changed),'added':sorted(added)})
if quest:
    cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');cp=';'.join(str(next((cache/k/'9.9').rglob('*.jar'))) for k in ('asm','asm-tree'))
    out=B/'method-check';out.mkdir(exist_ok=True);run(jdk/'javac.exe','-cp',cp,'-d',out,R/'scripts/quest-release4091/MethodHashes.java')
    run(jdk/'javac.exe','-cp',cp,'-d',out,R/'scripts/openal-events4092/NormalizeClass.java')
    home=Path('shared')/classes/'net/spudzware/nativecore/runtime/QuestRuntimeHost$Home.class'
    assert run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'NormalizeClass',baseline/home)==run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'NormalizeClass',B/home),'Host Home executable code changed'
    for name,allowed in [('QuestRuntimeHost',{'verifyStack'}),('QuestHostVersionAdmission',{'validate'})]:
        relative=Path('shared')/classes/'net/spudzware/nativecore/runtime'/f'{name}.class'
        def methods(path):return dict(line.rsplit(' ',1) for line in run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'MethodHashes',path).splitlines())
        left=methods(baseline/relative);right=methods(B/relative);assert left.keys()==right.keys()
        changed=[m for m in left if left[m]!=right[m]];assert all(m.split('(')[0] in allowed for m in changed),changed
        checks.append({'class':name,'changedMethods':changed,'allOtherMethodsIdentical':True})
if target.exists():assert sha(target)==sha(built),'Never overwrite a delivered APK'
elif quest:shutil.copy2(built,target)
else:
    # Keep one finished phone candidate on the nearly full drive. This moves
    # only the newly verified APK; no protected or previous APK is replaced.
    assert built.resolve().is_relative_to((R/'Build/mobile-hosting4020').resolve())
    assert target.parent.resolve()==(R/'Output').resolve()
    built.rename(target)
record={'apk':str(target),'sha256':sha(target),'bytes':target.stat().st_size,'versionCode':version,'package':pkg,
    'certificateSha256':certificate,'baselineSha256':expected_old,'nativeLibrariesByteIdentical':native_count,
    'allGraphicsRuntimeAndVivecraftAssetsIdentical':True,'manifestUnchangedExceptVersion':True,'classChecks':checks,
    'protectedOriginalsUnchanged':True,'deviceWrites':False,'installed':False,'newLoaderGameplayVerified':False,
    'limits':'Metadata, recipe, dependency and host-gate tests are not game, Android processor or physical display verification.'}
(D/f'{platform}-APK-VERIFICATION.json').write_text(json.dumps(record,indent=2))
(R/'Output'/f'SPUDZWARE-{version}-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps({k:v for k,v in record.items() if k!='classChecks'},indent=2))
