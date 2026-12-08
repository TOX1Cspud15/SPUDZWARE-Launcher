"""Add only batch-resolved Fabric recipes to the Quest app overlay; preserve all existing profiles."""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[2];D=R/'Reports/compatibility-release4091'
source=json.loads((R/'native/shared/src/main/assets/quest-vr-profiles.json').read_text())
resolved=json.loads((D/'RESOLVED_FABRIC_PROFILES.json').read_text())['profiles']
keys={(p['minecraftVersion'],p['loaderType']) for p in source['profiles']};added=[]
for recipe in resolved:
    key=(recipe['minecraftVersion'],recipe['loaderType'])
    if key in keys:continue
    p=json.loads(json.dumps(recipe));selection=p.get('vivecraftSelection')
    if selection:
        selection['policy']='REVIEWED_PIN_4091'
        selection['reason']='Selected the reviewed Android OpenXR artifact whose checksum, adapter contract and declared Minecraft/Java/loader requirements passed the4091 batch audit. Physical gameplay remains unverified for this exact combination.'
    assert p['status']=='EXPERIMENTAL' and not p['validation']['headsetPassed']
    source['profiles'].append(p);keys.add(key);added.append(p['minecraftVersion'])
source['revision']=source['revision']+'-quest4091-batch-pins'
text=json.dumps(source,indent=2)
assert len(text.encode())<1024*1024
assert 'Unrecorded publisher' not in text and 'C:\\' not in text
target=R/'native/quest/src/main/assets/quest-vr-profiles.json';target.write_text(text)
(D/'CATALOG_OVERLAY.json').write_text(json.dumps({'source':'Quest app asset overlay only; shared/phone catalog unchanged','profiles':len(source['profiles']),'addedFabricVersions':added,'rawHardwareStatuses':'All original/raw profiles remain experimental. Only exact confirmed combinations are annotated from the separate acceptance catalog at presentation/admission time.','bytes':target.stat().st_size},indent=2))
print(json.dumps({'addedFabricRecipes':len(added),'totalProfiles':len(source['profiles']),'bytes':target.stat().st_size,'versions':added},indent=2))
