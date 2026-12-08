"""Compare the dependency compile output, never relax or modify a production ABI pin."""
from pathlib import Path
import hashlib, json, subprocess, zipfile, re

R=Path(__file__).resolve().parents[2];D=R/'Reports/version-rollout4095'
components=json.loads((R/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components']
c=next(x for x in components if '1.21.10' in x['minecraftVersions'] and 'nativeLoader' not in x)
inputs=json.loads((D/'INPUTS.json').read_text());p=Path(inputs['artifacts'][c['artifact']['checksum']])
assert hashlib.sha256(p.read_bytes()).hexdigest()==c['artifact']['checksum']
classes=R/'Build/version-rollout4095/quest-vivecraft-1.21.10/common/build/classes/java/main'
scratch=R/'Build/version-rollout4095/bridge-comparison';scratch.mkdir(exist_ok=True)
asm=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm')
cp=';'.join([str(R/'Build/loader-readiness/method-check')]+[str(next((asm/x/'9.9').rglob('*.jar'))) for x in ['asm','asm-tree']])
java='D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe'
def normalized(path):
    return subprocess.check_output([java,'-Xmx64m','-XX:ActiveProcessorCount=1','-cp',cp,'NormalizeClass',str(path)],text=True).strip()
def methods(path):
    text=subprocess.check_output([java,'-Xmx64m','-XX:ActiveProcessorCount=1','-cp',cp,'MethodHashes',str(path)],text=True)
    return dict(line.rsplit(' ',1) for line in text.splitlines())
def disassembly(path):
    text=subprocess.check_output(['D:/SPUDZWARE/TOOLS/jdk17/bin/javap.exe','-c','-p','-s',str(path)],text=True)
    # Keep symbolic targets, descriptors, constants, exception handlers and opcodes;
    # mask only constant-pool indexes and their resulting whitespace alignment.
    return '\n'.join(' '.join(re.sub(r'#\d+', '#CP', line).split()) for line in text.splitlines())
rows=[]
with zipfile.ZipFile(p) as jar:
    for name,pin in c['adapterContract']['classes'].items():
        data=jar.read(name);assert hashlib.sha256(data).hexdigest()==pin
        old=scratch/Path(name).name;old.write_bytes(data);new=classes/name
        left,right=normalized(old),normalized(new);old_methods,new_methods=methods(old),methods(new)
        rows.append(dict(name=name,publisherSha256=pin,compiledSha256=hashlib.sha256(new.read_bytes()).hexdigest(),
                         publisherNormalizedSha256=left,compiledNormalizedSha256=right,
                         sameClassStructureWithoutDebug=left==right,
                         sameAllExecutableMethodsWithoutDebug=old_methods==new_methods,
                         sameSymbolicInstructionsDescriptorsAndHandlers=disassembly(old)==disassembly(new),
                         changedMethods=[name for name in old_methods.keys()|new_methods.keys() if old_methods.get(name)!=new_methods.get(name)],
                         publisherMethods=old_methods,compiledMethods=new_methods))
record=dict(scope='Common compiled bridge compared to existing publisher 1.21.10 component. Debug metadata excluded only in additional comparison; production raw-hash contracts unchanged.',
            rows=rows,acceptedIntoRuntime=False)
(D/'NATIVE_FML_COMPILED_BRIDGE.json').write_text(json.dumps(record,indent=2));print(json.dumps(record,indent=2))
