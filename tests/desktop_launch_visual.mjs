// Render production launch UI with the existing disposable bridge, never a real game/profile.
import {createServer} from 'node:http';
import {build,stop} from 'esbuild';
import {chromium} from 'playwright';
import {existsSync} from 'node:fs';
import {writeFile,readFile} from 'node:fs/promises';
import path from 'node:path';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
const root=path.resolve('.'),report=path.join(root,process.env.SPUDZWARE_VISUAL_REPORT??'Reports/desktop-speed0413');
const browserPath=[chromium.executablePath(),'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe','C:/Program Files/Google/Chrome/Application/chrome.exe'].find(existsSync);
assert(browserPath,'Use an existing browser; do not download another runtime for this check');
const html='<!doctype html><html><head><meta charset="UTF-8"><link rel="stylesheet" href="/styles.css"><link rel="stylesheet" href="/quality.css"><title>Launch panel preview</title></head><body><div id="root"></div><script src="/fixture.js"></script></body></html>';
const bundled=await build({entryPoints:['tests/desktop-ready0412-fixture.tsx'],bundle:true,platform:'browser',format:'iife',jsx:'automatic',write:false,logLevel:'silent'});
const routes=new Map([['/',{type:'text/html',body:html}],['/fixture.js',{type:'text/javascript',body:bundled.outputFiles[0].contents}],['/styles.css',{type:'text/css',body:await readFile('src/styles.css')}],['/quality.css',{type:'text/css',body:await readFile('src/quality.css')}] ]);
let browser,browserHost,server,result; const errors=[];
try {
 server=createServer((req,res)=>{const route=routes.get(new URL(req.url,'http://127.0.0.1').pathname);res.writeHead(route?200:404,{'Content-Type':route?.type??'text/plain'});res.end(route?.body??'Not found');});await new Promise(resolve=>server.listen(1433,'127.0.0.1',resolve));
 browserHost=await chromium.launchServer({executablePath:browserPath,headless:true});
 browser=await chromium.connect(browserHost.wsEndpoint());
 const page=await browser.newPage({viewport:{width:1366,height:900},reducedMotion:'reduce'});
 await page.route('**/*',route=>new URL(route.request().url()).hostname==='127.0.0.1'?route.continue():route.abort());
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:1433/?launch-preview=1');
 await page.getByRole('dialog',{name:'Minecraft is starting'}).waitFor();
 assert.equal(await page.locator('pre').count(),0);
 await page.screenshot({path:path.join(report,'LAUNCH-CLEAN-1366.png')});
 await page.getByRole('button',{name:'Details',exact:true}).click();
 await page.waitForFunction(()=>document.querySelector('pre')?.textContent.includes('Creating game window'));
 assert((await page.locator('pre').innerText()).includes('Creating game window'));
 await page.screenshot({path:path.join(report,'LAUNCH-DETAILS-1366.png')});
 await page.getByRole('button',{name:'Hide details',exact:true}).click();
 if(process.env.SPUDZWARE_VISUAL_WINDOW==='1'){
  await page.evaluate(()=>{window.__READY_FIXTURE__.windowVisible=true;});
  await page.getByRole('dialog',{name:'Minecraft started',exact:true}).waitFor();
  assert.equal(await page.locator('.launch-activity,.launch-phases .spin').count(),0);
  assert.equal(await page.locator('pre').count(),0);
  await page.screenshot({path:path.join(report,'LAUNCH-STARTED-1366.png')});
 }
 await page.setViewportSize({width:960,height:640});
 const dialog=await page.getByRole('dialog').boundingBox();assert(dialog.x>=0&&dialog.x+dialog.width<=960&&dialog.y>=0&&dialog.y+dialog.height<=640);
 await page.screenshot({path:path.join(report,'LAUNCH-CLEAN-960.png')});
 assert.deepEqual(errors,[]);
 result={status:'passed',scope:'Existing browser, disposable bridge, production components/styles; no real account, game, server or update access',sizes:['1366x900','960x640'],logsHiddenByDefault:true,windowObservedState:process.env.SPUDZWARE_VISUAL_WINDOW==='1',errors};
} finally {
 // The server owns this temporary browser process. Force-close only that process,
 // avoiding Edge background-mode shutdown delays and leaving personal windows alone.
 if(browserHost){
   const owned=browserHost.process();
   if(process.platform==='win32'&&owned.exitCode===null)spawnSync('taskkill',['/PID',String(owned.pid),'/T','/F'],{windowsHide:true,stdio:'ignore'});
   await Promise.race([browserHost.kill(),new Promise(resolve=>setTimeout(resolve,2000))]);
 }
 if(browser)await Promise.race([browser.close(),new Promise(resolve=>setTimeout(resolve,2000))]);
 if(server){server.closeAllConnections();server.close();}stop();
}
await writeFile(path.join(report,'VISUAL-CHECK.json'),JSON.stringify(result,null,2));console.log(JSON.stringify(result));
process.exit(0);
