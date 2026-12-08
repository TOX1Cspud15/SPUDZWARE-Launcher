from pathlib import Path
import hashlib,json,subprocess,shutil,zipfile,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/quest-grip4107';B=R/'Build/loader-readiness'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
old=R/'Output/SPUDZWARE-QUEST-4106-VERIFIED-26.1-FAMILY-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(old)=='0522071c770533afb4fae1a98804ba49ff3d96e6de486db945a5fde9236dbaef'
assert json.loads((D/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
with zipfile.ZipFile(old) as a,zipfile.ZipFile(built) as b:
 assert b.testzip() is None
 original=[n for n in a.namelist() if n.startswith('lib/') and not n.endswith('/')];assert len(original)==18
 for n in original:assert a.read(n)==b.read(n),'Working game library changed: '+n
 extras=set(n for n in b.namelist() if n.startswith('lib/') and not n.endswith('/'))-set(original)
 assert extras=={'lib/arm64-v8a/libdiscord_partner_sdk.so','lib/arm64-v8a/libspudzware_discord.so'},extras
 for n in extras:assert b.read(n)==(R/'Build/discord-presence/native'/n.removeprefix('lib/')).read_bytes()
 changed=[]
 for n in a.namelist():
  if n.startswith('assets/') and not n.endswith('/'):
   if a.read(n)!=b.read(n):changed.append(n)
 assert changed==['assets/quest-vr-profiles.json'],changed
 additions=set(n for n in b.namelist() if n.startswith('assets/') and not n.endswith('/'))-set(a.namelist())
 assert additions=={'assets/licenses/Discord-SDK-Open-Source-Notices.txt'},additions
 assert a.read('assets/quest-confirmed-play.json')==b.read('assets/quest-confirmed-play.json')
 before=json.loads(a.read('assets/quest-vr-profiles.json'));after=json.loads(b.read('assets/quest-vr-profiles.json'))
 assert len(before['profiles'])==len(after['profiles'])==63
 revised=[]
 for p,q in zip(before['profiles'],after['profiles']):
  if p==q:continue
  assert p['loaderType']==q['loaderType']=='fabric' and p['minecraftVersion']==q['minecraftVersion'] and q['minecraftVersion'] in ['1.21.10','1.21.9','1.21.8']
  q.pop('resolvedLoaderMetadata');assert p==q;revised.append(p['minecraftVersion'])
 assert set(revised)=={'1.21.10','1.21.9','1.21.8'}
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe');cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4107'" in badging;assert 'testOnly' not in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
manifest=run(sdk/'aapt2.exe','dump','xmltree',built,'--file','AndroidManifest.xml');(D/'MANIFEST.txt').write_text(manifest)
for forbidden in ['android.permission.RECORD_AUDIO','android.permission.MODIFY_AUDIO_SETTINGS','android.permission.FOREGROUND_SERVICE','android.permission.BLUETOOTH','com.discord.socialsdk.AuthenticationActivity','com.discord.socialsdk.ForegroundService']:assert forbidden not in manifest,forbidden
assert 'QuestApplication' in manifest and 'com.discord.socialsdk.rpc.IDiscordRpcService' in manifest
rows=[]
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
 a=ET.parse(p).getroot().attrib;assert int(a['failures'])==int(a['errors'])==int(a['skipped'])==0,a;rows.append(dict(suite=a['name'],passed=int(a['tests'])))
assert sum(x['passed'] for x in rows)==128,rows
(D/'TESTS.json').write_text(json.dumps(dict(passed=128,failed=0,suites=rows),indent=2))
target=R/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Do not replace a delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4107,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,testsPassed=128,originalNativeLibrariesByteIdentical=18,newNativeLibraries=sorted(extras),gameAssetsUnchanged=True,confirmedSixFabricRecordsUnchanged=True,loaderSnapshotsChecked=50,forgeAndNeoForgePathsPreserved=13,microphoneBluetoothForegroundPermissionsAdded=False,installed=False,discordProfileVisibilityVerified=False,hotbarPhysicallyVerified=False,handAttachmentCorrectionCompleted=False)
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-QUEST-4107-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n');print(json.dumps(record,indent=2))
