import {build,stop} from 'esbuild';
import assert from 'node:assert/strict';
import {readFile,mkdir,writeFile} from 'node:fs/promises';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
const root=path.resolve('.'),report=path.resolve(process.env.SPUDZWARE_REPORT_DIR??path.join(root,'Reports/desktop-library110'));
const version=JSON.parse(await readFile('package.json','utf8')).version;
const {JSDOM}=await import(pathToFileURL(path.join(root,'Build/desktop-hosting-test-tools/node_modules/jsdom/lib/api.js')));
const dom=new JSDOM('<body><div id="root"></div></body>',{url:'https://launcher.test',pretendToBeVisual:true});
for(const key of ['window','document','navigator','HTMLElement','Event','MouseEvent','KeyboardEvent'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.IS_REACT_ACT_ENVIRONMENT=true;
const original=globalThis.MessageChannel,channels=[];
globalThis.MessageChannel=class extends original{constructor(){super();channels.push(this);}};
const file=path.join(root,'Build/desktop-library110/about-test.mjs');await mkdir(path.dirname(file),{recursive:true});
await build({entryPoints:['tests/windows-public-1000-fixture.tsx'],bundle:true,platform:'node',format:'esm',define:{'import.meta.env.DEV':'false'},loader:{'.svg':'text','.png':'dataurl'},banner:{js:`import {createRequire} from 'node:module';const require=createRequire(${JSON.stringify(path.join(root,'package.json'))});`},external:['react','react/*','react-dom','react-dom/*'],jsx:'automatic',outfile:file,logLevel:'silent'});
const {act}=await import('react');let fixture;const checks=[];
try{
  fixture=await import(pathToFileURL(file));
  await act(async()=>fixture.renderRelease(version));
  assert(document.querySelector('.about-brand').textContent.includes(`Version ${version} · Stable release`));
  assert.doesNotMatch(document.querySelector('.about-brand').textContent,/Development/);
  checks.push(`Production About reports ${version} Stable release instead of the old development label`);
  assert.deepEqual([...document.querySelectorAll('select[aria-label="Update channel"] option')].map(o=>o.value),['stable','beta']);
  assert.match(document.body.textContent,/Stable updates are required before Play/);
  checks.push('Only Stable and opt-in Beta are offered; mandatory Stable update wording is retained');
  await act(async()=>fixture.renderRelease('1.0.1-beta.1'));
  assert.match(document.querySelector('.about-brand').textContent,/Beta release/);
  checks.push('A Beta version does not claim to be Stable');
  await act(async()=>fixture.renderRelease(version,'Advanced'));
  assert.doesNotMatch(document.body.textContent,/Enable development override|Publisher configuration, development/);
  checks.push('A saved detailed-log preference cannot expose Microsoft developer registration in production');
  assert(window.__PUBLIC_RELEASE_CALLS__.every(action=>action==='launcher_update_status'));
  const notes=JSON.parse(await readFile('src/lib/release-notes.json','utf8'));
  assert.equal(notes.version,version);assert(notes.notes.trim().length>0);
  checks.push('Bundled public release notes match the exact release version');
  const result={status:'passed',checks,realSettingsOrAccountsAccessed:false,uploadedOrPublished:false};
  await writeFile(path.join(report,'PUBLIC-UI-CHECKS.json'),JSON.stringify(result,null,2));console.log(JSON.stringify(result));
}finally{
  if(fixture)await act(async()=>fixture.closeFixture());
  dom.window.close();for(const c of channels){c.port1.close();c.port2.close();}
  globalThis.MessageChannel=original;stop();
}
