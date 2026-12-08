#!/usr/bin/env python3
"""Inspect the exact4036 APK. This does not install or test a headset."""
from pathlib import Path
import argparse, hashlib, json, os, re, subprocess, tempfile, zipfile

p=argparse.ArgumentParser()
p.add_argument('--apk',type=Path,required=True)
p.add_argument('--sdk',type=Path,required=True)
p.add_argument('--output',type=Path,required=True)
p.add_argument('--unsigned-inspection',action='store_true')
a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
bt=a.sdk/'build-tools/35.0.0'
llvm=a.sdk/'ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf'
def run(name,args,expected=0):
    result=subprocess.run([str(x) for x in args],text=True,capture_output=True)
    (a.output/name).write_text(result.stdout+result.stderr)
    assert result.returncode==expected,(name,result.returncode,result.stderr)
    return result.stdout+result.stderr
sig=run('signature.txt',[bt/'apksigner','verify','--verbose','--print-certs',a.apk],1 if a.unsigned_inspection else 0)
if not a.unsigned_inspection:
    assert 'fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0' in sig
badge=run('badging.txt',[bt/'aapt2','dump','badging',a.apk])
assert "package: name='net.spudzware.launcher.quest' versionCode='4036' versionName='0.7.0-quest-session-dev36'" in badge
manifest=run('manifest.txt',[bt/'aapt2','dump','xmltree','--file','AndroidManifest.xml',a.apk])
assert 'android:testOnly' not in manifest and 'org.khronos.openxr' in manifest
run('zip-alignment.txt',[bt/'zipalign','-c','-P','16','-v','4',a.apk])
rows=[]
with zipfile.ZipFile(a.apk) as archive,tempfile.TemporaryDirectory() as temporary:
    assert archive.testzip() is None
    assert {'AndroidManifest.xml','resources.arsc','classes.dex'}.issubset(archive.namelist())
    for name in archive.namelist():
        if not(name.startswith('lib/') and name.endswith('.so')):continue
        assert name.startswith('lib/arm64-v8a/')
        data=archive.read(name);file=Path(temporary)/Path(name).name;file.write_bytes(data)
        text=subprocess.check_output([str(llvm),'-h','-l','-n','-d',str(file)],text=True)
        assert 'AArch64' in text and 'ELF64' in text
        build=re.search(r'Build ID: (\w+)',text)
        aligns=[int(line.split()[-1],16) for line in text.splitlines() if line.strip().startswith('LOAD ')]
        assert aligns and all(x>=4096 for x in aligns)
        rows.append({'name':file.name,'sha256':hashlib.sha256(data).hexdigest(),'buildId':build.group(1) if build else None,'needed':re.findall(r'Shared library: \[(.*?)\]',text),'loadAlignments':aligns})
    asset_count=sum(name.startswith('assets/') for name in archive.namelist())
public={'libc.so','libm.so','libdl.so','liblog.so','libandroid.so','libEGL.so','libGLESv1_CM.so','libGLESv2.so','libGLESv3.so','libOpenSLES.so','libz.so','libvulkan.so','libaaudio.so','libjnigraphics.so','libmediandk.so','libstdc++.so'}
packaged={x['name'] for x in rows}
assert {'libspudzware_openxr.so','libspudzware_quest.so','libvloader.so','libpojavexec.so','libopenxr_loader.so','libmobileglues.so'}.issubset(packaged)
assert not {x['name']:set(x['needed'])-public-packaged for x in rows if set(x['needed'])-public-packaged}
(a.output/'native-libraries.json').write_text(json.dumps(rows,indent=2))
report={'apk':a.apk.name,'sha256':hashlib.file_digest(a.apk.open('rb'),'sha256').hexdigest(),'bytes':a.apk.stat().st_size,'versionCode':4036,'package':'net.spudzware.launcher.quest','signature':'UNSIGNED INSPECTION ONLY' if a.unsigned_inspection else 'ORIGINAL CERTIFICATE VERIFIED','abi':'arm64-v8a only','zipIntegrity':'PASS','zipAlignment':'PASS','nativeDependencyClosure':'PASS','assets':asset_count,'nativeLibraries':len(rows),'headsetTested':False,'physicalVisibility':'UNVERIFIED'}
(a.output/'APK-VALIDATION.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
