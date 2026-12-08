"""Verify exact signed candidates, immutable deliveries and protected game inputs."""
from pathlib import Path
import hashlib,json,os,re,shutil,subprocess,sys,zipfile
ROOT=Path(__file__).resolve().parents[2];REPORT=ROOT/'Reports/mobile-meta-live4043-4113'
SDK=Path.home()/'AppData/Local/Android/Sdk/build-tools/35.0.0';JAVA=ROOT.parent/'TOOLS/jdk17/bin/java.exe'
CERT='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
PLATFORMS={
 'mobile':{'platform':'android','version':'0.6.1','code':4043,'label':'SPUDZWARE Launcher Mobile','package':'net.spudzware.launcher.mobile','base':'Output/Mobile-4042/SPUDZWARE Launcher Mobile.apk','build':'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk','classroot':'Build/mobile-hosting4020','projects':['android','shared'],'libs':36,'assets':78,'out':'Mobile-4043'},
 'meta':{'platform':'quest-arm64','version':'0.7.1','code':4113,'label':'SPUDZWARE Launcher Meta','package':'net.spudzware.launcher.quest','base':'Output/Meta-4112/SPUDZWARE Launcher Meta.apk','build':'Build/quest-living4111/launcher/quest/outputs/apk/release/quest-release.apk','classroot':'Build/quest-living4111/launcher','projects':['quest','shared'],'libs':20,'assets':109,'out':'Meta-4113'}}
def sha(p):
 with p.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=ROOT,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
def payload(z,prefix):return {n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith(prefix) and not n.endswith('/')}
def classes(cfg):
 result={}
 for project in cfg['projects']:
  folder=ROOT/cfg['classroot']/project/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
  jar=ROOT/cfg['classroot']/project/'intermediates/compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar'
  if jar.is_file():
   with zipfile.ZipFile(jar) as z:
    for name in z.namelist():
     if name.endswith('.class'):result[project+'/'+name]=hashlib.sha256(z.read(name)).hexdigest()
  for p in folder.rglob('*.class'):result[project+'/'+p.relative_to(folder).as_posix()]=sha(p)
 return result
for kind in sys.argv[1:] or PLATFORMS:
 cfg=PLATFORMS[kind];base=ROOT/cfg['base'];build=ROOT/cfg['build']
 assert 'BUILD SUCCESSFUL' in (REPORT/(kind.upper()+'-BUILD.log')).read_text(encoding='utf-8',errors='replace'),kind+' build has not passed'
 before=json.loads((REPORT/(kind+'-CLASSES-BEFORE.json')).read_text());after=classes(cfg)
 changed=[n for n,h in before.items() if after.get(n)!=h];added=sorted(set(after)-set(before))
 permitted={'shared/net/spudzware/nativecore/NativeCatalog.class','shared/net/spudzware/nativecore/NativeSettings.class','shared/net/spudzware/nativecore/runtime/QuestModCompatibility.class','shared/net/spudzware/nativecore/update/LauncherUpdateClient.class'}
 if kind=='mobile':permitted|={'android/net/spudzware/launcher/mobile/'+name+'.class' for name in ['BuildConfig','LauncherActivity','RuntimeScreen']}
 else:permitted|={'quest/net/spudzware/launcher/quest/'+name+'.class' for name in ['BuildConfig','QuestActivity','QuestActivity$2','QuestActivity$3']}
 assert set(changed)<=permitted,changed
 # AGP's generated R class lives in its bundled JAR, outside the old javac tree.
 # The APK resource table itself is required to remain byte-identical below.
 assert all(n.startswith('shared/net/spudzware/nativecore/update/LauncherUpdateClient$') or n=='shared/net/spudzware/nativecore/R.class' for n in added),added
 assert not (set(before)-set(after)),'Production classes missing'
 with zipfile.ZipFile(base) as a,zipfile.ZipFile(build) as b:
  assert b.testzip() is None
  for prefix in ('lib/','assets/','res/'):
   assert payload(a,prefix)==payload(b,prefix),kind+' '+prefix+' changed'
  assert a.read('resources.arsc')==b.read('resources.arsc'),'Resource table changed'
  assert len(payload(b,'lib/'))==cfg['libs'];assert len(payload(b,'assets/'))==cfg['assets']
 signature=run(JAVA,'-Xmx128m','-jar',SDK/'lib/apksigner.jar','verify','--verbose','--print-certs',build);assert CERT in signature
 (REPORT/(kind+'-SIGNATURE.txt')).write_text(signature,encoding='utf-8')
 badging=run(SDK/'aapt2.exe','dump','badging',build);assert f"name='{cfg['package']}' versionCode='{cfg['code']}' versionName='{cfg['version']}'" in badging;assert f"application-label:'{cfg['label']}'" in badging
 (REPORT/(kind+'-BADGING.txt')).write_text(badging,encoding='utf-8')
 assert run(SDK/'aapt2.exe','dump','permissions',base)==run(SDK/'aapt2.exe','dump','permissions',build)
 def manifest(apk):return '\n'.join(n for n in run(SDK/'aapt2.exe','dump','xmltree','--file','AndroidManifest.xml',apk).splitlines() if not re.search(r'A: (?:android|http://schemas.android.com/apk/res/android):(versionCode|versionName)\(',n))
 assert manifest(base)==manifest(build),'Manifest changed beyond version'
 run(SDK/'zipalign.exe','-c','4',build)
 destination=ROOT/'Output'/cfg['out']/(cfg['label']+'.apk');destination.parent.mkdir(parents=True,exist_ok=True)
 if destination.exists():assert sha(destination)==sha(build),'Never overwrite a delivered APK'
 else:shutil.copy2(build,destination)
 result={'platform':cfg['platform'],'version':cfg['version'],'versionCode':cfg['code'],'packageId':cfg['package'],'signerSha256':CERT,'sha256':sha(destination),'size':destination.stat().st_size,'artifact':str(destination),'nativeLibrariesByteIdentical':cfg['libs'],'assetsByteIdentical':cfg['assets'],'resourcesByteIdentical':True,'manifestOnlyVersionChanged':True,'protectedProductionClassesUnchanged':len(before)-len(changed),'changedClasses':changed,'newClasses':added,'installed':False,'gameplayVerifiedThisBuild':False,'published':False}
 (REPORT/(kind+'-VERIFIED.json')).write_text(json.dumps(result,indent=2),encoding='utf-8')
 (destination.parent/'SHA256SUMS.txt').write_text(result['sha256']+'  '+destination.name+'\n',encoding='utf-8')
 (destination.parent/'README.txt').write_text(f'''{cfg['label']}\nEarly APK candidate {cfg['version']} / build {cfg['code']}\n\nLive startup update checks and verified in-place APK updates.\nStable and opt-in Beta channels; signed package identity checked before installation.\nCompatible Java mods use game/loader, dependency and archive validation.\nMeta allows ordinary manual mod selections without falsely marking them device tested.\nGraphics/VR replacements still need a compatible Android/Quest port.\n\nAll existing native libraries, game assets, resources and the game Activity are\npreserved. Accounts, worlds, instances, settings and existing mod files are kept.\nOriginal signing certificate and package ID unchanged.\n\nBuild/package/local delivery checks do not establish physical gameplay or that\nevery third-party mod works. Live updater deployment and publishing are separate.\nNo automatic device install, data clearing, server start or publication.\n''',encoding='utf-8')
 print(json.dumps({'platform':kind,'artifact':str(destination),'sha256':result['sha256'],'classesPreserved':result['protectedProductionClassesUnchanged']}))
