import {build,stop} from 'esbuild';
import assert from 'node:assert/strict';
import {mkdtemp,rm,writeFile} from 'node:fs/promises';
import path from 'node:path';import {pathToFileURL} from 'node:url';
const {JSDOM}=await import(pathToFileURL(path.resolve('Build/desktop-hosting-test-tools/node_modules/jsdom/lib/api.js')));
const dom=new JSDOM('<body><div id="root"></div></body>',{url:'https://launcher.test',pretendToBeVisual:true});
for(const key of ['window','document','navigator','HTMLElement','Event','MouseEvent'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.IS_REACT_ACT_ENVIRONMENT=true;
const channels=[];const NativeChannel=globalThis.MessageChannel;globalThis.MessageChannel=class extends NativeChannel{constructor(){super();channels.push(this);}};
const parent=path.resolve('Build'),dir=await mkdtemp(path.join(parent,'mod-import-dom-'));assert.equal(path.dirname(dir),parent);
await build({entryPoints:['tests/services-ui-fixture.tsx'],bundle:true,platform:'node',format:'esm',banner:{js:`import {createRequire} from 'node:module';const require=createRequire(${JSON.stringify(path.resolve('package.json'))});`},external:['react','react/*','react-dom','react-dom/*'],jsx:'automatic',loader:{'.png':'dataurl'},outfile:path.join(dir,'fixture.mjs'),logLevel:'silent'});
const {act}=await import('react');let fixture;const checks=[];
const button=(text)=>[...document.querySelectorAll('button')].find(b=>b.textContent.trim()===text);
const dialogButton=(text)=>[...document.querySelector('[role="dialog"]').querySelectorAll('button')].find(b=>b.textContent.trim()===text);
const click=async(text)=>{const b=button(text);assert(b,text);await act(async()=>b.click());};
try{
 await act(async()=>{fixture=await import(pathToFileURL(path.join(dir,'fixture.mjs')));});
 await click('Review mod');assert(dialogButton('Install uploaded mod').disabled);await act(async()=>document.querySelector('[role="dialog"] input[type=checkbox]').click());assert(!dialogButton('Install uploaded mod').disabled);await click('Install uploaded mod');assert.equal(window.__SERVICES_FIXTURE__.imports.at(-1).confirmed,true);checks.push('Unknown compatibility needs acknowledgement before import');
 await click('Review wrongmod');assert(button('Create 1.21.1 / fabric instance'));await click('Create 1.21.1 / fabric instance');assert(window.__SERVICES_FIXTURE__.imports.at(-1).createProfile);await act(async()=>document.querySelector('[role="dialog"] input[type=checkbox]').click());assert(!dialogButton('Install uploaded mod').disabled);await click('Cancel');checks.push('Version mismatch offers a separate compatible instance and preserves explicit local-copy override');
 await click('Review collision');await act(async()=>document.querySelector('[role="dialog"] input[type=checkbox]').click());assert(dialogButton('Install uploaded mod').disabled);await click('Cancel');checks.push('Existing filename cannot be overwritten by accepting compatibility warnings');
 await click('Review dependencies');assert(document.body.textContent.includes('Fabric API'));assert(!dialogButton('Install uploaded mod').disabled);await click('Install uploaded mod');assert.equal(window.__SERVICES_FIXTURE__.imports.at(-1).plans[0].root_project,'fabric-api');checks.push('Automatic dependency review submits the exact reviewed plan');
 await click('Review missing');assert(dialogButton('Create new instance & import').disabled);await click('Cancel');checks.push('Incomplete modpack sources remain explicit rather than reported successfully installed');
 const report={status:'passed',scope:'Production React components in isolated DOM with a fake native bridge',checks};await writeFile('Reports/desktop-mod-import0411/IMPORT-DOM-TESTS.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report,null,2));
}finally{if(fixture)await act(async()=>fixture.closeFixture());dom.window.close();assert.equal(path.dirname(path.resolve(dir)),parent);await rm(dir,{recursive:true,force:true});for(const channel of channels){channel.port1.close();channel.port2.close();}globalThis.MessageChannel=NativeChannel;stop();}
