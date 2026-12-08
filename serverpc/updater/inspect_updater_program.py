"""Read only the isolated updater program hashes and container startup shape."""
import hashlib,json,subprocess
def run(args):return subprocess.check_output(args,text=True,timeout=15)
info=json.loads(run(['docker','inspect','spudzware-windows-updater']))[0]
program='/app/spudzware-updater/'
names=['serverpc/updater/windows-service.mjs','serverpc/updater/update-center.mjs','serverpc/updater/release-policy.mjs','scripts/prepare_launcher_release.mjs','src-tauri/tauri.conf.json']
rows=[]
for name in names:
    data=subprocess.check_output(['docker','exec','spudzware-windows-updater','cat',program+name],timeout=10)
    rows.append({'path':name,'size':len(data),'sha256':hashlib.sha256(data).hexdigest()})
cmd=info['Config'].get('Cmd',[])
print(json.dumps({'scope':'Read-only updater program hashes; no token or account data read','container':'spudzware-windows-updater','imageId':info['Image'],'networkMode':info['HostConfig']['NetworkMode'],'restartPolicy':info['HostConfig']['RestartPolicy'],'startupUsesExpectedEntry':any(isinstance(x,str) and x.endswith('/serverpc/updater/windows-service.mjs') for x in cmd),'program':rows,'healthTest':info['Config'].get('Healthcheck',{}).get('Test',[])},indent=2))
