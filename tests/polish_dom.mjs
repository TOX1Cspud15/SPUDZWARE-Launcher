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
await build({entryPoints:['tests/polish_fixture.tsx'],bundle:true,platform:'node',format:'esm',jsx:'automatic',outfile:path.join(directory,'fixture.mjs'),define:{'import.meta.env.DEV':'false'},loader:{'.svg':'text','.png':'dataurl','.md':'text'},logLevel:'silent'});
const fixture=await import(pathToFileURL(path.join(directory,'fixture.mjs')));
try{
  await fixture.render('advanced');
  for(const text of ['Microsoft Authentication Setup','Application Client ID','Publisher Client ID','Browser PKCE','Configuration source'])assert(!document.body.textContent.includes(text));
  assert(!fixture.recorded().some(c=>c.action.startsWith('microsoft_')));
  await fixture.render('signin',false);assert(!document.body.textContent.includes('Open Microsoft Setup'));assert(document.body.textContent.includes('Check for a launcher update'));
  await fixture.render('signin');await fixture.click('Sign in with Microsoft');assert(document.body.textContent.includes('Account ready to play'));assert(fixture.recorded().some(c=>c.action==='auth_browser_login'));
  await fixture.render('accounts');assert(document.querySelector('.account-list img[alt="Player_1 avatar"]'));assert(!document.querySelector('.account-list').textContent.includes('ms-stable-account'));assert(document.querySelector('.account-list').textContent.includes('12345678-1234-4123-8123-123456789abc'));
  await fixture.render('artwork');
  for(const [label,id] of [['Meadow','meadow'],['Violet Peaks','twilight'],['Ember Mesa','mesa'],['Frozen Valley','frost'],['Vanilla','vanilla'],['Fabric','fabric'],['Forge','forge'],['NeoForge','neoforge'],['Quilt','quilt'],['Survival','survival'],['Creative','creative'],['Modded','modded'],['Shaders','shaders'],['VR','vr'],['Technical','technical']]){
    await fixture.click(label);assert(fixture.recorded().some(c=>c.action==='instance_image_set'&&c.payload.mode===`builtin:${id}`));
    assert.equal(document.querySelector('[aria-pressed="true"]').textContent,label);
  }
  await fixture.click('Upload image');assert(fixture.recorded().some(c=>c.payload.mode==='custom'&&c.payload.path==='/fixtures/custom.png'));
  await fixture.click('Use modpack artwork');assert(fixture.recorded().some(c=>c.payload.mode==='pack'));
  await fixture.click('Reset to default');assert(fixture.recorded().some(c=>c.payload.mode==='reset'));assert(!document.querySelector('[aria-pressed="true"]'));
  const scripts=(await readdir('dist/assets')).filter(n=>n.endsWith('.js'));const compiled=(await Promise.all(scripts.map(n=>readFile(path.join('dist/assets',n),'utf8')))).join('\n');
  for(const text of ['Application Client ID','Publisher Client ID','Microsoft Authentication Setup','Save Development Configuration'])assert(!compiled.includes(text),`Publisher setup leaked into production bundle: ${text}`);
  console.log('PASS: production setup hidden despite all saved developer flags; normal sign-in preserved; real profile UUID/avatar in account list; all fifteen built-in selectors and upload/pack/reset actions; publisher component absent from actual production JS.');
}finally{
  await fixture.close();dom.window.close();await rm(directory,{recursive:true,force:true});
  for(const channel of channels){channel.port1.close();channel.port2.close();}globalThis.MessageChannel=OriginalChannel;stop();
}
