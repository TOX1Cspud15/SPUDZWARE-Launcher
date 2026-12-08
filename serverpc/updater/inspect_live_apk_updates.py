"""Read-only live updater inventory. Never read publisher/account secrets or write server files."""
import hashlib, http.client, json, subprocess

def command(args):
    return subprocess.check_output(args,text=True,stderr=subprocess.PIPE,timeout=20)
output={'scope':'Read-only Docker updater/source metadata and loopback public GETs. No changes or credentials read.'}
try:
    containers=[json.loads(line) for line in command(['docker','ps','--format','{{json .}}']).splitlines() if line]
    selected=[row for row in containers if any(word in row.get('Names','').lower() for word in ('updater','website-backend','serverpc-bridge'))]
    output['containers']=[]
    for row in selected:
        name=row['Names'];info=json.loads(command(['docker','inspect',name]))[0]
        env=dict(value.split('=',1) for value in info['Config'].get('Env',[]) if '=' in value)
        output['containers'].append({'name':name,'image':row.get('Image'),'imageId':info.get('Image'),
            'status':row.get('Status'),'ports':row.get('Ports'),'restartPolicy':info['HostConfig'].get('RestartPolicy'),
            'workingDirectory':info['Config'].get('WorkingDir'),'composeDirectory':info['Config'].get('Labels',{}).get('com.docker.compose.project.working_dir'),
            'mounts':[{'source':x['Source'],'destination':x['Destination'],'readWrite':x['RW']} for x in info.get('Mounts',[])],
            'apkUpdatesConfigured':env.get('SPUDZWARE_UPDATE_APK_PLATFORMS')=='true',
            'updateDataDir':env.get('SPUDZWARE_UPDATE_DATA_DIR'),
            'tokenConfigured':bool(env.get('SPUDZWARE_UPDATE_ADMIN_TOKEN_FILE') or env.get('SPUDZWARE_UPDATE_ADMIN_TOKEN'))})
        if 'updater' in name.lower():
            script=r'''const fs=require('fs'),crypto=require('crypto'),path=require('path');
const roots=['/app/serverpc/updater','/app'];const files=[];
for(const root of roots)for(const name of ['windows-service.mjs','update-center.mjs','release-policy.mjs']){
 const p=path.join(root,name);if(!fs.existsSync(p))continue;const text=fs.readFileSync(p,'utf8');
 files.push({path:p,sha256:crypto.createHash('sha256').update(text).digest('hex'),windowsOnly:text.includes('Windows releases only'),apkOptInSupported:text.includes('SPUDZWARE_UPDATE_APK_PLATFORMS'),chunkUploadSupported:text.includes('/admin/uploads')});}
const result={source:files};const data=process.env.SPUDZWARE_UPDATE_DATA_DIR;
if(data&&fs.existsSync(path.join(data,'launcher-releases.json'))){const raw=fs.readFileSync(path.join(data,'launcher-releases.json'));const registry=JSON.parse(raw);result.registrySha256=crypto.createHash('sha256').update(raw).digest('hex');result.releases=[];
for(const [channel,platforms]of Object.entries(registry.channels||{}))for(const [platform,r]of Object.entries(platforms))result.releases.push({channel,platform,version:r.version,versionCode:r.versionCode,filename:r.filename,pubDate:r.pubDate,size:r.size});}
console.log(JSON.stringify(result));'''
            try:output.setdefault('updaters',[]).append({'container':name,**json.loads(command(['docker','exec',name,'node','-e',script]))})
            except Exception as error:output.setdefault('sourceErrors',[]).append(type(error).__name__)
except Exception as error:output['dockerError']=type(error).__name__+': Docker metadata unavailable; no changes attempted'

output['loopback']=[]
for port in (3310,3300,3001):
    for platform,current in [('windows-x86_64','1.1.3'),('android','0.6.0-mobile-name42'),('quest-arm64','0.7.0-quest-name112')]:
        c=http.client.HTTPConnection('127.0.0.1',port,timeout=3)
        try:
            c.request('GET','/api/launcher/update/check?platform='+platform+'&channel=stable&currentVersion='+current,headers={'User-Agent':'SPUDZWARE-Launcher-ReadOnly-Inspection','Accept':'application/json'})
            response=c.getresponse();body=response.read(2000).decode('utf-8','replace')
            output['loopback'].append({'port':port,'platform':platform,'status':response.status,'body':body})
        except Exception as error:output['loopback'].append({'port':port,'platform':platform,'error':type(error).__name__})
        finally:c.close()
print(json.dumps(output,indent=2))
