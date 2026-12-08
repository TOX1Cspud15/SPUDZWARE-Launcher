import fs from 'node:fs';
import fsp from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import {safeFilename} from './release-policy.mjs';
export const apkPlatforms=new Set(['android','quest-arm64']);
const pin=value=>typeof value==='string'&&/^[a-f0-9]{64}$/.test(value);
const apkName=value=>{try{return safeFilename(value).endsWith('.apk');}catch{return false;}};
export function rememberApks(registry){
  registry.apkArtifacts??={};
  for(const channel of Object.values(registry.channels??{}))for(const [platform,r] of Object.entries(channel)){
    if(apkPlatforms.has(platform)&&apkName(r.filename)&&pin(r.sha256))registry.apkArtifacts[r.filename]={platform,sha256:r.sha256};
  }
}
export async function completedUploads(dataDir){
  const dir=path.join(dataDir,'uploads'),rows=[];
  let names;try{names=await fsp.readdir(dir);}catch(e){if(e.code==='ENOENT')return rows;throw e;}
  for(const name of names){
    if(!/^[a-f0-9]{64}\.json$/.test(name))continue;
    const file=path.join(dir,name),stat=await fsp.lstat(file);if(!stat.isFile()||stat.isSymbolicLink()||stat.size>8192)continue;
    const m=JSON.parse(await fsp.readFile(file,'utf8'));
    if(m.complete&&m.id+'.json'===name&&apkName(m.filename)&&pin(m.sha256))rows.push(m);
  }return rows;
}
/** Registry first; callers commit this plan before deleting any obsolete bytes. */
export function retireOlderApks(registry,release,uploads=[]){
  if(!apkPlatforms.has(release.platform))return [];
  const platform=release.platform;registry.apkArtifacts??={};registry.apkCleanupPending??={};
  const chosen=uploads.find(m=>m.filename===release.filename),cutoff=chosen?Date.parse(chosen.createdAt):NaN;
  for(const m of uploads)if(m.platform===platform&&Number.isFinite(cutoff)&&Date.parse(m.createdAt)<=cutoff){registry.apkArtifacts[m.filename]={platform,sha256:m.sha256};}
  registry.apkArtifacts[release.filename]={platform,sha256:release.sha256};
  // Exactly one binary per app across channels. Never promote Beta into Stable.
  for(const channel of Object.values(registry.channels??{}))if(channel[platform]&&channel[platform].filename!==release.filename)delete channel[platform];
  const referenced=new Set(Object.values(registry.channels??{}).flatMap(channel=>Object.values(channel).map(r=>r.filename)));
  const old=[];
  for(const [filename,item]of Object.entries(registry.apkArtifacts)){
    if(item.platform!==platform||filename===release.filename||referenced.has(filename)||!apkName(filename)||!pin(item.sha256))continue;
    registry.apkCleanupPending[filename]=item;old.push(filename);
  }
  registry.publishedFiles=(registry.publishedFiles??[]).filter(filename=>!old.includes(filename));
  return old;
}
const hashFile=async file=>{const hash=crypto.createHash('sha256');for await(const bytes of fs.createReadStream(file))hash.update(bytes);return hash.digest('hex');};
/** No recursive removal, no filename guessing, no Windows or other-app deletion. */
export async function pruneRetiredApks(dataDir,registry,platform,uploads=[]){
  const deleted=[],failed=[];let freedBytes=0;
  const refs=new Set(Object.values(registry.channels??{}).flatMap(c=>Object.values(c).map(r=>r.filename)));
  if(!apkPlatforms.has(platform))return {deleted,failed,freedBytes};
  for(const [filename,item]of Object.entries(registry.apkCleanupPending??{})){
    if(item.platform!==platform||refs.has(filename)||!apkName(filename)||!pin(item.sha256))continue;
    try{
      const file=path.join(dataDir,'files',filename);let size=0;
      try{const stat=await fsp.lstat(file);if(!stat.isFile()||stat.isSymbolicLink()||await hashFile(file)!==item.sha256)throw new Error('Retained file differs from its recorded immutable build');size=stat.size;await fsp.unlink(file);}catch(e){if(e.code!=='ENOENT')throw e;}
      for(const m of uploads.filter(m=>m.filename===filename&&m.sha256===item.sha256)){
        const part=path.join(dataDir,'uploads',m.id+'.partial');
        try{const stat=await fsp.lstat(part);if(!stat.isFile()||stat.isSymbolicLink()||await hashFile(part)!==item.sha256)throw new Error('Retained upload differs from its recorded build');await fsp.unlink(part);}catch(e){if(e.code!=='ENOENT')throw e;}
        await fsp.unlink(path.join(dataDir,'uploads',m.id+'.json')).catch(e=>{if(e.code!=='ENOENT')throw e;});
      }
      delete registry.apkArtifacts[filename];delete registry.apkCleanupPending[filename];deleted.push(filename);freedBytes+=size;
    }catch{failed.push({filename,reason:'Could not remove this recorded old APK; it remains queued for cleanup.'});}
  }return {deleted,failed,freedBytes};
}
