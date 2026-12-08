"""Read-only live updater inventory. Never prints environment values or credentials."""
import http.client
import json
import subprocess

containers = ('spudzware-website-backend', 'spudzware-serverpc-bridge')
result = {'scope':'Read-only updater deployment metadata; no account/session databases or credentials read', 'containers':[]}
for name in containers:
    inspected = subprocess.run(['docker','inspect',name],capture_output=True,text=True,timeout=15)
    if inspected.returncode:
        result['containers'].append({'name':name,'inspection':'unavailable'})
        continue
    item = json.loads(inspected.stdout)[0]
    labels = item.get('Config',{}).get('Labels',{}) or {}
    env = dict(pair.split('=',1) for pair in item.get('Config',{}).get('Env',[]) if '=' in pair)
    result['containers'].append({
        'name':name, 'image':item.get('Config',{}).get('Image'), 'imageId':item.get('Image'),
        'workingDirectory':item.get('Config',{}).get('WorkingDir'),
        'composeDirectory':labels.get('com.docker.compose.project.working_dir'),
        'composeFiles':labels.get('com.docker.compose.project.config_files'),
        'updateAdminTokenConfigured':bool(env.get('SPUDZWARE_UPDATE_ADMIN_TOKEN','').strip()),
        'dedicatedUpdateDataDirConfigured':bool(env.get('SPUDZWARE_UPDATE_DATA_DIR','').strip()),
        'mounts':[{'source':m.get('Source'),'destination':m.get('Destination'),'readWrite':m.get('RW')} for m in item.get('Mounts',[])]})
code = r'''
const fs=require('fs'),path=require('path');
const files=['server.js','backend/server.js','local-host-service.js','backend/local-host-service.js','serverpc/updater/update-center.mjs'];
const out={source:[]};
for(const name of files){const p=path.resolve(process.cwd(),name);if(!fs.existsSync(p)||!fs.statSync(p).isFile())continue;const text=fs.readFileSync(p,'utf8');const lines=text.split(/\r?\n/);out.source.push({file:p,updateCenterImported:/update-center\.mjs/.test(text),routes:lines.flatMap((line,i)=>{const m=line.match(/\b(?:app|router)\.(get|post|put|patch|delete)\(\s*["'](\/api\/launcher\/update[^"']*)["']/);return m?[{line:i+1,method:m[1],path:m[2]}]:[]})});}
console.log(JSON.stringify(out));
'''
probe = subprocess.run(['docker','exec','spudzware-website-backend','node','-e',code],capture_output=True,text=True,timeout=15)
result['nodeSource'] = json.loads(probe.stdout) if probe.returncode == 0 else {'inspection':'unavailable'}
result['http'] = []
for port in (3300,3001):
    for method, path in [('GET','/api/launcher/update/check?platform=windows-x86_64&channel=stable&currentVersion=0.4.10'),
                         ('GET','/api/launcher/update/latest?platform=windows-x86_64&channel=stable&currentVersion=0.4.10'),
                         ('GET','/api/launcher/update/admin/status')]:
        connection=http.client.HTTPConnection('127.0.0.1',port,timeout=5)
        try:
            connection.request(method,path)
            reply=connection.getresponse()
            result['http'].append({'port':port,'method':method,'path':path,'status':reply.status,'type':reply.getheader('Content-Type')})
            reply.read(4096)
        except Exception as error:
            result['http'].append({'port':port,'path':path,'error':type(error).__name__})
        finally:
            connection.close()
print(json.dumps(result,indent=2))
