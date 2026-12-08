"""Read-only rollback evidence: container identity/start times and unordered mounts."""
from pathlib import Path
import hashlib,importlib.util,json,http.client
script=Path(__file__).with_name('prepare_apk_updates.py')
spec=importlib.util.spec_from_file_location('deployment',script);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
backups=sorted(m.BASE.parent.glob('before-apk-updates-20261106T*-*'),key=lambda p:p.stat().st_mtime)
if not backups:raise RuntimeError('Expected updater backup not found')
backup=backups[-1];before=json.loads((backup/'container-facts.json').read_text());after=m.container_facts()
def normalized(facts):return {**facts,'mounts':sorted(facts['mounts'],key=lambda item:(item['Destination'],item['Source']))}
comparison={}
for name,old in before.items():
    new=after[name]
    comparison[name]={'rawDifferentFields':[key for key in old if old[key]!=new.get(key)],'sameIdentity':old['id']==new['id'],'sameImage':old['image']==new['image'],'sameStartedAt':old['started']==new['started'],'sameAfterMountOrderNormalization':normalized(old)==normalized(new)}
def status(platform):
    connection=http.client.HTTPConnection('127.0.0.1',3310,timeout=8)
    try:
        connection.request('GET','/api/launcher/update/check?platform='+platform+'&channel=stable&currentVersion=0.0.0');reply=connection.getresponse();reply.read(256000);return reply.status
    finally:connection.close()
result={'scope':'Read-only deployment backup/source/container facts; no token or account data inspected','backup':str(backup),'containers':comparison,'restoredUpdaterSource':{name:m.digest((m.BASE/name).read_bytes())==expected for name,expected in m.EXPECTED.items()},'apkFlagAbsent':not(m.BASE/'apk-updates.json').exists(),'registryPreserved':m.digest((m.DATA/'launcher-releases.json').read_bytes())==m.digest((backup/'launcher-releases.before.json').read_bytes()),'publicLoopback':{platform:status(platform) for platform in ('windows-x86_64','android','quest-arm64')}}
print(json.dumps(result,indent=2))
