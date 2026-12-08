"""Create host-test metadata only; production assets and delivered APKs stay untouched."""
from pathlib import Path
import hashlib,json,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/legacy-fml4096';D.mkdir(exist_ok=True)
prior=R/'Reports/version-rollout4095'
rows=json.loads((prior/'NATIVE_FML_PACKAGES.json').read_text())['rows']
existing=json.loads((R/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components']
old=next(c for c in existing if '1.21.10' in c['minecraftVersions'] and 'nativeLoader' not in c)
components=[];artifacts={};contract=None
for row in rows:
    loader=row['loader'];p=Path(row['path']);assert hashlib.sha256(p.read_bytes()).hexdigest()==row['sha256']
    comparison=(prior/f'ROOT_BINDINGS_{loader}.txt').read_text()
    assert 'sameNames=true' in comparison and 'normalizedEqual=829' in comparison
    with zipfile.ZipFile(p) as jar:
        classes={n:hashlib.sha256(jar.read(n)).hexdigest() for n in old['adapterContract']['classes']}
        assert classes==old['adapterContract']['classes']
        bindings={n:hashlib.sha256(jar.read(n)).hexdigest() for n in jar.namelist() if n.startswith('org/lwjgl/openxr/') and n.endswith('.class')}
        assert len(bindings)==829
    current=dict(bindingMode='ROOT_SHADED',classes=classes,bindingClasses=bindings)
    if contract is not None:assert contract==current
    contract=current
    asset=f'runtime/vivecraft/fixture-legacy-fml/vivecraft-{loader}.jar'
    artifact=dict(name='Host-only QuestCraft older native FML fixture',version='1.21.10-1.3.4',filename=p.name,
        asset=asset,checksum=row['sha256'],size=p.stat().st_size,source='https://github.com/QuestCraftPlusPlus/VivecraftMod',
        sourceRevision='0747838801a9083daae41227b9208915d6c3c3c0',license='LGPL-3.0',
        provider='DeviceCompat.Mobile + MCOpenXR',adaptation='STRIP_DESKTOP_NATIVE_PAYLOADS_V1')
    components.append(dict(minecraftVersions=['1.21.9','1.21.10'] if loader=='forge' else ['1.21.10'],
        artifact=artifact,adapterContract=current,minimumJava=21,depends={},bootstrap='NATIVE_FML',nativeLoader=loader))
    artifacts[asset]=str(p)
fixture=dict(schemaVersion=1,scope='Host-only isolated fixture. No production ABI approval, asset changes or device execution.',
    components=components,contract=contract,artifacts=artifacts,
    cases=[dict(minecraftVersion=mc,loader=loader) for mc,loader in [('1.21.10','forge'),('1.21.9','forge'),('1.21.10','neoforge')]])
(D/'FIXTURE.json').write_text(json.dumps(fixture,indent=2))
print('Prepared 2 genuine FML artifacts / 3 exact game-loader cases as an isolated fixture; production metadata unchanged.')
