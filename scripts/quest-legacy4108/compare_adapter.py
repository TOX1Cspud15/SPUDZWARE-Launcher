from pathlib import Path
import json,zipfile,subprocess,hashlib,difflib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';components=json.loads((root/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components'];baseline=next(x for x in components if x.get('nativeLoader')=='forge' and '1.21.10' in x['minecraftVersions']);old=root/'native/quest/src/main/assets'/baseline['artifact']['asset']
results=json.loads(sorted(dest.glob('NATIVE_RESULTS-*.json'))[-1].read_text());row=next(x for x in results if x['minecraft']=='1.21.1');new=Path(next(x for x in row['jars'] if x.endswith('-forge.jar')))
javap='D:/SPUDZWARE/TOOLS/jdk21/bin/javap.exe';name='org.vivecraft.client_vr.provider.openxr.DeviceCompat$Mobile'
def dump(jar):return subprocess.check_output([javap,'-c','-p','-s','-classpath',str(jar),name],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
a=dump(old);b=dump(new);diff=''.join(difflib.unified_diff(a.splitlines(True),b.splitlines(True),fromfile='reviewed1.21.10-Mobile',tofile='source-built1.21.1-Mobile'));(dest/'DEVICE_COMPAT_MOBILE_1.21.1.diff').write_text(diff)
with zipfile.ZipFile(old) as x,zipfile.ZipFile(new) as y:
    names={n for n in x.namelist() if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')};other={n for n in y.namelist() if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')};assert names==other;assert all(x.read(n)==y.read(n) for n in names)
record={'baselineArtifact':str(old),'candidateArtifact':str(new),'all829OpenxrBindingsByteIdentical':len(names)==829,'adapterBytecodeDiff':str(dest/'DEVICE_COMPAT_MOBILE_1.21.1.diff'),'diffBytes':len(diff),'headsetTested':False};(dest/'NATIVE_1.21.1_ABI_COMPARISON.json').write_text(json.dumps(record,indent=2));print(json.dumps(record,indent=2));print(diff[:10000])
