"""Inspect genuine FML outputs before creating any launcher runtime component."""
from pathlib import Path
import hashlib, io, json, subprocess, tomllib, zipfile

R=Path(__file__).resolve().parents[2];D=R/'Reports/fml12111'
S=Path(json.loads((D/'QC_SOURCE_PREPARATION.json').read_text())['sourcePath'])
components=json.loads((R/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components']
prior=next(x for x in components if x['minecraftVersions']==['1.21.11'] and 'nativeLoader' not in x)
inputs=json.loads((R/'Reports/version-rollout4095/INPUTS.json').read_text())
published=Path(inputs['artifacts'][prior['artifact']['checksum']])
def sha(b):return hashlib.sha256(b).hexdigest()
assert sha(published.read_bytes())==prior['artifact']['checksum']
cpbase=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm')
cp=';'.join(str(next((cpbase/n/'9.9').rglob('*.jar'))) for n in ['asm','asm-tree'])
tools=R/'Build/fml12111/inspection';tools.mkdir(exist_ok=True)
jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
subprocess.run([str(jdk/'javac.exe'),'-J-Xmx128m','-cp',cp,'-d',str(tools),str(R/'scripts/legacy-fml4096/InspectPlatformCalls.java'),str(R/'scripts/version-rollout4095/CompareBindings.java')],check=True)
rows=[]
with zipfile.ZipFile(published) as z:
    binding=next(n for n in z.namelist() if n.endswith('.jar') and 'openxr' in n and 'natives-' not in n)
for loader in ['forge','neoforge']:
    p=S/f'build/libs/vivecraft-1.21.11-1.3.7-{loader}.jar'
    with zipfile.ZipFile(p) as z:
        assert z.testzip() is None and len(z.namelist())==len(set(z.namelist()))
        metadata=tomllib.loads(z.read('META-INF/'+('mods.toml' if loader=='forge' else 'neoforge.mods.toml')).decode())
        dependencies=metadata['dependencies']['vivecraft']
        assert next(x for x in dependencies if x['modId']=='minecraft')['versionRange']=='[1.21.11]'
        classes={n:sha(z.read(n)) for n in prior['adapterContract']['classes']}
        bindings={n:sha(z.read(n)) for n in z.namelist() if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')}
        native=lambda n:n.lower().endswith(('.dll','.so','.dylib','.jnilib','.exe'))
        nested=[]
        for n in z.namelist():
            if n.endswith('.jar'):
                with zipfile.ZipFile(io.BytesIO(z.read(n))) as child:
                    assert child.testzip() is None
                    nested.append(dict(path=n,sha256=sha(z.read(n)),nativePayloads=[x for x in child.namelist() if native(x)]))
        activation=json.loads(z.read('META-INF/jarjar/metadata.json'))
        for child in nested:assert not child['nativePayloads'],child
        for child in activation['jars']:assert child['path'] in z.namelist()
        row=dict(loader=loader,path=str(p),sha256=sha(p.read_bytes()),bytes=p.stat().st_size,metadata=metadata,
                 classes=classes,bindingClasses=bindings,bridgeMatchesExisting=classes==prior['adapterContract']['classes'],
                 nativePayloads=[n for n in z.namelist() if native(n)],nested=nested,activation=activation)
    for tool,args in [('CompareBindings',[str(published),binding,str(p)]),('InspectPlatformCalls',[str(S/'common/build/classes/java/main'),str(p),loader])]:
        result=subprocess.check_output([str(jdk/'java.exe'),'-Xmx96m','-XX:ActiveProcessorCount=1','-cp',str(tools)+';'+cp,tool,*args],text=True)
        (D/f'{tool}-{loader}.txt').write_text(result);print(loader,tool,result,flush=True)
        if tool=='CompareBindings':assert 'sameNames=true' in result and f'normalizedEqual={len(bindings)}' in result
    assert row['bridgeMatchesExisting'],'Different Android bridge requires explicit source/ABI analysis'
    rows.append(row)
(D/'INSPECTION.json').write_text(json.dumps(dict(scope='Host binary/static checks only; no Android/game execution or physical VR verification',rows=rows),indent=2))
print('Inspected both native FML modules; no production assets changed.')
