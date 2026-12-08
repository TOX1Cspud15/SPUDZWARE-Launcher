// Dedicated Windows publisher; bind only to the host loopback interface.
// Non-Windows public update requests retain the existing Node backend.
import express from 'express';
import fs from 'node:fs/promises';
import http from 'node:http';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {createUpdateCenter} from './update-center.mjs';
import {safeFilename} from './release-policy.mjs';

export function createWindowsService({dataDir,adminToken,legacyOrigin='http://127.0.0.1:3300',windowsKey,allowApk=false}={}) {
  if (!dataDir || !adminToken || adminToken.length < 32) throw new Error('Dedicated update storage and a publisher secret are required.');
  const origin=new URL(legacyOrigin);
  if (origin.protocol!=='http:' || origin.hostname!=='127.0.0.1' || origin.username || origin.password || origin.pathname!=='/' || origin.search || origin.hash) throw new Error('Legacy forwarding is loopback-only.');
  const app=express();
  app.disable('x-powered-by');
  app.use((_req,res,next)=>{res.set('Cache-Control','no-store');next();});
  app.get('/health',(_req,res)=>res.set('Cache-Control','no-store').json({service:'spudzware-windows-updater',ready:true,apkUpdates:allowApk,chunkedUploads:true}));
  function legacy(req,res) {
    const headers={};
    for(const name of ['accept','range','if-range','if-none-match','if-modified-since','user-agent'])if(req.headers[name])headers[name]=req.headers[name];
    const target=new URL(req.originalUrl,origin);
    const upstream=http.request(target,{method:req.method,headers,timeout:10000},reply=>{
      res.status(reply.statusCode??502);
      for(const name of ['content-type','content-length','content-range','accept-ranges','etag','last-modified','content-disposition'])if(reply.headers[name])res.set(name,reply.headers[name]);
      res.set('Cache-Control','no-store');
      reply.on('error',()=>res.destroy());
      reply.pipe(res);
    });
    upstream.on('timeout',()=>upstream.destroy(new Error('Legacy update service timeout')));
    upstream.on('error',()=>{if(!res.headersSent)res.status(502).json({error:'Existing update service unavailable'});else res.destroy();});
    res.on('close',()=>upstream.destroy());
    upstream.end();
  }
  app.use(async(req,res,next)=>{
    if(!['GET','HEAD'].includes(req.method))return next();
    const endpoint=req.path;
    if(['/api/launcher/update/latest','/api/launcher/update/check'].includes(endpoint)) {
      if(!allowApk && req.query.platform && req.query.platform!=='windows-x86_64')return legacy(req,res);
      return next();
    }
    if(endpoint.startsWith('/api/launcher/update/files/')) {
      try {
        const filename=safeFilename(decodeURIComponent(endpoint.slice('/api/launcher/update/files/'.length)));
        let registry;
        try{registry=JSON.parse(await fs.readFile(path.join(dataDir,'launcher-releases.json'),'utf8'));}
        catch(error){if(error.code==='ENOENT')return legacy(req,res);throw error;}
        const own=(registry.publishedFiles??[]).includes(filename)||Object.values(registry.channels??{}).some(channel=>Object.values(channel).some(release=>release.filename===filename));
        if(!own)return legacy(req,res);
      } catch(error) {
        return res.status(error instanceof URIError||error.message==='Unsafe filename'?400:503).json({error:'Update file unavailable'});
      }
    }
    next();
  });
  // Restrict this publisher to Windows. Never consume raw binary upload streams.
  app.post('/api/launcher/update/admin/publish',express.json({limit:'128kb'}),(req,res,next)=>{
    if(!allowApk && req.body?.platform!=='windows-x86_64')return res.status(400).json({error:'This publisher is for Windows releases only'});
    next();
  });
  app.use(createUpdateCenter({dataDir,adminToken,windowsKey,allowedPlatforms:allowApk?['windows-x86_64','android','quest-arm64']:['windows-x86_64'],maxBytes:(allowApk?1024:256)*1024*1024}));
  return app;
}

if(process.argv[1] && path.resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  const secretFile=process.env.SPUDZWARE_UPDATE_ADMIN_TOKEN_FILE;
  const dataDir=process.env.SPUDZWARE_UPDATE_DATA_DIR;
  if(!secretFile || !dataDir)throw new Error('Updater token-file and data-directory configuration are required.');
  const adminToken=(await fs.readFile(secretFile,'utf8')).trim();
  // Explicit deployment opt-in keeps existing Windows-only installations unchanged.
  let allowApk=false;
  try {const mode=JSON.parse(await fs.readFile(new URL('../../apk-updates.json',import.meta.url),'utf8'));if(mode.schema!==1 || mode.enabled!==true)throw new Error('Invalid APK update configuration');allowApk=true;}
  catch(error){if(error.code!=='ENOENT')throw error;}
  const app=createWindowsService({dataDir,adminToken,allowApk});
  const server=app.listen(3310,'127.0.0.1',()=>console.log('SPUDZWARE Windows updater listening on loopback port 3310'));
  server.requestTimeout=610000;
  server.headersTimeout=30000;
  for(const signal of ['SIGTERM','SIGINT'])process.on(signal,()=>{server.close(()=>process.exit(0));setTimeout(()=>process.exit(1),10000).unref();});
}
