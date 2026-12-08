import {build,stop} from 'esbuild';
import assert from 'node:assert/strict';
import {mkdtemp,rm,readFile,readdir} from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {pathToFileURL} from 'node:url';

if(!process.env.SPUDZWARE_JSDOM_PATH)throw Error('Set SPUDZWARE_JSDOM_PATH to jsdom/lib/api.js');
const {JSDOM}=await import(pathToFileURL(process.env.SPUDZWARE_JSDOM_PATH));
const dom=new JSDOM('<body></body>',{url:'https://launcher.test',pretendToBeVisual:true});
for(const key of ['window','document','navigator','HTMLElement','Event','MouseEvent'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.IS_REACT_ACT_ENVIRONMENT=true;
const channels=[],OriginalChannel=globalThis.MessageChannel;
globalThis.MessageChannel=class extends OriginalChannel{constructor(){super();channels.push(this);}};
const directory=await mkdtemp(path.join(os.tmpdir(),'spudz-polish-'));
await build({entryPoints:['tests/task3_dom_fixture.tsx'],bundle:true,platform:'node',format:'esm',jsx:'automatic',outfile:path.join(directory,'fixture.mjs'),define:{'import.meta.env.DEV':'false'},loader:{'.svg':'text','.png':'dataurl','.md':'text'},logLevel:'silent'});
const fixture=await import(pathToFileURL(path.join(directory,'fixture.mjs')));
try {
 const components=['prepare','java','minecraft','loader','libraries','natives','assets','configure','validate'].map((id,n)=>({id,name:id,status:n===0?'COMPLETE':n===1?'DOWNLOADING':'QUEUED',reused:false}));
 const active={id:'worker',action:'instance_install',instance_id:'i',status:'running',started:10,revision:5,cancellable:true,step:'Java runtime download',download_summary:{received:8192,known_total:32768,speed:4096,files_total:1,files_complete:0,reused_files:0},installation:{state:'DOWNLOADING',fingerprint:'f',current:'java',components}};
 const stopped={...active,status:'paused',revision:7,ended:20,installation:{...active.installation,state:'PAUSED'}};
 assert.equal(fixture.mergeTask(active,{...active,revision:4,status:'paused'}),active);
 assert.equal(fixture.taskSnapshot([stopped],[active],[active])[0],stopped);
 assert.equal(fixture.taskSnapshot([stopped],[],[active])[0],stopped);
 assert.equal(fixture.installStatus(undefined),'SYNCING PROGRESS');assert.equal(fixture.groupedOperations([{...stopped,id:'old'},active]).length,1);assert.equal(fixture.groupedOperations([{...stopped,id:'old'},active])[0],active);
 for(const [status,expected] of [['paused','PAUSED'],['cancelled','CANCELLED'],['interrupted','INTERRUPTED']])assert.equal(fixture.installStatus({...stopped,status}),expected);
 await fixture.render('runtime',active);await fixture.click('VIEW PROGRESS');
 let modal=document.querySelector('[role="dialog"]');assert(modal.textContent.includes('DOWNLOADING'));assert(!modal.textContent.includes('PAUSED'));assert(modal.textContent.includes('1 / 9'));assert(!modal.textContent.includes('0 / 9'));assert(modal.textContent.includes('Java runtime download'));
 await fixture.click('Pause');assert(fixture.calls().some(c=>c.action==='pause_task'&&c.payload.id==='worker'));
 await fixture.click('Cancel');assert(fixture.calls().some(c=>c.action==='cancel_task'&&c.payload.id==='worker'));
 await fixture.advance({...active,status:'cancelling',revision:6,control_requested:'pause'},false);assert(document.querySelector('[role="dialog"]').textContent.includes('PAUSING'));
 await fixture.advance(stopped,false);assert(document.querySelector('[role="dialog"]').textContent.includes('PAUSED'));assert(document.querySelector('[role="dialog"]').textContent.includes('Retry / Resume install'));
 console.log('PASS: actual installation modal shows live DOWNLOADING, 1/9 completed, current stage, Pause/Cancel worker API controls; PAUSING then PAUSED; stale task and bootstrap snapshots cannot regress worker state; missing snapshots never imply PAUSED.');
} finally {await fixture.close();dom.window.close();await rm(directory,{recursive:true,force:true});for(const channel of channels){channel.port1.close();channel.port2.close();}globalThis.MessageChannel=OriginalChannel;stop();}
