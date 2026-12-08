"""Create an isolated exact-1.21.11 host fixture after binary inspection."""
from pathlib import Path
import hashlib,json,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/fml12111'
inspected=json.loads((D/'INSPECTION.json').read_text())['rows']
source=json.loads((D/'QC_SOURCE_PREPARATION.json').read_text())
with zipfile.ZipFile(R/'Output/SPUDZWARE-QUEST-4096-LEGACY-LOADERS-SIGNED.apk') as z:
    runtime=json.loads(z.read('assets/spudzware-runtime.json'))['quest']
approved=[runtime['adapterContract']]+runtime['adapterContracts']
rows=[];artifacts={}
for row in inspected:
    contract=dict(bindingMode='ROOT_SHADED',classes=row['classes'],bindingClasses=row['bindingClasses'])
    assert contract in approved,'A new exact ABI contract requires further review; do not silently add it.'
    asset='runtime/vivecraft/fixture12111/'+Path(row['path']).name
    artifact=dict(name='Source-built QuestCraft-derived Vivecraft1.21.11 '+row['loader'],version='1.21.11-1.3.7',filename=Path(row['path']).name,
                  asset=asset,checksum=row['sha256'],size=row['bytes'],source=source['repository'],sourceRevision=source['revision'],license='LGPL-3.0',
                  provider='DeviceCompat.Mobile + MCOpenXR',adaptation='STRIP_DESKTOP_NATIVE_PAYLOADS_V1')
    rows.append(dict(minecraftVersions=['1.21.11'],artifact=artifact,adapterContract=contract,minimumJava=21,depends={},bootstrap='NATIVE_FML',nativeLoader=row['loader'],platformBootstrap='ARCHITECTURY_STATIC'))
    artifacts[asset]=row['path']
(D/'FIXTURE.json').write_text(json.dumps(dict(components=rows,artifacts=artifacts,contractsUnchanged=True),indent=2))
print('Prepared isolated Forge/NeoForge1.21.11 fixture; production metadata untouched.')
