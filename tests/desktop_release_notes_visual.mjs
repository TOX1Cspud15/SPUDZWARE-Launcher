// Production components and styles; isolated public-data fixture, no native access.
import {createServer} from 'node:http';
import {build,stop} from 'esbuild';
import {chromium} from 'playwright';
import {existsSync} from 'node:fs';
import {writeFile,readFile} from 'node:fs/promises';
import path from 'node:path';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
const root=path.resolve('.'),report=path.resolve(process.env.SPUDZWARE_REPORT_DIR??path.join(root,'Reports/desktop-startup0413'));
const browserPath=[chromium.executablePath(),'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(existsSync);
assert(browserPath);
const release=JSON.parse(await readFile('src/lib/release-notes.json','utf8'));
const html='<!doctype html><html><head><meta charset="UTF-8"><link rel="stylesheet" href="/styles.css"><link rel="stylesheet" href="/quality.css"><title>Release notes preview</title></head><body><div id="root"></div><script src="/fixture.js"></script></body></html>';
const bundled=await build({entryPoints:['tests/desktop-ready0412-fixture.tsx'],bundle:true,platform:'browser',format:'iife',jsx:'automatic',write:false,logLevel:'silent'});
const routes=new Map([['/',{type:'text/html',body:html}],['/fixture.js',{type:'text/javascript',body:bundled.outputFiles[0].contents}],['/styles.css',{type:'text/css',body:await readFile('src/styles.css')}],['/quality.css',{type:'text/css',body:await readFile('src/quality.css')}] ]);
let browser,browserHost,server;const errors=[],checks=[];
try{
 server=createServer((req,res)=>{const route=routes.get(new URL(req.url,'http://127.0.0.1').pathname);res.writeHead(route?200:404,{'Content-Type':route?.type??'text/plain'});res.end(route?.body??'Not found');});await new Promise(resolve=>server.listen(1434,'127.0.0.1',resolve));
 browserHost=await chromium.launchServer({executablePath:browserPath,headless:true});
 browser=await chromium.connect(browserHost.wsEndpoint());
 const page=await browser.newPage({viewport:{width:1280,height:820},reducedMotion:'reduce'});
 await page.route('**/*',route=>new URL(route.request().url()).hostname==='127.0.0.1'?route.continue():route.abort());
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:1434/');
 await page.waitForFunction(()=>!!window.__READY_FIXTURE__);
 await page.evaluate(version=>{const f=window.__READY_FIXTURE__;f.mode='notice';f.appVersion=version;f.refresh();},release.version);
 await page.getByRole('dialog',{name:`What’s new in version ${release.version}`}).waitFor();
 for(const [width,height] of [[1280,820],[960,640]]){
  await page.setViewportSize({width,height});const box=await page.getByRole('dialog').boundingBox();
  assert(box.x>=0&&box.y>=0&&box.x+box.width<=width&&box.y+box.height<=height);
  assert(await page.getByRole('button',{name:'Continue',exact:true}).isVisible());
  await page.screenshot({path:path.join(report,`AFTER-UPDATE-${width}.png`)});
 }
 checks.push('Post-update version heading, notes and Continue fit 1280x820 and 960x640');
 await page.getByRole('button',{name:'Continue',exact:true}).click();
 await page.evaluate(()=>{const f=window.__READY_FIXTURE__;Object.assign(f.value,{available:true,required:true,version:'0.4.99',notes:'A clearer launcher.\nA reliable update experience.'});f.emit('launcher-update-status',f.value);});
 await page.getByRole('dialog',{name:'Update required',exact:true}).waitFor();
 assert(await page.getByRole('heading',{name:'What’s new in version 0.4.99'}).isVisible());
 await page.screenshot({path:path.join(report,'BEFORE-UPDATE-960.png')});
 checks.push('Required update prompt displays the offered version notes at 960x640');
 assert.deepEqual(errors,[]);
 await writeFile(path.join(report,'RELEASE-NOTES-VISUAL.json'),JSON.stringify({status:'passed',checks,errors},null,2));
 console.log(JSON.stringify({status:'passed',checks}));
}finally{
 if(browserHost){const owned=browserHost.process();if(process.platform==='win32'&&owned.exitCode===null)spawnSync('taskkill',['/PID',String(owned.pid),'/T','/F'],{windowsHide:true,stdio:'ignore'});await Promise.race([browserHost.kill(),new Promise(resolve=>setTimeout(resolve,2000))]);}
 if(browser)await Promise.race([browser.close(),new Promise(resolve=>setTimeout(resolve,2000))]);
 if(server){server.closeAllConnections();server.close();}stop();
}
process.exit(0);
