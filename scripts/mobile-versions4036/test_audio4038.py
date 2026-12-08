"""Exercise actual packaged bindings and actual26.1-family Minecraft audio-query bytecode."""
from pathlib import Path
import ast,hashlib,json,subprocess,zipfile,os
root=Path(__file__).resolve().parents[2];dest=root/'Reports/mobile-launch4038';build=root/'Build/mobile-launch4038/audio';build.mkdir(parents=True,exist_ok=True)
tree=ast.parse((root/'scripts/openal-events4092/run_host_checks.py').read_text());sources=None
for node in tree.body:
    if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='sources' for t in node.targets):sources=ast.literal_eval(node.value)
assert sources and len(sources)==7
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm')
asm=os.pathsep.join(str(next((cache/name/'9.9').rglob('*.jar'))) for name in ['asm','asm-tree'])
jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');tools=build/'tools';tools.mkdir(exist_ok=True)
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
run(jdk/'javac.exe','-cp',asm,'-d',tools,root/'scripts/openal-events4092/ExtractMinecraftAudioCheck.java')
clients=json.loads((root/'Reports/mobile-versions4036/CLIENTS.json').read_text());results=[]
with zipfile.ZipFile(root/'Output/SPUDZWARE-ANDROID-4037-RUNTIME-EXIT-SIGNED.apk') as before,zipfile.ZipFile(root/'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk') as after:
    for game in ['26.1.2','26.1.1','26.1']:
        folder=build/game;classes=folder/'classes';classes.mkdir(parents=True,exist_ok=True);files=[]
        client=next(x for x in clients if x['minecraft']==game)
        with Path(client['file']).open('rb') as stream:assert hashlib.file_digest(stream,'sha1').hexdigest()==client['sha1']
        run(jdk/'java.exe','-Xmx128m','-cp',str(tools)+os.pathsep+asm,'ExtractMinecraftAudioCheck',client['file'],classes)
        asset='assets/runtime/lwjgl34/compat/phone-'+game+'-input.jar';old=folder/'original.jar';new=folder/'corrected.jar';old.write_bytes(before.read(asset));new.write_bytes(after.read(asset))
        for name,text in sources.items():
            path=folder/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);files.append(path)
        run(jdk/'javac.exe','-cp',str(classes)+os.pathsep+str(old),'-d',classes,*files)
        for mode,jar in [('original',old),('fixed',new)]:
            output=run(jdk/'java.exe','-Xmx128m','-Xverify:all','-cp',str(classes)+os.pathsep+str(jar),'AudioQueryProbe',mode)
            (dest/(game+'-'+mode+'-audio.txt')).write_text(output)
            summary=next(x for x in output.splitlines() if x.startswith('RESULT '))
            if mode=='original':assert 'originalZeroPointerFailures=7' in summary
            else:assert 'unsupportedQueries=6' in summary and 'nonzeroForwardingCases=6' in summary and 'minecraftPollingFallback=true' in summary
            results.append({'minecraft':game,'mode':mode,'result':summary,'jarSha256':hashlib.sha256(jar.read_bytes()).hexdigest()})
        with zipfile.ZipFile(old) as a,zipfile.ZipFile(new) as b:
            assert a.namelist()==b.namelist();assert [name for name in a.namelist() if a.read(name)!=b.read(name)]==['org/lwjgl/openal/SOFTSystemEvents.class']
        print(game,'actual Minecraft audio-query fallback and nonzero forwarding passed',flush=True)
(dest/'AUDIO_VERIFICATION.json').write_text(json.dumps({'cases':results,'actualOfficialMinecraftQueryBytecode':True,'actualPackagedPhoneBindingBytes':True,'androidNativeAudioOutputVerified':False},indent=2))
