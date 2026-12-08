import fs from 'node:fs';
import fsp from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import express from 'express';
import {safeFilename} from './release-policy.mjs';

// Authenticated, bounded requests keep large APKs below proxy upload limits.
// Uploads stay private until the existing, separate publish transaction succeeds.
export function chunkedArtifacts({dataDir, admin, maxBytes, chunkBytes = 8 * 1024 * 1024, reserveBytes = 512 * 1024 * 1024}) {
  const router = express.Router(), root = path.join(dataDir, 'uploads'), files = path.join(dataDir, 'files'), active = new Set();
  const prefix = '/api/launcher/update/admin/uploads';
  const fail = (res, code, message) => res.status(code).json({ok: false, error: message});
  const digest = async file => {const hash = crypto.createHash('sha256');for await (const bytes of fs.createReadStream(file)) hash.update(bytes);return hash.digest('hex');};
  const atomic = async (file, value) => {const tmp = file + '.' + crypto.randomUUID() + '.tmp';try {await fsp.writeFile(tmp, JSON.stringify(value), {flag:'wx', mode:0o600});await fsp.rename(tmp,file);} finally {await fsp.rm(tmp,{force:true});}};
  const locked = async (id, res, work) => {
    if (!/^[a-f0-9]{64}$/.test(id)) return fail(res,400,'Invalid upload ID');
    if (active.has(id)) return fail(res,409,'Upload is busy; retry this request');
    active.add(id);try {await work();} catch(e) {if(!res.destroyed) fail(res,e.code === 'ENOENT' ? 404 : 400,e.code === 'ENOENT' ? 'Upload not found; choose the build again' : e.message);} finally {active.delete(id);}
  };
  const names = id => ({meta:path.join(root,id+'.json'), part:path.join(root,id+'.partial')});
  const read = async id => {
    const p=names(id), m=JSON.parse(await fsp.readFile(p.meta,'utf8'));
    if(m.id!==id || !Number.isSafeInteger(m.offset) || m.offset<0 || m.offset>m.size) throw new Error('Upload metadata is invalid');
    if(!m.complete) {const stat=await fsp.stat(p.part);if(stat.size<m.offset) throw new Error('Upload data is incomplete; cancel and upload again');if(stat.size>m.offset) await fsp.truncate(p.part,m.offset);}
    return m;
  };
  const receipt = m => ({ok:true,id:m.id,offset:m.offset,size:m.size,sha256:m.sha256,filename:m.filename,chunkBytes,complete:!!m.complete,published:false});
  router.post(prefix,admin,express.json({limit:'4kb'}),async(req,res)=>{
    try {
      const original=safeFilename(req.body?.filename), sha256=req.body?.sha256, size=req.body?.size, platform=req.body?.platform;
      if(platform!==undefined&&(!['android','quest-arm64'].includes(platform)||!original.endsWith('.apk')))return fail(res,400,'Invalid APK platform');
      if(!/^[a-f0-9]{64}$/.test(sha256??'') || !Number.isSafeInteger(size) || size<1 || size>maxBytes) return fail(res,400,'Valid SHA-256 and bounded artifact size are required');
      const id=crypto.createHash('sha256').update(JSON.stringify([original,sha256,size])).digest('hex');
      await fsp.mkdir(root,{recursive:true});await fsp.mkdir(files,{recursive:true});
      await locked(id,res,async()=>{
        const p=names(id);let previous;try{previous=await read(id);}catch(e){if(e.code!=='ENOENT')throw e;}
        if(previous){if(platform&&previous.platform&&previous.platform!==platform)return fail(res,409,'Upload belongs to the other app');if(platform&&!previous.platform){previous.platform=platform;await atomic(p.meta,previous);}return res.json(receipt(previous));}
        let unfinished=0;for(const name of await fsp.readdir(root)){if(!name.endsWith('.json'))continue;const entry=JSON.parse(await fsp.readFile(path.join(root,name),'utf8'));if(!entry.complete)unfinished++;}
        if(unfinished>=128) throw new Error('Too many unfinished uploads; cancel an old upload first');
        const disk=await fsp.statfs(root);if(Number(disk.bavail)*Number(disk.bsize)<size+reserveBytes) throw new Error('Not enough free updater storage for this build');
        const m={id,original,sha256,size,...(platform?{platform}:{}),offset:0,filename:safeFilename(sha256+'-'+original.slice(-110)),createdAt:new Date().toISOString(),complete:false};
        // An interrupted creation may have left an empty/private part without metadata.
        await fsp.writeFile(p.part,Buffer.alloc(0),{mode:0o600});await atomic(p.meta,m);res.json(receipt(m));
      });
    }catch(e){if(!res.headersSent)fail(res,400,e.message);}
  });
  router.get(prefix+'/:id',admin,(req,res)=>locked(req.params.id,res,async()=>res.json(receipt(await read(req.params.id)))));
  router.put(prefix+'/:id/chunks/:offset',admin,(req,res)=>locked(req.params.id,res,async()=>{
    const m=await read(req.params.id), p=names(m.id), offset=Number(req.params.offset), count=Number(req.headers['content-length']), expected=req.headers['x-spudzware-chunk-sha256'];
    if(!/^\d+$/.test(req.params.offset) || !Number.isSafeInteger(offset) || !Number.isSafeInteger(count) || count<1 || count>chunkBytes || offset+count>m.size || !/^[a-f0-9]{64}$/.test(expected??'')) return fail(res,400,'Invalid chunk offset, length or SHA-256');
    if(m.complete) return fail(res,409,'Upload is complete');
    if(offset>m.offset || offset<m.offset && offset+count>m.offset) return fail(res,409,'Chunk does not match the committed upload offset');
    const tmp=path.join(root,crypto.randomUUID()+'.chunk');let received=0;
    try {
      const hash=crypto.createHash('sha256'), handle=await fsp.open(tmp,'wx',0o600);
      try {for await(const bytes of req){received+=bytes.length;if(received>count)throw new Error('Chunk exceeds its declared length');hash.update(bytes);await handle.writeFile(bytes);}} finally {await handle.close();}
      if(received!==count || hash.digest('hex')!==expected) return fail(res,400,'Chunk SHA-256 or length mismatch; retry the same chunk');
      if(offset<m.offset) {
        const hash=crypto.createHash('sha256');for await(const bytes of fs.createReadStream(p.part,{start:offset,end:offset+count-1}))hash.update(bytes);
        if(hash.digest('hex')!==expected)return fail(res,409,'Retried chunk differs from the committed bytes');
      } else {
        const handle=await fsp.open(p.part,'a');try{for await(const bytes of fs.createReadStream(tmp))await handle.writeFile(bytes);await handle.sync();}finally{await handle.close();}
        m.offset+=count;await atomic(p.meta,m);
      }
      res.json(receipt(m));
    }finally{await fsp.rm(tmp,{force:true});}
  }));
  router.post(prefix+'/:id/complete',admin,(req,res)=>locked(req.params.id,res,async()=>{
    const m=await read(req.params.id),p=names(m.id),destination=path.join(files,m.filename);
    if(!m.complete){if(m.offset!==m.size)return fail(res,409,'Upload is incomplete');if(await digest(p.part)!==m.sha256) return fail(res,400,'Complete artifact SHA-256 mismatch; cancel this upload and choose the original build again');
      try{await fsp.link(p.part,destination);}catch(e){if(e.code!=='EEXIST' || (await fsp.stat(destination)).size!==m.size || await digest(destination)!==m.sha256)throw e;}
      m.complete=true;await atomic(p.meta,m);await fsp.rm(p.part,{force:true});
    }
    res.json({...receipt(m),status:'UPLOADED'});
  }));
  router.delete(prefix+'/:id',admin,(req,res)=>locked(req.params.id,res,async()=>{
    const m=await read(req.params.id),p=names(m.id);await fsp.rm(p.part,{force:true});await fsp.rm(p.meta,{force:true});res.json({ok:true,cancelled:true,published:false,filename:m.filename});
  }));
  return router;
}
