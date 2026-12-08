"""Guarded Windows updater deployment. Preview by default. Never restarts existing services.

--apply requires separate human approval for the described live changes.
"""
import argparse
import datetime
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import stat
import subprocess
import tempfile
import time
import zipfile

EXPECTED_IMAGE = 'sha256:ed7aef5659401031bf96464a2c729641fa28f0716cdb85e0f97a8385f9e71f70'
CONTAINER = 'spudzware-windows-updater'
ROOT = Path('/home/spudz/spudzware-windows-updater')
DATA = Path('/home/spudz/Desktop/SPUDZWAREdata/windows-updater')
CONFIG = Path('/etc/cloudflared/config.yml')
RULE_PATH = '^/api/launcher/update(/.*)?$'
FILES = {
    'serverpc/updater/windows-service.mjs', 'serverpc/updater/update-center.mjs',
    'serverpc/updater/release-policy.mjs', 'scripts/prepare_launcher_release.mjs',
    'src-tauri/tauri.conf.json',
}


def run(args):
    result = subprocess.run(args, capture_output=True, text=True, timeout=30)
    if result.returncode:
        raise RuntimeError('Command failed: ' + ' '.join(args[:3]) + '; no credentials/output echoed')
    return result.stdout


def inspect(name):
    return json.loads(run(['docker', 'inspect', name]))[0]


def config_candidate(original):
    text = original.decode('utf-8')
    if '/api/launcher/update' in text:
        raise RuntimeError('An updater route already exists. Inspect before changing it.')
    markers = list(re.finditer(r'(?m)^ingress:[ \t]*(?:#[^\r\n]*)?\r?$', text))
    if len(markers) != 1:
        raise RuntimeError('Unexpected ingress configuration; refusing change.')
    position = text.find('\n', markers[0].end())
    if position < 0:
        raise RuntimeError('Missing ingress list.')
    newline = '\r\n' if b'\r\n' in original else '\n'
    rule = newline.join(('  - hostname: api.spudzware.net', '    path: ' + RULE_PATH,
                         '    service: http://127.0.0.1:3310', ''))
    return (text[:position+1] + rule + text[position+1:]).encode('utf-8')


def validate_routes(binary, original, candidate):
    def query(file, args):
        return run([binary, '--config', str(file), 'tunnel', 'ingress', *args])
    query(original, ['validate'])
    query(candidate, ['validate'])
    for suffix in ('latest', 'check', 'admin/status', 'admin/artifacts/setup.exe', 'files/setup.exe'):
        reply = query(candidate, ['rule', 'https://api.spudzware.net/api/launcher/update/' + suffix])
        if not re.search(r'Matched rule #0\b', reply) or 'http://127.0.0.1:3310' not in reply:
            raise RuntimeError('Updater URL did not select the isolated loopback service.')
    for url in ('https://api.spudzware.net/api/auth/health', 'https://api.spudzware.net/api/servers',
                'https://api.spudzware.net/api/launcher/local-host/tunnel',
                'https://api.spudzware.net/api/launcher/local-host/servers',
                'https://api.spudzware.net/api/launcher/updater-unrelated',
                'https://backend.spudzware.net/api/launcher/update/latest',
                'https://unmatched-route-check.invalid/'):
        before = query(original, ['rule', url])
        after = query(candidate, ['rule', url])
        b = re.search(r'Matched rule #(\d+)\b([\s\S]*)', before)
        a = re.search(r'Matched rule #(\d+)\b([\s\S]*)', after)
        if not b or not a or int(a[1]) != int(b[1]) + 1 or a[2] != b[2]:
            raise RuntimeError('An unrelated rule changed. Refusing activation.')


def verify_bundle(bundle):
    with zipfile.ZipFile(bundle) as archive:
        names = archive.namelist()
        if set(names) != FILES | {'DEPLOYMENT_MANIFEST.json'} or len(names) != len(set(names)):
            raise RuntimeError('Unexpected deployment bundle entries.')
        manifest = json.loads(archive.read('DEPLOYMENT_MANIFEST.json'))
        if set(manifest['files']) != FILES:
            raise RuntimeError('Unexpected manifest entries.')
        content = {}
        for name in FILES:
            info = archive.getinfo(name)
            if info.file_size > 1024*1024 or stat.S_ISLNK(info.external_attr >> 16):
                raise RuntimeError('Oversized or linked source entry.')
            data = archive.read(name)
            if hashlib.sha256(data).hexdigest() != manifest['files'][name]:
                raise RuntimeError('Source bundle checksum mismatch.')
            content[name] = data
        return content


def http_status(port, path):
    connection = http.client.HTTPConnection('127.0.0.1', port, timeout=5)
    try:
        connection.request('GET', path)
        response = connection.getresponse()
        data = response.read(16384)
        return response.status, data
    finally:
        connection.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('bundle', type=Path)
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    if not hasattr(os, 'geteuid') or os.geteuid() != 0:
        raise RuntimeError('Run with sudo on SpudzServer; preview is the default.')
    if ROOT.exists() or DATA.exists():
        raise RuntimeError('Deployment/data path already exists. Preserve it and inspect before proceeding.')
    if CONFIG.is_symlink() or not CONFIG.is_file():
        raise RuntimeError('Expected a regular Cloudflare configuration file.')
    metadata = CONFIG.stat()
    original = CONFIG.read_bytes()
    updated = config_candidate(original)
    binary = shutil.which('cloudflared')
    if not binary:
        raise RuntimeError('Installed cloudflared executable is missing.')
    content = verify_bundle(args.bundle)
    website = inspect('spudzware-website-backend')
    bridge = inspect('spudzware-serverpc-bridge')
    if website['Image'] != EXPECTED_IMAGE or not website['State']['Running'] or not bridge['State']['Running']:
        raise RuntimeError('Existing backend image/state changed. Inspect the current deployment first.')
    if website['State'].get('Health',{}).get('Status','healthy') != 'healthy':
        raise RuntimeError('Existing website backend is not healthy. Refusing deployment while it needs attention.')
    if website['Config'].get('WorkingDir') != '/app':
        raise RuntimeError('Unexpected existing Node dependency location.')
    if json.loads(run(['docker','exec','spudzware-website-backend','node','-e',
        'console.log(JSON.stringify({node:Number(process.versions.node.split(".")[0]),express:require("express/package.json").version}))']))['node'] < 18:
        raise RuntimeError('Existing Node image is too old; no image downloads or rebuilds attempted.')
    existing = run(['docker','ps','-a','--format','{{.Names}}']).splitlines()
    if CONTAINER in existing:
        raise RuntimeError('Updater container already exists; do not replace it automatically.')
    with socket.socket() as check:
        check.bind(('127.0.0.1',3310))
    if not DATA.parent.is_dir() or DATA.parent.is_symlink() or ROOT.parent.is_symlink():
        raise RuntimeError('Unexpected persistent storage location.')
    if shutil.disk_usage(DATA.parent).free < 1024**3:
        raise RuntimeError('Less than 1 GiB free on updater storage; preserve the live server disk.')
    snapshots = {}
    for name in existing:
        if name.startswith('spudzware-'):
            item = inspect(name)
            snapshots[name] = {'id':item['Id'],'image':item['Image'],
                               'running':item['State']['Running'],'startedAt':item['State']['StartedAt']}
    candidate = None
    try:
        fd, name = tempfile.mkstemp(prefix='.windows-updater-review-', suffix='.yml', dir=CONFIG.parent)
        candidate = Path(name)
        with os.fdopen(fd,'wb') as stream:
            os.fchown(stream.fileno(),metadata.st_uid,metadata.st_gid)
            os.fchmod(stream.fileno(),stat.S_IMODE(metadata.st_mode))
            stream.write(updated); stream.flush(); os.fsync(stream.fileno())
        validate_routes(binary,CONFIG,candidate)
        print('Verified existing image/dependencies, source hashes, free loopback port and updater-only ingress routing.')
        if not args.apply:
            print('PREVIEW ONLY. No config replaced, containers created or data directories changed.')
            return
        ROOT.mkdir(mode=0o700)
        program = ROOT/'program'
        program.mkdir(mode=0o755)
        for name, data in content.items():
            target = program/name
            target.parent.mkdir(parents=True,exist_ok=True)
            target.write_bytes(data)
            target.chmod(0o644)
        secret = ROOT/'publisher-token'
        with secret.open('x') as stream:
            os.fchmod(stream.fileno(),0o600)
            stream.write(secrets.token_hex(32)+'\n')
        DATA.mkdir(mode=0o700)
        command = ['docker','create','--name',CONTAINER,'--restart','unless-stopped',
            '--network','host','--read-only','--cap-drop','ALL','--security-opt','no-new-privileges',
            '--user','0:0','--memory','512m','--pids-limit','128',
            '--health-cmd', 'node -e "require(\'http\').get(\'http://127.0.0.1:3310/health\',r=>process.exit(r.statusCode===200?0:1)).on(\'error\',()=>process.exit(1))"',
            '--health-interval','30s','--health-timeout','5s','--health-retries','3','--health-start-period','10s',
            '--tmpfs','/tmp:rw,noexec,nosuid,size=16m',
            '--mount',f'type=bind,src={program},dst=/app/spudzware-updater,readonly',
            '--mount',f'type=bind,src={DATA},dst=/app/updater-data',
            '--mount',f'type=bind,src={secret},dst=/run/secrets/updater-publisher-token,readonly',
            '--env','SPUDZWARE_UPDATE_DATA_DIR=/app/updater-data',
            '--env','SPUDZWARE_UPDATE_ADMIN_TOKEN_FILE=/run/secrets/updater-publisher-token',
            '--entrypoint','node',EXPECTED_IMAGE,
            '/app/spudzware-updater/serverpc/updater/windows-service.mjs']
        owned_id = run(command).strip()
        state = {'container':CONTAINER,'containerId':owned_id,'imageId':EXPECTED_IMAGE,
                 'program':str(program),'data':str(DATA),'secretFile':str(secret),
                 'oldContainers':snapshots,'cloudflaredRestarted':False,'configReplaced':False}
        state_file = ROOT/'DEPLOYMENT.json'
        state_file.write_text(json.dumps(state,indent=2))
        run(['docker','start',owned_id])
        ready = False
        for _ in range(20):
            try:
                status, body = http_status(3310,'/health')
                if status == 200 and json.loads(body).get('service') == 'spudzware-windows-updater':
                    ready = True; break
            except (OSError,ValueError):
                pass
            time.sleep(1)
        if not ready:
            raise RuntimeError('New isolated updater failed readiness. Existing services/config unchanged; keep its diagnostics for review.')
        if http_status(3310,'/api/launcher/update/admin/status')[0] != 401:
            raise RuntimeError('Publisher authentication guard failed; refusing route change.')
        status, body = http_status(3310,'/api/launcher/update/check?platform=windows-x86_64&currentVersion=0.4.10')
        if status != 200 or json.loads(body).get('reason') != 'no_release':
            raise RuntimeError('Windows update-check behavior differed; refusing route change.')
        for name, expected in snapshots.items():
            current = inspect(name)
            if (current['Id'] != expected['id'] or current['Image'] != expected['image']
                or current['State']['Running'] != expected['running'] or current['State']['StartedAt'] != expected['startedAt']):
                raise RuntimeError('An existing container changed; refusing route change.')
        if CONFIG.read_bytes() != original:
            raise RuntimeError('Cloudflare config changed while preparing; refusing replacement.')
        stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%S%fZ')
        backup = CONFIG.with_name(CONFIG.name+'.before-windows-updater-'+stamp)
        fd = os.open(backup,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
        with os.fdopen(fd,'wb') as stream:
            stream.write(original);stream.flush();os.fsync(stream.fileno())
        state.update({'configBackup':str(backup),'newConfigSha256':hashlib.sha256(updated).hexdigest(),'configReplaced':True})
        state_file.write_text(json.dumps(state,indent=2))
        os.replace(candidate,CONFIG);candidate=None
        print('READY: isolated Windows updater running on 127.0.0.1:3310; publisher auth/check pass.')
        print('Existing containers and images unchanged. No updates uploaded or published.')
        print('Protected Cloudflare backup:',backup)
        print('Publisher secret saved privately at:',secret,'(value not printed)')
        print('Config saved; cloudflared.service has NOT been restarted. Paste this result before activation.')
    finally:
        if candidate is not None:
            candidate.unlink(missing_ok=True)


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('STOP:',error)
        raise SystemExit(1)
