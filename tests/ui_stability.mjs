import {chromium} from 'playwright';
import {spawn} from 'node:child_process';
import {mkdir,writeFile,readFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
const root=process.cwd(),results=[];await mkdir('tests/artifacts',{recursive:true});
const server=spawn(process.execPath,['node_modules/vite/bin/vite.js','--host','127.0.0.1','--port','1421','--strictPort'],{cwd:root,stdio:'pipe'});
const preview=spawn(process.execPath,['node_modules/vite/bin/vite.js','preview','--host','127.0.0.1','--port','1422','--strictPort'],{cwd:root,stdio:'pipe'});
let output='',prodOutput='';server.stdout.on('data',d=>output+=d);preview.stdout.on('data',d=>prodOutput+=d);let browser;
try{
 for(let n=0;n<100&&(!output.includes('1421')||!prodOutput.includes('1422'));n++)await new Promise(r=>setTimeout(r,100));
 browser=await chromium.launch({executablePath:process.env.SPUDZWARE_BROWSER_PATH,headless:true,args:['--no-sandbox']});
 const page=await browser.newPage();
 await page.goto('http://127.0.0.1:1421',{waitUntil:'networkidle'});
 for(const mode of ['render','rejection','window']){
  await page.evaluate(mode=>window.__SPUDZWARE_FAULTS__(mode),mode);
  await page.getByRole('heading',{name:'The launcher hit a problem.'}).waitFor();
  assert.equal(await page.locator('details[open]').count(),0);
  assert.equal(await page.getByRole('button',{name:'Return Home'}).count(),1);
  assert.equal(await page.getByRole('button',{name:'Reload Page'}).count(),1);
  await page.screenshot({path:`tests/artifacts/recovery-${mode}.png`});
  await page.getByRole('button',{name:'Return Home'}).click();
  await page.getByRole('heading',{name:'Make yourself at home.'}).waitFor();
  results.push({check:`Actual ${mode} failure reaches branded recovery and returns Home`,status:'passed'});
 }
 await page.goto('http://127.0.0.1:1422',{waitUntil:'networkidle'});
 assert.equal(await page.evaluate(()=>typeof window.__SPUDZWARE_FAULTS__),'undefined');
 results.push({check:'Development fault injection is absent from the production interface',status:'passed'});
 await page.route('**/assets/index-*.js',route=>route.abort());
 await page.reload({waitUntil:'domcontentloaded'});
 await page.getByRole('heading',{name:'The interface couldn’t load.'}).waitFor();
 assert.equal(await page.getByRole('button',{name:'Reload Launcher'}).isVisible(),true);
 await page.screenshot({path:'tests/artifacts/module-load-recovery.png'});
 results.push({check:'A missing production JavaScript asset keeps a visible boot recovery screen',status:'passed'});
 await writeFile('tests/v02-ui-stability-results.json',JSON.stringify({tested_at:new Date().toISOString(),status:'passed',checks:results},null,2));
 console.log(JSON.stringify(results,null,2));
}catch(error){await writeFile('tests/v02-ui-stability-results.json',JSON.stringify({tested_at:new Date().toISOString(),status:'failed',checks:results,error:String(error)},null,2));throw error;}finally{await browser?.close();server.kill('SIGTERM');preview.kill('SIGTERM');}
