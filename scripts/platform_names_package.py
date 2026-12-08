"""Verify naming-only signed Android artifacts and preserve existing deliveries."""
from pathlib import Path
import hashlib, json, os, re, shutil, subprocess, zipfile

root = Path(__file__).resolve().parents[1]
report = root/'Reports/platform-names4042-4112'
sdk = Path(os.environ.get('LOCALAPPDATA',str(Path.home()/'AppData/Local')))/'Android/Sdk/build-tools/35.0.0'
jdk = root.parent/'TOOLS/jdk17/bin'
def sha(path):
    with path.open('rb') as stream: return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):
    return subprocess.check_output([str(a) for a in args],cwd=root,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
baseline = json.loads((report/'BASELINE.json').read_text())
changed = []
for name, digest in baseline['files'].items():
    if sha(root/name) != digest: changed.append(name)
assert sorted(changed) == sorted(baseline['allowedEdits']), changed
for name in changed:
    old = (report/'before'/name).read_text(); now = (root/name).read_text()
    expected = old.replace('android:label="SPUDZWARE"','android:label="SPUDZWARE Launcher Mobile"').replace('android:label="SPUDZWARE VR"','android:label="SPUDZWARE Launcher Meta"')
    expected = expected.replace('versionCode 4041','versionCode 4042').replace("versionName '0.6.0-mobile-loading41'","versionName '0.6.0-mobile-name42'")
    expected = expected.replace('versionCode 4111','versionCode 4112').replace("versionName '0.7.0-quest-living111'","versionName '0.7.0-quest-name112'")
    assert expected == now, 'Unexpected source edit: '+name

platforms = [
    ('mobile',4042,'SPUDZWARE Launcher Mobile','net.spudzware.launcher.mobile','0.6.0-mobile-name42',
     'Output/SPUDZWARE-ANDROID-4041-LOADING-POLISH-SIGNED.apk','Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk'),
    ('meta',4112,'SPUDZWARE Launcher Meta','net.spudzware.launcher.quest','0.7.0-quest-name112',
     'Output/SPUDZWARE-QUEST-4111-LIVING-VALLEY-SIGNED.apk','Build/quest-living4111/launcher/quest/outputs/apk/release/quest-release.apk')]
results = []
def payload(z,prefix):
    return {n[len(prefix):]:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith(prefix) and not n.endswith('/')}
def deliver(source,destination):
    destination.parent.mkdir(parents=True,exist_ok=True)
    if destination.exists(): assert sha(source)==sha(destination),'Do not overwrite a delivery'
    else: shutil.copy2(source,destination)
    return {'path':str(destination),'bytes':destination.stat().st_size,'sha256':sha(destination)}

for kind,code,label,pkg,version,old_path,new_path in platforms:
    build = json.loads((report/(kind+'-BUILD.json')).read_text())
    assert build['exitCode'] == 0
    assert not build['changedProductionClasses'], build['changedProductionClasses']
    old,new = root/old_path,root/new_path
    with zipfile.ZipFile(old) as a,zipfile.ZipFile(new) as b:
        assert b.testzip() is None
        for prefix in ('assets/','lib/','res/'):
            assert payload(a,prefix)==payload(b,prefix),kind+' '+prefix+' changed'
        assert a.read('resources.arsc')==b.read('resources.arsc'),'Resources changed'
        libs = len(payload(b,'lib/'));assets = len(payload(b,'assets/'))
    identity = json.loads((root/('native/android/signing-identity.json' if kind=='mobile' else 'native/quest/signing-identity.json')).read_text())
    signature = run(jdk/'java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',new)
    assert identity['certificate_sha256'] in signature
    (report/(kind+'-SIGNATURE.txt')).write_text(signature,encoding='utf-8')
    badging = run(sdk/'aapt2.exe','dump','badging',new)
    assert f"name='{pkg}' versionCode='{code}'" in badging
    assert f"versionName='{version}'" in badging
    assert f"application-label:'{label}'" in badging
    (report/(kind+'-BADGING.txt')).write_text(badging,encoding='utf-8')
    assert run(sdk/'aapt2.exe','dump','permissions',old)==run(sdk/'aapt2.exe','dump','permissions',new)
    def normalized_manifest(apk):
        text=run(sdk/'aapt2.exe','dump','xmltree','--file','AndroidManifest.xml',apk)
        return '\n'.join(line for line in text.splitlines() if not re.search(r'A: (?:android|http://schemas.android.com/apk/res/android):(versionCode|versionName|label)\(',line))
    assert normalized_manifest(old)==normalized_manifest(new),'Manifest changed beyond name/version'
    out = root/'Output'/('Mobile-4042' if kind=='mobile' else 'Meta-4112')
    files = [deliver(new,out/(label+'.apk'))]
    bundle_check = None
    if kind == 'mobile':
        aab=root/'Build/mobile-hosting4020/android/outputs/bundle/release/android-release.aab'
        with zipfile.ZipFile(aab) as b,zipfile.ZipFile(new) as a:
            assert b.testzip() is None
            assert payload(b,'base/assets/')==payload(a,'assets/')
            assert payload(b,'base/lib/')==payload(a,'lib/')
            dex = {n:hashlib.sha256(a.read(n)).hexdigest() for n in a.namelist() if n.endswith('.dex') and '/' not in n}
            assert dex==payload(b,'base/dex/')
        cache=Path.home()/'.gradle/caches/modules-2/files-2.1'
        jars=[str(sorted((cache/group/artifact).glob('*/*/*.jar'))[-1]) for group,artifact in [('com.android.tools.build','aapt2-proto'),('com.google.protobuf','protobuf-java')]]
        cp=os.pathsep.join(jars);classes=root/'Build/mobile-loading4041/aab-verifier';classes.mkdir(exist_ok=True)
        run(jdk/'javac.exe','-J-Xmx128m','-cp',cp,'-d',classes,root/'scripts/mobile-loading4041/VerifyBundle.java')
        bundle_check=json.loads(run(jdk/'java.exe','-Xmx128m','-cp',str(classes)+os.pathsep+cp,'VerifyBundle',aab,identity['certificate_sha256'],pkg,str(code),version,label))
        files.append(deliver(aab,out/(label+'.aab')))
    (out/'SHA256SUMS.txt').write_text(''.join(f"{x['sha256']}  {Path(x['path']).name}\n" for x in files),encoding='utf-8')
    (out/'README.txt').write_text(f'''{label}
Build {code} / {version}

Naming-only update: app icon label and download filename use the requested name.
Package ID and original signing certificate are unchanged. All native game
libraries, game assets, UI resources and non-BuildConfig production classes match
the preceding delivered build. No game launch, rendering or control changes.

This does not fix or retest any earlier game/device issue. Previous releases,
accounts, worlds, instances, mods and settings are preserved. No automatic
installation, store upload or publication was performed. A new exact-APK
approval is required before installing either platform update on a device.
''',encoding='utf-8')
    results.append({'platform':kind,'label':label,'versionCode':code,'versionName':version,'package':pkg,'files':files,'originalSigningIdentityVerified':True,'nativeLibrariesPreserved':libs,'assetsPreserved':assets,'resourcesByteIdentical':True,'productionClassesPreservedExcludingBuildConfig':build['productionClassFilesCheckedExcludingBuildConfig'],'manifestOnlyNameAndVersionChanged':True,'bundleVerification':bundle_check,'installed':False,'published':False})

result={'status':'passed','namingOnly':True,'sourceEdits':changed,'previousSourcesAndDeliveriesChecked':len(baseline['files']),'platforms':results}
(report/'VERIFIED.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
