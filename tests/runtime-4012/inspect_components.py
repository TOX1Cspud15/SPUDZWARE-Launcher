"""Real pinned mobile Vivecraft/binding/native contract; never a device gameplay test."""
from pathlib import Path
import zipfile,io,json,subprocess,struct,hashlib,sys
root=Path(__file__).resolve().parents[2]
inputs=Path(sys.argv[1]);f=inputs/'vivecraft-1.21.10.jar';findings={};calls=set()
def constant_pool(data):
 count=struct.unpack_from('>H',data,8)[0];items=[None]*count;i=1;p=10
 while i<count:
  tag=data[p];p+=1
  if tag==1:n=struct.unpack_from('>H',data,p)[0];p+=2;items[i]=data[p:p+n].decode('utf-8','replace');p+=n
  elif tag in (7,8,16,19,20):items[i]=(tag,struct.unpack_from('>H',data,p)[0]);p+=2
  elif tag in (9,10,11,12,17,18):items[i]=(tag,*struct.unpack_from('>HH',data,p));p+=4
  elif tag in (3,4):p+=4
  elif tag in (5,6):p+=8;i+=1
  elif tag==15:p+=3
  else:raise ValueError(tag)
  i+=1
 return items
with zipfile.ZipFile(f) as z:
 fabric=json.loads(z.read('fabric.mod.json'));findings.update(vivecraftVersion=fabric['version'],sha256=hashlib.sha256(f.read_bytes()).hexdigest(),requiredJava=fabric['depends']['java'],minecraft=fabric['depends']['minecraft'],license=fabric.get('license'))
 candidates=[x for x in z.namelist() if 'lwjgl-openxr' in x and x.endswith('.jar')]
 selected=None
 for name in candidates:
  candidate=zipfile.ZipFile(io.BytesIO(z.read(name)))
  if 'org/lwjgl/openxr/XR10.class' in candidate.namelist():selected=candidate;findings['bindingJar']=name;break
  candidate.close()
 assert selected
 with selected as j:
  classes=[n for n in j.namelist() if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')];assert len(classes)>100;findings['realEmbeddedOpenxrClasses']=len(classes)
  for n in classes:
   rows=constant_pool(j.read(n))
   for r in rows:
    if isinstance(r,tuple) and r[0] in (10,11) and rows[rows[r[1]][1]]=='org/lwjgl/system/JNI':calls.add(rows[rows[r[2]][1]])
  findings['bindingJarContainsDesktopNatives']=any(n.endswith(('.so','.dll','.dylib')) for n in j.namelist());assert not findings['bindingJarContainsDesktopNatives']
 for suffix in ['DeviceCompat$Mobile.class','VLoader.class']:
  matches=[n for n in z.namelist() if n.endswith(suffix)];assert matches;findings[suffix]=matches
findings['unusedDesktopNativeJarsInUnmodifiedUpstreamArtifact']=[n for n in candidates if 'natives-' in n]
symbols=subprocess.run(['readelf','-Ws',str(inputs/'native-arm64/liblwjgl.so')],capture_output=True,text=True,check=True,timeout=5).stdout
missing=[c for c in calls if 'Java_org_lwjgl_system_JNI_'+c not in symbols];assert calls;findings['genericNativeCalls']=len(calls);findings['missingGenericNativeCalls']=missing;assert not missing
recipe=next(p for p in json.loads((root/'native/shared/src/main/assets/quest-vr-profiles.json').read_text())['profiles'] if p['minecraftVersion']=='1.21.10');assert findings['sha256']==recipe['questVivecraft']['checksum'];assert recipe['launchConfiguration']['openxrExplicitInit'] is False
findings['scope']='Real pinned upstream component and packaged generic JNI contract only. Desktop-native JARs are unused by the selected Android/OpenXR provider. No Minecraft/VR execution.'
(root/'tests/runtime-4012/real-vivecraft-contract.json').write_text(json.dumps(findings,indent=2));print(json.dumps(findings,indent=2))
