"""Verify new Mobile launcher components and freeze all accepted game inputs."""
from pathlib import Path
import hashlib,json,subprocess,zipfile,shutil,re
r=Path(__file__).resolve().parents[2];report=r/'Reports/mobile-startup4044-pc116'
base=r/'Output/Mobile-4043/SPUDZWARE Launcher Mobile.apk';built=r/'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk'
sdk=Path.home()/'AppData/Local/Android/Sdk/build-tools/35.0.0';java=r.parent/'TOOLS/jdk17/bin/java.exe'
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*a):return subprocess.check_output([str(x) for x in a],cwd=r,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
def files(z,prefix):return {n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith(prefix) and not n.endswith('/')}
assert 'BUILD SUCCESSFUL' in (report/'MOBILE-BUILD.log').read_text(encoding='utf-8',errors='replace')
assert sha(base)=='4ea52c359c57da99d0ded71c632e5e70f68803c9e54bc84556199272c081dd90'
before=json.loads((report/'MOBILE-CLASSES-BEFORE.json').read_text());after={}
for project in ['android','shared']:
 folder=r/'Build/mobile-hosting4020'/project/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
 if folder.exists():
  for f in folder.rglob('*.class'):after[project+'/'+f.relative_to(folder).as_posix()]=sha(f)
 else:
  with zipfile.ZipFile(r/'Build/mobile-hosting4020'/project/'intermediates/compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar') as z:
   for n in z.namelist():
    if n.endswith('.class'):after[project+'/'+n]=hashlib.sha256(z.read(n)).hexdigest()
changed=sorted(n for n,h in before.items() if after.get(n)!=h);added=sorted(set(after)-set(before))
assert changed==['android/net/spudzware/launcher/mobile/BuildConfig.class','android/net/spudzware/launcher/mobile/LauncherActivity.class'],changed
assert added==sorted('android/net/spudzware/launcher/mobile/'+n+'.class' for n in ['PhoneApplication','PhoneDiscordPolicy','PhoneDiscordPresence','PhoneStartupPolicy','PhoneStartupScreen','PhoneStartupScreen$Api28']),added
assert not set(before)-set(after)
with zipfile.ZipFile(base) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 baseline=files(old,'lib/');current=files(new,'lib/');assert len(baseline)==36
 for n,h in baseline.items():assert current.get(n)==h,'Existing native library changed: '+n
 additions=sorted(set(current)-set(baseline));expected=sorted('lib/'+abi+'/'+name for abi in ['arm64-v8a','x86_64'] for name in ['libdiscord_partner_sdk.so','libspudzware_mobile_discord.so']);assert additions==expected,additions
 for abi in ['arm64-v8a','x86_64']:
  bridge=new.read('lib/'+abi+'/libspudzware_mobile_discord.so');assert b'SPUDZWARE Mobile' in bridge;assert b'Java_net_spudzware_launcher_mobile_PhoneDiscordPresence_nativePublish' in bridge
 assets=files(old,'assets/');newassets=files(new,'assets/');assert len(assets)==78
 for n,h in assets.items():assert newassets.get(n)==h,'Existing runtime asset changed: '+n
 assert set(newassets)-set(assets)=={'assets/launcher/startup-logo.webp','assets/licenses/Discord-SDK-Open-Source-Notices.txt'}
 assert files(old,'res/')==files(new,'res/');assert old.read('resources.arsc')==new.read('resources.arsc')
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert cert in signature
(report/'MOBILE-SIGNATURE.txt').write_text(signature,encoding='utf-8')
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.mobile' versionCode='4044' versionName='0.6.2'" in badging;assert "application-label:'SPUDZWARE Launcher Mobile'" in badging
(report/'MOBILE-BADGING.txt').write_text(badging,encoding='utf-8')
def permissions(p):return sorted(l.strip() for l in run(sdk/'aapt2.exe','dump','permissions',p).splitlines() if l.strip().startswith('uses-permission:'))
assert permissions(base)==permissions(built),'Unexpected permission added'
manifest=run(sdk/'aapt2.exe','dump','xmltree','--file','AndroidManifest.xml',built)
assert 'PhoneApplication' in manifest and 'com.discord.socialsdk.rpc.IDiscordRpcService' in manifest
assert 'com.discord.socialsdk.AuthenticationActivity' not in manifest and 'com.discord.socialsdk.ForegroundService' not in manifest
assert 'android.permission.RECORD_AUDIO' not in manifest and 'android.permission.BLUETOOTH' not in manifest
(report/'MOBILE-MANIFEST.txt').write_text(manifest,encoding='utf-8')
run(sdk/'zipalign.exe','-c','4',built)
for name in ['MicrosoftAuth.java']:
 p='native/shared/src/main/java/net/spudzware/nativecore/'+name;assert (r/p).read_bytes()==(report/'before-mobile4043'/p).read_bytes()
out=r/'Output/Mobile-4044';out.mkdir(exist_ok=True);target=out/'SPUDZWARE Launcher Mobile.apk'
if target.exists():assert sha(target)==sha(built),'Never overwrite delivered APK bytes'
else:shutil.copy2(built,target)
result={'platform':'android','version':'0.6.2','versionCode':4044,'packageId':'net.spudzware.launcher.mobile','signerSha256':cert,'sha256':sha(target),'size':target.stat().st_size,'artifact':str(target),'existingNativeLibrariesByteIdentical':36,'addedNativeLibraries':additions,'existingGameAssetsByteIdentical':78,'newLauncherAsset':'launcher/startup-logo.webp','resourcesByteIdentical':True,'permissionsUnchanged':True,'protectedProductionClassesUnchanged':len(before)-len(changed),'changedClasses':changed,'newClasses':added,'sdkAarSha256':sha(r/'native/quest/libs/discord_partner_sdk.aar'),'discordApplicationId':'1372412142082457712','discordActivityName':'SPUDZWARE Mobile','installed':False,'phoneUiVerified':False,'gameplayVerifiedThisBuild':False,'published':False}
(report/'mobile-VERIFIED.json').write_text(json.dumps(result,indent=2),encoding='utf-8');(out/'SHA256SUMS.txt').write_text(result['sha256']+'  '+target.name+'\n')
notes='Animated official startup logo while the saved Minecraft account restores. Immediate Home on success or error; Open Account escape for a slow connection. Optional SPUDZWARE Mobile Discord activity through the signed-in Discord Android app. Existing account ownership checks, game launch, touch controls, graphics, worlds and mods are preserved.'
(out/'RELEASE-NOTES.txt').write_text(notes+'\n',encoding='utf-8');(out/'README.txt').write_text('SPUDZWARE Launcher Mobile 0.6.2 / 4044\n\n'+notes+'\n\nLocal signed update candidate. Original signing certificate/package ID preserved. 36 existing native libraries,78 existing game/runtime assets and368 existing compiled classes preserved byte for byte. Adds the optional official Discord SDK/bridge for two ABIs; no microphone, Bluetooth, bot token or new Discord sign-in. Discord must be installed and signed in; presence and this build still need phone testing.\n\nPhone4043 remains installed for the in-app updater test. This package has NOT been installed, uploaded or published. Do not clear app data or uninstall.\n',encoding='utf-8')
print(json.dumps(result))
