import assert from 'node:assert/strict';
import http from 'node:http';
import {createHash} from 'node:crypto';
import {spawn} from 'node:child_process';
import {mkdir,mkdtemp,copyFile,readFile,rm,writeFile} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const helper=path.resolve(process.argv[2]||path.join(root,'serverpc/updater/publisher/Publisher-Http.ps1'));
const {version}=JSON.parse(await readFile(path.join(root,'package.json'),'utf8'));
const build=path.join(root,'Build');await mkdir(build,{recursive:true});
const folder=await mkdtemp(path.join(build,'publisher-http-'));
const fixture=path.join(folder,'setup fixture with spaces.exe');
await copyFile(path.join(root,`Output/desktop-ready-${version}/SPUDZWARE-setup.exe`),fixture);
const bytes=await readFile(fixture),digest=createHash('sha256').update(bytes).digest('hex');
let redirected=0,uploads=0;
const target=http.createServer((_req,res)=>{redirected++;res.end('{}');});
await new Promise(resolve=>target.listen(0,'127.0.0.1',resolve));
const server=http.createServer(async(req,res)=>{
  const json=(code,value)=>{res.writeHead(code,{'Content-Type':'application/json'});res.end(JSON.stringify(value));};
  if(req.url==='/redirect') {res.writeHead(307,{Location:`http://127.0.0.1:${target.address().port}/leak`});res.end();return;}
  if(req.url==='/unauthorized')return json(401,{error:'Unauthorized'});
  if(req.url==='/rejected')return json(409,{error:'fixture-rejection'});
  if(req.url==='/invalid') {res.end('<html>not JSON</html>');return;}
  if(req.url==='/disconnect') {req.socket.destroy();return;}
  if(req.url==='/timeout') {setTimeout(()=>{if(!res.destroyed)json(200,{ok:true});},1500).unref();return;}
  if(req.headers.authorization!=='Bearer fixture-token-only')return json(401,{error:'Missing dummy credential'});
  if(req.url==='/status')return json(200,{ok:true});
  if(req.url==='/upload') {
    uploads++;let size=0;const hash=createHash('sha256');
    for await(const chunk of req){size+=chunk.length;hash.update(chunk);}
    return json(200,{size,valid:size===bytes.length&&hash.digest('hex')===digest
      &&req.headers['content-length']===String(bytes.length)&&!req.headers.expect&&!req.headers['transfer-encoding']
      &&req.headers['content-type']==='application/octet-stream'});
  }
  if(req.url==='/echo') {const chunks=[];for await(const c of req)chunks.push(c);return json(200,JSON.parse(Buffer.concat(chunks)));}
  return json(404,{error:'Unknown fixture path'});
});
try {
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  const result=await new Promise((resolve,reject)=>{
    const child=spawn(path.join(process.env.SystemRoot,'System32/WindowsPowerShell/v1.0/powershell.exe'),
      ['-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',path.join(root,'tests/publisher_http_fixture.ps1'),
       '-Origin',`http://127.0.0.1:${server.address().port}`,'-Fixture',fixture,'-Helper',helper],{windowsHide:true});
    let stdout='',stderr='';child.stdout.on('data',b=>stdout+=b);child.stderr.on('data',b=>stderr+=b);
    const timer=setTimeout(()=>child.kill(),20000);child.on('error',reject);
    child.on('close',code=>{clearTimeout(timer);resolve({code,stdout,stderr});});
  });
  assert.equal(result.code,0,result.stderr||result.stdout);
  assert.equal(uploads,1,'Transport silently retried an upload');
  assert.equal(redirected,0,'Publisher followed an authenticated redirect');
  const report={...JSON.parse(result.stdout),helper,bytes:bytes.length,sha256:digest,
    redirectedRequests:redirected,uploadAttempts:uploads,scope:'Local loopback fixture with dummy credentials only; no live upload or publication'};
  const dir=path.join(root,'Reports/windows-publisher-upload-connection');await mkdir(dir,{recursive:true});
  await writeFile(path.join(dir,helper.includes(`${path.sep}Output${path.sep}`)?'PACKAGED-TRANSPORT.json':'SOURCE-TRANSPORT.json'),JSON.stringify(report,null,2)+'\n');
  console.log(`PASS: ${report.checks.length} Windows PowerShell HTTP checks; ${bytes.length} bytes streamed exactly, no redirect or automatic retry.`);
} finally {
  server.closeAllConnections();target.closeAllConnections();
  await Promise.all([new Promise(resolve=>server.close(resolve)),new Promise(resolve=>target.close(resolve))]);
  assert.equal(path.dirname(folder),build);assert(path.basename(folder).startsWith('publisher-http-'));
  await rm(folder,{recursive:true,force:true});
}
