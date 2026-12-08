import {build,stop} from 'esbuild';import assert from 'node:assert/strict';
import {mkdir,writeFile} from 'node:fs/promises';import path from 'node:path';import {pathToFileURL} from 'node:url';
const {JSDOM}=await import(pathToFileURL(path.resolve('Build/desktop-hosting-test-tools/node_modules/jsdom/lib/api.js')));
const dom=new JSDOM('<body><div id="root"></div></body>',{url:'https://launcher.test',pretendToBeVisual:true});
for(const key of ['window','document','navigator','HTMLElement','Event','MouseEvent','KeyboardEvent'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.IS_REACT_ACT_ENVIRONMENT=true;const channels=[],original=globalThis.MessageChannel;
globalThis.MessageChannel=class extends original{constructor(){super();channels.push(this);}};
const file=path.resolve('Build/discord-presence/settings-test.mjs');await mkdir(path.dirname(file),{recursive:true});
await build({entryPoints:['tests/discord-presence0419-fixture.tsx'],bundle:true,platform:'node',format:'esm',define:{'import.meta.env.DEV':'false'},loader:{'.svg':'text'},banner:{js:`import {createRequire} from 'node:module';const require=createRequire(${JSON.stringify(path.resolve('package.json'))});`},external:['react','react/*','react-dom','react-dom/*'],jsx:'automatic',outfile:file,logLevel:'silent'});
const {act}=await import('react');let fixture;
try{
 await act(async()=>{fixture=await import(pathToFileURL(file));});
 const f=window.__DISCORD_FIXTURE__,row=[...document.querySelectorAll('.toggle-row')].find(e=>e.textContent.includes('Show SPUDZWARE on Discord'));
 const toggle=(row??[...document.querySelectorAll('[role="switch"]')].find(e=>e.parentElement.textContent.includes('Show SPUDZWARE on Discord'))?.parentElement)?.querySelector('[role="switch"]');
 assert(toggle,'Discord privacy toggle visible');assert.equal(toggle.getAttribute('aria-checked'),'true');
 await act(async()=>toggle.click());assert.equal(toggle.getAttribute('aria-checked'),'false');
 const save=[...document.querySelectorAll('button')].find(b=>b.textContent.includes('Save settings'));assert(save);await act(async()=>save.click());
 assert.equal(f.saved.discord_presence,false);assert.equal(f.saved.notifications,false);assert.equal(f.saved.microsoft_client_id,'preserve-public-client');assert.equal(f.saved.microsoft_authority,'consumers');
 await act(async()=>toggle.click());await act(async()=>save.click());assert.equal(f.saved.discord_presence,true);
 const result={status:'passed',checks:['Discord privacy setting appears enabled for the requested presence feature','Opt out and opt in save the actual settings payload','Unrelated preferences and Microsoft configuration are preserved'],realSettingsChanged:false};
 await writeFile('Reports/desktop-discord0419/SETTINGS-TEST.json',JSON.stringify(result,null,2));console.log(JSON.stringify(result));
}finally{if(fixture)await act(async()=>fixture.closeFixture());dom.window.close();for(const c of channels){c.port1.close();c.port2.close();}globalThis.MessageChannel=original;stop();}
