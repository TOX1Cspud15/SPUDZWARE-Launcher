"""Recompile the included Android callback adapter and generated JNI dispatcher."""
import argparse, hashlib, json, subprocess, tempfile, zipfile
from pathlib import Path

p=argparse.ArgumentParser();p.add_argument('--javac',required=True);p.add_argument('--jspecify',required=True);args=p.parse_args()
root=Path(__file__).resolve().parents[1];assets=root/'native/shared/src/main/assets';jar=assets/'runtime/lwjgl34/android-lwjgl34.jar';sources=root/'native/shared/src/runtime34/java/org/lwjgl/system'
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run([args.javac,'--release','17','-classpath',str(jar)+':'+args.jspecify,'-d',tmp,str(sources/'JNI.java'),str(sources/'Callback.java')],check=True)
    with zipfile.ZipFile(jar) as z:entries={n:z.read(n) for n in z.namelist()}
    for c in Path(tmp).rglob('*.class'):entries[str(c.relative_to(tmp))]=c.read_bytes()
    part=jar.with_suffix('.partial')
    with zipfile.ZipFile(part,'w',compression=zipfile.ZIP_DEFLATED) as z:
        for name,data in sorted(entries.items()):
            info=zipfile.ZipInfo(name,(1980,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,data)
    part.replace(jar)
manifest=assets/'spudzware-runtime.json';data=json.loads(manifest.read_text());generation=data['nativeGenerations']['ANDROID_LWJGL34'];generation['javaAssets'][0].update(checksum=hashlib.sha256(jar.read_bytes()).hexdigest(),size=jar.stat().st_size)
generation['callbackAdaptation']='3.4.1 Android libffi callback bridge with 3.4.3 interface/Lookup constructor compatibility'
generation.pop('bundleSha256',None);generation['bundleSha256']=hashlib.sha256(json.dumps(generation,sort_keys=True,separators=(',',':')).encode()).hexdigest();manifest.write_text(json.dumps(data,indent=2)+'\n')
print('Compiled Android callback/JNI adapters and updated artifact pins')
