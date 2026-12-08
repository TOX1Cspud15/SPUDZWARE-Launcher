"""Approved updater-only upgrade. No website, bridge, account or Minecraft writes."""
from pathlib import Path
import argparse,hashlib,http.client,json,os,shutil,subprocess,tempfile,time,zipfile
CONTAINER='spudzware-windows-updater'
IMAGE='sha256:ed7aef5659401031bf96464a2c729641fa28f0716cdb85e0f97a8385f9e71f70'
BASE=Path('/home/spudz/spudzware-windows-updater/program')
DATA=Path('/home/spudz/Desktop/SPUDZWAREdata/windows-updater')
EXPECTED={'serverpc/updater/windows-service.mjs':'4d27167a872f2468014b61b449fd073dc77e9df853a0c9151762ade432eb2684','serverpc/updater/update-center.mjs':'fad73099cb0df0af292922a9d090696724d1875006cde29e05a1e5cbc97c857b'}
ADDED={'serverpc/updater/chunked-artifacts.mjs','apk-updates.json'}
TARGETS=set(EXPECTED)|ADDED
def digest(data):return hashlib.sha256(data).hexdigest()
def command(args):return subprocess.check_output(args,text=True,timeout=40)
def container_facts():
    rows=json.loads(command(['docker','inspect',CONTAINER,'spudzware-website-backend','spudzware-serverpc-bridge']))
    return {r['Name'].lstrip('/'):{'id':r['Id'],'image':r['Image'],'started':r['State']['StartedAt'],'mounts':sorted(r['Mounts'],key=lambda mount:(mount['Destination'],mount['Source'])),'network':r['HostConfig']['NetworkMode'],'restart':r['HostConfig']['RestartPolicy']['Name']} for r in rows}
def get(platform,current='0.0.0'):
    c=http.client.HTTPConnection('127.0.0.1',3310,timeout=8)
    try:c.request('GET','/api/launcher/update/check?platform='+platform+'&channel=stable&currentVersion='+current);r=c.getresponse();return r.status,json.loads(r.read(256000))
    finally:c.close()
def atomic(target,data):
    if target.is_symlink() or not target.resolve().is_relative_to(BASE.resolve()):raise RuntimeError('Unexpected updater target path')
    fd,name=tempfile.mkstemp(prefix='.apk-stage-',dir=target.parent)
    try:
        with os.fdopen(fd,'wb') as f:f.write(data);f.flush();os.fsync(f.fileno())
        os.chmod(name,0o644);os.replace(name,target)
    finally:
        if Path(name).exists():Path(name).unlink()
def package(source):
    with zipfile.ZipFile(source) as z:
        if len(z.namelist())!=len(TARGETS)+1 or set(z.namelist())!=TARGETS|{'MANIFEST.json'}:raise RuntimeError('Unexpected updater package paths')
        if any(i.file_size>200000 for i in z.infolist()):raise RuntimeError('Updater package exceeds its source limit')
        manifest=json.loads(z.read('MANIFEST.json'));content={name:z.read(name) for name in TARGETS}
        if manifest.get('schema')!=1 or manifest.get('previous')!=EXPECTED:raise RuntimeError('Package does not target the inspected live updater')
        if manifest.get('files')!={name:digest(data) for name,data in content.items()}:raise RuntimeError('Updater package hash mismatch')
        if json.loads(content['apk-updates.json'])!={'schema':1,'enabled':True}:raise RuntimeError('Unexpected APK configuration')
        return content
def main():
    parser=argparse.ArgumentParser();parser.add_argument('zip');parser.add_argument('--apply',action='store_true');args=parser.parse_args()
    payload=package(args.zip)
    if os.geteuid()!=0:raise RuntimeError('Run with sudo; publisher secret contents are never read or printed')
    facts=container_facts();updater=facts[CONTAINER]
    if updater['image']!=IMAGE or updater['network']!='host' or updater['restart']!='unless-stopped':raise RuntimeError('The live updater changed since inspection. Stop and inspect it read-only first.')
    mounted={m['Destination']:(m['Source'],m['RW']) for m in updater['mounts']}
    if mounted.get('/app/spudzware-updater')!=(str(BASE),False) or mounted.get('/app/updater-data')!=(str(DATA),True):raise RuntimeError('Unexpected updater mounts')
    if BASE.is_symlink() or DATA.is_symlink() or not BASE.is_dir() or not DATA.is_dir():raise RuntimeError('Unexpected updater directories')
    registry=DATA/'launcher-releases.json';registry_before=registry.read_bytes();windows_before=get('windows-x86_64','0.0.0')
    if windows_before[0]!=200:raise RuntimeError('Windows updater is not healthy before this change')
    already=all((BASE/name).is_file() and digest((BASE/name).read_bytes())==digest(value) for name,value in payload.items())
    if already:
        if all(get(p)[0]==200 for p in ('android','quest-arm64')):print('Already applied; both APK checks respond. No restart or release changes.');return
        raise RuntimeError('Package files exist but APK checks fail; inspect before retrying')
    for name,expected in EXPECTED.items():
        target=BASE/name
        if target.is_symlink() or digest(target.read_bytes())!=expected:raise RuntimeError('Inspected updater source no longer matches: '+name)
    if any((BASE/name).exists() for name in ADDED):raise RuntimeError('New updater files already exist; do not overwrite unknown work')
    if shutil.disk_usage(BASE).free<1024**3:raise RuntimeError('At least 1 GiB of free server storage is required')
    print('Verified inspected updater image, mounts, source hashes and healthy Windows check.')
    if not args.apply:print('CHECK ONLY. No files, containers or releases changed. Add --apply only after separate approval.');return
    stamp=time.strftime('%Y%m%dT%H%M%SZ',time.gmtime())+'-'+str(os.getpid());backup=BASE.parent/('before-apk-updates-'+stamp);backup.mkdir(mode=0o700)
    for name in EXPECTED:
        target=backup/name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(BASE/name,target)
        if digest(target.read_bytes())!=EXPECTED[name]:raise RuntimeError('Backup verification failed')
    (backup/'launcher-releases.before.json').write_bytes(registry_before);os.chmod(backup/'launcher-releases.before.json',0o600)
    (backup/'container-facts.json').write_text(json.dumps(facts,indent=2))
    modified=[]
    try:
        # The existing process retains its loaded JS until the single updater restart.
        for name,content in payload.items():atomic(BASE/name,content);modified.append(name)
        for name in TARGETS:
            if name.endswith('.mjs'):command(['docker','exec',CONTAINER,'node','--check','/app/spudzware-updater/'+name])
        command(['docker','restart',CONTAINER])
        deadline=time.monotonic()+30
        while True:
            try:
                if all(get(p)[0]==200 for p in ('windows-x86_64','android','quest-arm64')):break
            except (OSError,ValueError):pass
            if time.monotonic()>deadline:raise RuntimeError('APK updater did not become healthy')
            time.sleep(1)
        if registry.read_bytes()!=registry_before or get('windows-x86_64','0.0.0')!=windows_before:raise RuntimeError('Release registry changed during deployment; preserved data needs review')
        after=container_facts()
        for name in facts:
            if name!=CONTAINER and after[name]!=facts[name]:raise RuntimeError('An existing service changed concurrently; review deployment evidence')
        result={'status':'READY','apkChecks':{'android':200,'quest-arm64':200},'windowsReleasePreserved':True,'registrySha256':digest(registry_before),'backup':str(backup),'restartedOnly':CONTAINER,'uploaded':False,'published':False}
        (backup/'RESULT.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
    except Exception:
        for name in modified:
            if name in EXPECTED:atomic(BASE/name,(backup/name).read_bytes())
            else:(BASE/name).unlink(missing_ok=True)
        command(['docker','restart',CONTAINER])
        print('Updater source rolled back from the verified backup. Release data was not overwritten; website, bridge and Minecraft were not restarted.')
        raise
if __name__=='__main__':main()
