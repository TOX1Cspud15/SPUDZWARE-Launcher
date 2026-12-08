"""Inspect real remapped dependency jars; produce no installable/admitted component."""
from pathlib import Path
import hashlib, io, json, tomllib, zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/version-rollout4095'
runtime=json.loads((R/'native/shared/src/main/assets/spudzware-runtime.json').read_text())['quest']
contracts=[runtime['adapterContract']]+runtime['adapterContracts']
components=json.loads((R/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components']
old=next(x for x in components if '1.21.10' in x['minecraftVersions'] and 'nativeLoader' not in x)
artifact=Path(json.loads((D/'INPUTS.json').read_text())['artifacts'][old['artifact']['checksum']])
native=lambda n:n.lower().endswith(('.dll','.dylib','.so','.exe','.jnilib'))
with zipfile.ZipFile(artifact) as original:
    xr=next(n for n in original.namelist() if n.endswith('.jar') and 'openxr' in n and 'natives-' not in n)
    with zipfile.ZipFile(io.BytesIO(original.read(xr))) as binding:
        original_bindings={n:hashlib.sha256(binding.read(n)).hexdigest() for n in binding.namelist() if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')}
rows=[]
for loader in ['forge','neoforge']:
    path=R/f'Build/version-rollout4095/quest-vivecraft-1.21.10/build/libs/vivecraft-1.21.10-1.3.4-{loader}.jar'
    with zipfile.ZipFile(path) as jar:
        assert jar.testzip() is None
        names=jar.namelist();metadata_name='META-INF/'+('mods.toml' if loader=='forge' else 'neoforge.mods.toml')
        metadata=tomllib.loads(jar.read(metadata_name).decode())
        classes={n:hashlib.sha256(jar.read(n)).hexdigest() for n in old['adapterContract']['classes']}
        bindings={n:hashlib.sha256(jar.read(n)).hexdigest() for n in names if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')}
        nested=[]
        for n in names:
            if n.endswith('.jar'):
                with zipfile.ZipFile(io.BytesIO(jar.read(n))) as z:
                    nested.append(dict(path=n,nativePayloads=[x for x in z.namelist() if native(x)],crcValid=z.testzip() is None))
        activation=json.loads(jar.read('META-INF/jarjar/metadata.json')) if 'META-INF/jarjar/metadata.json' in names else None
        services={n:jar.read(n).decode() for n in names if n.startswith('META-INF/services/org.vivecraft.')}
        rows.append(dict(loader=loader,path=str(path),bytes=path.stat().st_size,sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
            modMetadata=metadata,services=services,rootAndroidBridgeClasses=classes,
            bridgeClassesMatchExistingContracts=[i for i,c in enumerate(contracts) if c['classes']==classes],
            rootOpenxrClassCount=len(bindings),rootBindingsEqualPublishedAndroidBinding=bindings==original_bindings,
            nativePayloads=[n for n in names if native(n)],nestedJars=nested,jarJarMetadata=activation,
            approvedCompleteRootContractIndexes=[i for i,c in enumerate(contracts) if c.get('bindingMode')=='ROOT_SHADED' and c['classes']==classes and c['bindingClasses']==bindings],
            acceptedIntoRuntime=False))
record=dict(sourceRevision='0747838801a9083daae41227b9208915d6c3c3c0',scope='Real upstream Forge/NeoForge remapped packaging only. No Android processor, game or headset execution.',rows=rows)
(D/'NATIVE_FML_PACKAGES.json').write_text(json.dumps(record,indent=2))
print(json.dumps([{k:r[k] for k in ['loader','bytes','bridgeClassesMatchExistingContracts','rootOpenxrClassCount','rootBindingsEqualPublishedAndroidBinding','nativePayloads','approvedCompleteRootContractIndexes']} for r in rows],indent=2))
