import {chromium} from 'playwright';
import {spawn} from 'node:child_process';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
const root=path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const server=spawn(process.execPath,['node_modules/vite/bin/vite.js','--host','127.0.0.1','--port','1429','--strictPort'],{cwd:root,stdio:'pipe'});let output='',browser;server.stdout.on('data',x=>output+=x);server.stderr.on('data',x=>output+=x);
try{
 for(let n=0;n<100&&!output.includes('127.0.0.1:1429');n++){if(server.exitCode!==null)throw Error(output);await new Promise(r=>setTimeout(r,100));}
 browser=await chromium.launch({executablePath:process.env.SPUDZWARE_BROWSER_PATH||undefined,headless:true,args:['--no-sandbox','--use-angle=swiftshader']});const page=await browser.newPage({viewport:{width:1440,height:1000}});
 await page.goto('http://127.0.0.1:1429/tests/quality-2026-10-10/quest-source-preview.html');await page.waitForFunction(()=>window.__PREVIEW_READY__||window.__PREVIEW_ERROR__);const error=await page.evaluate(()=>window.__PREVIEW_ERROR__);if(error)throw Error(error);
 for(const [name,file]of [['Home','home'],['Account','account'],['VR Versions','versions'],['Mod Manager','mods']]){await page.evaluate(name=>window.previewPage(name),name);await page.screenshot({path:path.join(root,`tests/quality-2026-10-10/screenshots/quest-${file}-source-preview.png`)});}
 console.log('PASS: actual exported Quest mesh / shader rendered with source panel layouts. Four source previews captured. This is not a headset or device test.');
}finally{await browser?.close();server.kill('SIGTERM');}
