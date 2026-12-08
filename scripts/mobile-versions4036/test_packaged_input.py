"""Exercise real packaged phone helpers with named API fixtures; never launch Minecraft."""
from pathlib import Path
import ast,hashlib,json,os,subprocess,urllib.request,zipfile
R=Path(__file__).resolve().parents[2];B=R/'Build/mobile-versions4036/jvm';D=R/'Reports/mobile-versions4036';B.mkdir(exist_ok=True)
tree=ast.parse((R/'scripts/mobile-touch4033/test_game_input.py').read_text());fixtures=None
for n in tree.body:
 if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='files' for t in n.targets):fixtures=ast.literal_eval(n.value)
assert fixtures and len(fixtures)==23
apk=R/'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk';java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');results=[]
with zipfile.ZipFile(apk) as z:
 for version in ['26.3','26.2','26.1']:
  root=B/version;src=root/'src';classes=root/'classes';src.mkdir(parents=True,exist_ok=True);classes.mkdir(exist_ok=True)
  asset='runtime/lwjgl34/android-lwjgl34.jar' if version=='26.3' else 'runtime/lwjgl34/compat/phone-'+version+'-input.jar'
  bridge=root/'phone.jar';bridge.write_bytes(z.read('assets/'+asset))
  for name,body in fixtures.items():
   if version=='26.1' and name=='net/minecraft/client/renderer/GameRenderer.java':body=body.replace('mainCamera()','getMainCamera()')
   p=src/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+str(Path(name).parent).replace('\\','.').replace('/','.')+';'+body,encoding='utf-8')
  metadata=json.loads((D/(version+'-version.json')).read_text());lib=next(x['downloads']['artifact'] for x in metadata['libraries'] if x['name'].startswith('org.joml:joml:'))
  joml=B/('joml-'+lib['sha1']+'.jar')
  if not joml.exists():joml.write_bytes(urllib.request.urlopen(lib['url'],timeout=30).read())
  assert hashlib.file_digest(joml.open('rb'),'sha1').hexdigest()==lib['sha1']
  cp=os.pathsep.join([str(bridge),str(joml)])
  p=subprocess.run([str(java/'javac.exe'),'-encoding','UTF-8','-cp',cp,'-d',str(classes),*[str(p) for p in src.rglob('*.java')]],capture_output=True,text=True,encoding='utf-8');assert p.returncode==0,p.stderr
  p=subprocess.run([str(java/'java.exe'),'-Xmx128m','-cp',str(classes)+os.pathsep+cp,'net.spudzware.input.TouchJvmHarness'],capture_output=True,text=True,encoding='utf-8');(D/('JVM-INPUT-'+version+'.txt')).write_text(p.stdout+p.stderr);assert p.returncode==0,p.stdout+p.stderr
  assert 'PASS 22 JVM input checks' in p.stdout
  results.append({'minecraft':version,'packagedAsset':asset,'assetSha256':hashlib.sha256(bridge.read_bytes()).hexdigest(),'checksPassed':22,'realMinecraftLaunched':False});print(version,p.stdout.strip(),flush=True)
(D/'JVM_INPUT_TESTS.json').write_text(json.dumps({'passed':66,'families':results,'scope':'Real packaged helpers, real pinned JOML; named disposable Minecraft fixtures, not gameplay'},indent=2))
