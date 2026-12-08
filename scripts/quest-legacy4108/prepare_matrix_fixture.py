"""Combine only checked candidates with preserved original metadata, before APK promotion."""
from pathlib import Path
import json,zipfile,hashlib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';prepared=json.loads((dest/'PREPARED_COMPONENTS.json').read_text());forwarders=json.loads((dest/'PLATFORM_FORWARDER_CHECKS.json').read_text());assert len(forwarders)==sum(x['loader']!='fabric' for x in prepared['components'])
base=root/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk'
with base.open('rb') as stream:assert hashlib.file_digest(stream,'sha256').hexdigest()=='78242e9228c27cdf1755f314616393d6976c3e535c3f08d6e2e43ce2c5cac81c'
with zipfile.ZipFile(base) as apk:
    manifest=json.loads(apk.read('assets/spudzware-runtime.json'));catalog=json.loads(apk.read('assets/quest-vivecraft-components.json'));profiles=json.loads(apk.read('assets/quest-vr-profiles.json'))
contracts=manifest['quest'].setdefault('adapterContracts',[]);assets={}
for row in prepared['components']:
    component=row['component'];contract=component['adapterContract']
    if contract!=manifest['quest']['adapterContract'] and contract not in contracts:contracts.append(contract)
    catalog['components'].insert(0,component);assets[component['artifact']['asset']]=row['preparedJar']
catalog['revision']='quest4108-ten-version-source-components'
fixture={'schemaVersion':1,'scope':'Isolated host recipe/archive fixture only. No hardware approval.','runtimeManifest':manifest,'componentCatalog':catalog,'profiles':profiles,'artifacts':assets,'pairs':json.loads((dest/'LOADER_INPUTS.json').read_text())['pairs']}
(dest/'MATRIX_FIXTURE.json').write_text(json.dumps(fixture,separators=(',',':')))
print('Fixture components:',len(prepared['components']),'explicit ABI contracts:',len(contracts),'component JSON bytes',len(json.dumps(catalog,separators=(',',':')).encode()))
