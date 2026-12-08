import {build,stop} from 'esbuild';
import {chromium} from 'playwright';
import {createServer} from 'node:http';
import {readFile,writeFile,mkdir} from 'node:fs/promises';
import {existsSync} from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
const report=path.resolve('Reports/desktop-wide116');await mkdir(report,{recursive:true});
const bundle=await build({entryPoints:['tests/desktop-library110-fixture.tsx'],bundle:true,platform:'browser',format:'iife',jsx:'automatic',define:{'import.meta.env.DEV':'false','import.meta.env.PROD':'true'},loader:{'.png':'dataurl','.svg':'dataurl'},write:false,logLevel:'silent'});
const html='<!doctype html><html><head><meta charset="utf-8"><link rel="stylesheet" href="/styles.css"><link rel="stylesheet" href="/quality.css"><link rel="stylesheet" href="/desktop-library.css"></head><body><div id="root"></div><script src="/fixture.js"></script></body></html>';
const routes=new Map([['/',{type:'text/html',body:html}],['/fixture.js',{type:'text/javascript',body:bundle.outputFiles[0].contents}],...await Promise.all(['styles.css','quality.css','desktop-library.css'].map(async n=>['/'+n,{type:'text/css',body:await readFile('src/'+n)}])),['/fixture-image.svg',{type:'image/svg+xml',body:'<svg xmlns="http://www.w3.org/2000/svg" width="320" height="160"><path fill="#273c49" d="M0 0h320v160H0z"/><path fill="#417761" d="M0 130 60 70 100 100 180 30 320 150v10H0z"/></svg>'}]]);
let server,host,browser;const errors=[],checks=[];
try{
 server=createServer((req,res)=>{const item=routes.get(new URL(req.url,'http://127.0.0.1').pathname);res.writeHead(item?200:404,{'Content-Type':item?.type??'text/plain'});res.end(item?.body??'Not found');});await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const executablePath=[process.env.SPUDZWARE_BROWSER_PATH,chromium.executablePath(),'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(p=>p&&existsSync(p));assert(executablePath);
 host=await chromium.launchServer({executablePath,headless:true,args:['--disable-gpu']});browser=await chromium.connect(host.wsEndpoint());
 const page=await browser.newPage({viewport:{width:1920,height:1000},reducedMotion:'reduce'});page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());
 await page.goto('http://127.0.0.1:'+server.address().port+'/');await page.getByRole('button',{name:'Resume world',exact:true}).waitFor();
 for(const width of [1280,1920,2560,3440])for(const zoom of [1,1.25,1.5])for(const collapsed of [false,true]){
   await page.setViewportSize({width:Math.round(width/zoom),height:Math.round(1080/zoom)});
   const toggle=page.getByRole('button',{name:collapsed?'Collapse navigation':'Expand navigation',exact:true});if(await toggle.count())await toggle.click();
   const geometry=await page.evaluate(()=>{
     const box=s=>{const r=document.querySelector(s).getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height,right:r.right};};
     const page=document.querySelector('.page-content');return {home:box('.launcher-home'),workspace:box('.main-scroll'),page:box('.page-content'),scroll:page.scrollWidth,pageWidth:page.clientWidth,viewport:innerWidth};
   });
   assert(geometry.home.x>=geometry.workspace.x,JSON.stringify(geometry));assert(geometry.home.right<=geometry.workspace.right+1,JSON.stringify(geometry));
   assert(geometry.scroll<=geometry.pageWidth+1,`Home overflows at ${width}/${zoom}/${collapsed}: ${JSON.stringify(geometry)}`);
   assert(geometry.home.w>=geometry.workspace.w*.78,'Home still has excessive nested gutters: '+JSON.stringify(geometry));
   const play=page.getByRole('button',{name:'PLAY',exact:true});await play.scrollIntoViewIfNeeded();const bounds=await play.boundingBox();assert(bounds.x>=geometry.workspace.x&&bounds.x+bounds.width<=geometry.viewport+1);assert(bounds.height>=40);
   checks.push({width,zoom,collapsed,geometry});
   if(zoom===1&&!collapsed){await page.locator('.main-scroll').evaluate(v=>v.scrollTop=0);await page.screenshot({path:path.join(report,`HOME-${width}.png`),fullPage:false});}
 }
 assert.equal(await page.evaluate(()=>window.__LIBRARY_FIXTURE__.calls.some(c=>c.action==='launch')),false,'Layout checks must never launch Minecraft');assert.deepEqual(errors,[]);
 await writeFile(path.join(report,'RESPONSIVE-RESULTS.json'),JSON.stringify({passed:checks.length,checks,errors,isolatedFixture:true,gameLaunched:false},null,2));console.log(JSON.stringify({passed:checks.length,errors}));
}finally{await browser?.close();await host?.close();await new Promise(r=>server?server.close(r):r());stop();}
