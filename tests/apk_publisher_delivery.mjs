// Actual candidate APKs, PowerShell uploader and HTTP server; localhost only.
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import {createReadStream} from 'node:fs';
import crypto from 'node:crypto';
import path from 'node:path';
import {spawn} from 'node:child_process';
import {once} from 'node:events';
import {createWindowsService} from '../serverpc/updater/windows-service.mjs';
import express from 'express';
const [catalogArg,reportArg,currentVersion='0.0.0',channel='beta']=process.argv.slice(2);assert(catalogArg&&reportArg,'Pass checked APK catalog and report paths');
assert(['stable','beta'].includes(channel));
const required=channel==='stable';
const catalog=JSON.parse(await fs.readFile(catalogArg,'utf8')), root=await fs.mkdtemp('D:/SPUDZWARE/New/Build/apk-delivery-');
const token='fixture-apk-delivery-token-000000000000000',auth={Authorization:'Bearer '+token};
const legacy=express();legacy.use((_req,res)=>res.sendStatus(404));const old=legacy.listen(0,'127.0.0.1');await once(old,'listening');
const app=createWindowsService({dataDir:root,adminToken:token,allowApk:true,legacyOrigin:`http://127.0.0.1:${old.address().port}`}),server=app.listen(0,'127.0.0.1');await once(server,'listening');
const origin=`http://127.0.0.1:${server.address().port}`,checks=[];
const hashFile=async file=>{const h=crypto.createHash('sha256');for await(const bytes of createReadStream(file))h.update(bytes);return h.digest('hex');};
try{
  for(const b of catalog.builds){
    const artifact=path.resolve(path.dirname(catalogArg),b.artifact);assert.equal(await hashFile(artifact),b.sha256);
    const localReport=path.join(root,b.platform+'-receipt.json');
    const child=spawn('C:/Windows/System32/WindowsPowerShell/v1.0/powershell.exe',['-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File','tests/apk_publisher_transport.ps1','-Origin',origin,'-Artifact',artifact,'-Report',localReport],{cwd:'D:/SPUDZWARE/New',windowsHide:true,stdio:['ignore','pipe','pipe']});
    let output='';child.stdout.on('data',data=>output+=data);child.stderr.on('data',data=>output+=data);assert.equal((await once(child,'close'))[0],0,output);
    const uploaded=JSON.parse(await fs.readFile(localReport,'utf8'));assert.equal(uploaded.sha256,b.sha256);assert.equal(uploaded.published,false);assert.equal(await hashFile(path.join(root,'files',uploaded.filename)),b.sha256);
    let r=await fetch(origin+'/api/launcher/update/files/'+uploaded.filename);assert.equal(r.status,404,'Upload stays private until publish');
    const payload={...b,channel,required,minimumVersion:'0.0.0',filename:uploaded.filename};delete payload.artifact;
    r=await fetch(origin+'/api/launcher/update/admin/publish',{method:'POST',headers:{...auth,'Content-Type':'application/json'},body:JSON.stringify(payload)});assert.equal(r.status,200,await r.clone().text());
    r=await fetch(origin+'/api/launcher/update/check?platform='+b.platform+'&channel='+channel+'&currentVersion='+encodeURIComponent(currentVersion));const update=await r.json();assert.equal(r.status,200);assert.equal(update.channel,channel);assert.equal(update.required,required);assert.equal(update.minimumVersion,'0.0.0');for(const field of ['version','versionCode','packageId','sha256','size','signerSha256'])assert.equal(update[field],b[field],field);
    const route=new URL(update.url).pathname;r=await fetch(origin+route);assert.equal(r.status,200);assert.equal(r.headers.get('content-type'),'application/vnd.android.package-archive');
    const hash=crypto.createHash('sha256');let bytes=0;for await(const chunk of r.body){hash.update(chunk);bytes+=chunk.length;}assert.equal(bytes,b.size);assert.equal(hash.digest('hex'),b.sha256);
    r=await fetch(origin+route,{method:'HEAD'});assert.equal(Number(r.headers.get('content-length')),b.size);
    r=await fetch(origin+route,{headers:{Range:'bytes=1048576-'}});assert.equal(r.status,206);assert.equal(r.headers.get('content-range'),`bytes 1048576-${b.size-1}/${b.size}`);await r.body.cancel();
    checks.push({platform:b.platform,channel,currentVersion,required,version:b.version,versionCode:b.versionCode,bytes,sha256:b.sha256,originalSignerVerifiedByPackageReport:true,actualPowerShellChunkUpload:true,metadataMatch:true,fullDownloadHashMatch:true,head:true,resumeRange:true,liveProductionWrites:false});
  }
  await fs.writeFile(reportArg,JSON.stringify({scope:'Local delivery fixture only; no production publication or device installation',checks},null,2));console.log('PASS: exact signed APKs uploaded in bounded chunks, published only to localhost, and downloaded with matching hashes.');
}finally{for(const s of [server,old]){s.closeAllConnections();await new Promise(r=>s.close(r));}await fs.rm(root,{recursive:true,force:true});}
