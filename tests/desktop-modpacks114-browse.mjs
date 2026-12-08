import {build,stop} from 'esbuild';
import {chromium} from 'playwright';
import {createServer} from 'node:http';
import {existsSync} from 'node:fs';
import {readFile,writeFile,mkdir} from 'node:fs/promises';
import path from 'node:path';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
const root=path.resolve('.'),report=path.join(root,'Reports/desktop-modpacks114/browse-regression');await mkdir(report,{recursive:true});
const compiled=await build({entryPoints:['tests/desktop-browse113-fixture.tsx'],bundle:true,platform:'browser',format:'iife',jsx:'automatic',write:false,logLevel:'silent',define:{'import.meta.env.DEV':'false'},loader:{'.svg':'dataurl','.png':'dataurl','.jpg':'dataurl','.md':'text'}});
const html='<!doctype html><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1"><link rel="stylesheet" href="/styles.css"><link rel="stylesheet" href="/quality.css"><title>Discover fixture</title><div id="root"></div><script src="/fixture.js"></script>';
const routes=new Map([['/',{type:'text/html',data:html}],['/fixture.js',{type:'text/javascript',data:compiled.outputFiles[0].contents}],['/styles.css',{type:'text/css',data:await readFile('src/styles.css')}],['/quality.css',{type:'text/css',data:await readFile('src/quality.css')}]]);
let server,host,browser;const errors=[],checks=[];
try{
 server=createServer((req,res)=>{const item=routes.get(new URL(req.url,'http://127.0.0.1').pathname);res.writeHead(item?200:404,{'Content-Type':item?.type??'text/plain'});res.end(item?.data??'Not found');});await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const executablePath=[chromium.executablePath(),'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(existsSync);assert(executablePath);
 host=await chromium.launchServer({executablePath,headless:true});browser=await chromium.connect(host.wsEndpoint());const page=await browser.newPage({viewport:{width:1280,height:900},reducedMotion:'reduce'});
 page.on('pageerror',e=>errors.push(e.message));await page.route('**/*',r=>new URL(r.request().url()).hostname==='127.0.0.1'?r.continue():r.abort());
 await page.goto(`http://127.0.0.1:${server.address().port}/`);
 const f=()=>page.evaluate(()=>window.__BROWSE_FIXTURE__.calls);
 const filter=page.getByRole('combobox',{name:'Filter for instance',exact:true});
 const card=name=>page.locator('.project-card').filter({has:page.getByRole('heading',{name,exact:true})});
 const dialog=()=>page.getByRole('dialog');
 const close=()=>page.getByRole('button',{name:'Close dialog',exact:true}).click();
 const choose=async name=>{await card(name).click();await dialog().getByRole('button',{name:/^(Install…|Review installation|Install to another instance…|Installed|Install modpack)$/}).waitFor();};
 const waitSearch=async (minecraft,offset=0)=>page.waitForFunction(({minecraft,offset})=>{const calls=window.__BROWSE_FIXTURE__.calls.filter(c=>c.action==='search');const p=calls[calls.length-1]?.payload;return p&&p.minecraft===minecraft&&p.offset===offset;},{minecraft,offset});
 await card('Orbit Tools').waitFor();assert.equal(await filter.inputValue(),'');await waitSearch(undefined);
 assert.equal((await f()).filter(c=>c.action==='search').at(-1).payload.loader,undefined);
 await page.getByRole('button',{name:'Next',exact:true}).click();await waitSearch(undefined,24);
 await filter.selectOption('beta');await waitSearch('1.21.1');assert.equal((await f()).filter(c=>c.action==='search').at(-1).payload.loader,'forge');
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.selected='beta';window.__BROWSE_FIXTURE__.render();});
 await filter.selectOption('');await waitSearch(undefined);
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.selected='alpha';window.__BROWSE_FIXTURE__.render();});assert.equal(await filter.inputValue(),'');
 checks.push('Browsing starts unfiltered despite a Home selection; explicit instance filter changes version/loader and resets pagination; clearing it restores all versions.');
 await page.screenshot({path:path.join(report,'BROWSE-NO-FILTER-1280.png'),fullPage:true});

 await choose('Orbit Tools');assert.equal(await dialog().getByRole('combobox',{name:'Install into',exact:true}).inputValue(),'');
 assert.equal((await f()).filter(c=>c.action==='project_versions').at(-1).payload.minecraft,undefined);
 await dialog().getByRole('button',{name:'Install…',exact:true}).click();await page.getByRole('dialog',{name:'Choose an instance',exact:true}).waitFor();
 assert.equal(await dialog().getByRole('combobox').inputValue(),'');assert(await dialog().getByRole('button',{name:'Review installation',exact:true}).isDisabled());
 assert.equal(await dialog().locator('option[value="draft"]').count(),0);
 await dialog().getByRole('button',{name:'Cancel',exact:true}).click();await close();
 assert.equal((await f()).filter(c=>c.action==='mod_plan'||c.action==='install_mod_plan').length,0);
 checks.push('Unfiltered Install asks for an explicit ready instance; cancel creates no plan or download and never silently uses Home.');

 await filter.selectOption('alpha');await waitSearch('26.3');await choose('Orbit Tools');
 assert.equal(await dialog().getByRole('combobox',{name:'Install into',exact:true}).inputValue(),'alpha');
 await dialog().getByRole('button',{name:'Review installation',exact:true}).click();await page.getByRole('dialog',{name:'Good things work better together.',exact:true}).waitFor();
 assert.match(await dialog().locator('.dialog-intro').innerText(),/Alpha/);
 await dialog().getByRole('button',{name:'Cancel',exact:true}).click();await close();
 checks.push('Explicit browse filter preselects its target and compatible release; dependency review still requires approval.');

 await filter.selectOption('');await waitSearch(undefined);await choose('Orbit Tools');await dialog().getByRole('button',{name:'Install…',exact:true}).click();
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.holdVersions=true;});await dialog().getByRole('combobox').selectOption('beta');
 await page.waitForFunction(()=>window.__BROWSE_FIXTURE__.pendingVersions.length===1);assert(await dialog().getByRole('button',{name:'Review installation',exact:true}).isDisabled());
 await page.screenshot({path:path.join(report,'CHOOSE-INSTANCE-1280.png')});
 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.holdVersions=false;f.pendingVersions.splice(0).forEach(resolve=>resolve());});
 await dialog().getByRole('button',{name:'Review installation',exact:true}).click();await page.getByRole('dialog',{name:'Good things work better together.',exact:true}).waitFor();
 const prepared=(await f()).filter(c=>c.action==='mod_plan').at(-1);assert.equal(prepared.payload.id,'beta');assert.equal(prepared.payload.version_id,'fixture-mod-beta');
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.holdInstall=true;});
 await dialog().getByRole('button',{name:'Install file',exact:true}).evaluate(button=>{button.click();button.click();});
 await dialog().getByRole('button',{name:'Installing…',exact:true}).waitFor();assert(await dialog().getByRole('button',{name:'Cancel',exact:true}).isDisabled());assert(await dialog().getByRole('button',{name:'Close dialog',exact:true}).isDisabled());
 assert.equal((await f()).filter(c=>c.action==='install_mod_plan').length,1);assert.equal(await page.locator('.project-install-success').count(),0);
 await page.screenshot({path:path.join(report,'INSTALLING-1280.png')});
 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.holdInstall=false;f.pendingInstall();});
 await dialog().getByRole('button',{name:'Installed',exact:true}).waitFor();assert(await dialog().getByRole('button',{name:'Installed',exact:true}).isDisabled());assert.match(await dialog().getByRole('status').innerText(),/Installed in Beta/);
 await page.screenshot({path:path.join(report,'INSTALLED-1280.png')});
 await page.setViewportSize({width:960,height:640});const bounds=await dialog().boundingBox();assert(bounds.x>=0&&bounds.y>=0&&bounds.x+bounds.width<=960&&bounds.y+bounds.height<=640);await page.screenshot({path:path.join(report,'INSTALLED-960.png')});await page.setViewportSize({width:1280,height:900});
 await dialog().getByRole('button',{name:'Done',exact:true}).click();assert.equal(await card('Orbit Tools').locator('.project-installed-badge').count(),1);
 assert.equal(await filter.inputValue(),'');assert.equal(await page.evaluate(()=>window.__BROWSE_FIXTURE__.selected),'alpha');
 checks.push('Target choice awaits fresh compatible releases; exact target/version reaches review; download keeps review busy; double-click sends one install; success shows Installed and never changes browse filter/Home.');

 await choose('Orbit Tools');assert.match(await dialog().getByRole('status').innerText(),/Beta/);
 await dialog().getByRole('button',{name:'Install to another instance…',exact:true}).click();await dialog().getByRole('combobox').selectOption('beta');
 await dialog().getByRole('button',{name:'Installed',exact:true}).waitFor();assert(await dialog().getByRole('button',{name:'Installed',exact:true}).isDisabled());
 await dialog().getByRole('combobox').selectOption('alpha');await dialog().getByRole('button',{name:'Review installation',exact:true}).click();await dialog().getByRole('button',{name:'Cancel',exact:true}).click();await close();
 await filter.selectOption('alpha');await waitSearch('26.3');assert.equal(await card('Orbit Tools').locator('.project-installed-badge').count(),0);
 await filter.selectOption('beta');await waitSearch('1.21.1');assert.equal(await card('Orbit Tools').locator('.project-installed-badge').count(),1);
 checks.push('Installed state survives closing/reopening, is scoped to each instance, and permits a separate installation elsewhere without repeating the same one.');

 await choose('Orbit Tools');await dialog().getByRole('combobox',{name:'Compatible release',exact:true}).selectOption('fixture-mod-beta-old');
 await dialog().getByRole('button',{name:'Review version change',exact:true}).click();
 assert.equal((await f()).filter(c=>c.action==='mod_plan').at(-1).payload.version_id,'fixture-mod-beta-old');
 await dialog().getByRole('button',{name:'Cancel',exact:true}).click();await dialog().getByRole('combobox',{name:'Compatible release',exact:true}).selectOption('fixture-mod-beta');
 assert(await dialog().getByRole('button',{name:'Installed',exact:true}).isDisabled());await dialog().getByRole('button',{name:'Done',exact:true}).click();
 checks.push('Installed blocks repeats of the same release while an explicitly different release still opens a reviewed version change; cancelling preserves the existing release.');

 await filter.selectOption('');await waitSearch(undefined);await choose('Other Tools');await dialog().getByRole('button',{name:'Install…',exact:true}).click();await dialog().getByRole('combobox').selectOption('alpha');await dialog().getByRole('button',{name:'Review installation',exact:true}).click();
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.failInstall=true;});await dialog().getByRole('button',{name:'Install file',exact:true}).click();await dialog().getByText('Installation didn’t finish.',{exact:false}).waitFor();
 assert.equal(await page.locator('.project-install-success').count(),0);assert(await dialog().getByRole('button',{name:'Install file',exact:true}).isEnabled());
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.failInstall=false;});await dialog().getByRole('button',{name:'Install file',exact:true}).click();await dialog().getByRole('button',{name:'Installed',exact:true}).waitFor();await dialog().getByRole('button',{name:'Done',exact:true}).click();
 checks.push('Failed downloads stay in review with a retry and no false Installed state; retry succeeds before showing Installed.');

 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.instances.find(i=>i.id==='beta').mods[0].enabled=false;f.refresh();f.remount();});await card('Orbit Tools').waitFor();assert.equal(await filter.inputValue(),'');
 await filter.selectOption('beta');await waitSearch('1.21.1');await choose('Orbit Tools');assert.match(await dialog().getByRole('status').innerText(),/currently disabled/);await close();
 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.instances.find(i=>i.id==='beta').mods=[];f.refresh();});await page.waitForFunction(()=>!Array.from(document.querySelectorAll('.project-card')).find(c=>c.querySelector('h3')?.textContent==='Orbit Tools')?.querySelector('.project-installed-badge'));
 checks.push('A new visit starts unfiltered; disabled mods remain Installed with their disabled status; a refreshed removal clears the badge.');

 await filter.selectOption('');await waitSearch(undefined);await choose('Orbit Tools');await dialog().getByRole('button',{name:'Install…',exact:true}).click();
 await page.evaluate(()=>{window.__BROWSE_FIXTURE__.noVersionsFor='beta';});await dialog().getByRole('combobox').selectOption('beta');await dialog().getByText('No compatible release is available',{exact:false}).waitFor();assert(await dialog().getByRole('button',{name:'Review installation',exact:true}).isDisabled());await dialog().getByRole('button',{name:'Cancel',exact:true}).click();await close();await page.evaluate(()=>{window.__BROWSE_FIXTURE__.noVersionsFor='';});
 checks.push('Unavailable compatible releases block installation for that target; browsing without filters never bypasses compatibility review.');

 for(const [tab,name] of [['Resources','Calm Textures'],['Shaders','Soft Light']]){
   await page.getByRole('button',{name:tab,exact:true}).click();await choose(name);assert.equal(await dialog().getByRole('combobox',{name:'Install into',exact:true}).inputValue(),'');
   await dialog().getByRole('button',{name:'Install…',exact:true}).click();await dialog().getByRole('combobox').selectOption('alpha');await dialog().getByRole('button',{name:'Review installation',exact:true}).waitFor();
   const versions=(await f()).filter(c=>c.action==='project_versions').at(-1);assert.equal(versions.payload.minecraft,'26.3');assert.equal(versions.payload.loader,undefined);
   await dialog().getByRole('button',{name:'Cancel',exact:true}).click();await close();
 }
 await page.getByRole('button',{name:'Modpacks',exact:true}).click();await choose('Valley Pack');assert.equal(await dialog().getByRole('combobox',{name:'Install into',exact:true}).count(),0);await dialog().getByRole('button',{name:'Install modpack',exact:true}).click();await page.waitForFunction(()=>window.__BROWSE_FIXTURE__.imports.length===1);
 checks.push('Resources/shaders also choose a target without an automatic loader filter; modpacks retain their separate preview/import path.');

 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.instances=[];f.refresh();f.remount();});await choose('Orbit Tools');await dialog().getByRole('button',{name:'Install…',exact:true}).click();await dialog().getByRole('button',{name:'Create instance',exact:true}).click();assert.equal(await page.evaluate(()=>window.__BROWSE_FIXTURE__.created),1);
 checks.push('With no ready instance, the chooser explains the requirement and offers Create instance without downloading.');

 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.instances=structuredClone(f.original);f.dropReload=true;f.refresh();f.remount();});await choose('Orbit Tools');await dialog().getByRole('button',{name:'Install…',exact:true}).click();await dialog().getByRole('combobox').selectOption('alpha');await dialog().getByRole('button',{name:'Review installation',exact:true}).click();await dialog().getByRole('button',{name:'Install file',exact:true}).click();await dialog().getByRole('button',{name:'Installed',exact:true}).waitFor();await dialog().getByRole('button',{name:'Done',exact:true}).click();assert.equal(await card('Orbit Tools').locator('.project-installed-badge').count(),1);
 checks.push('Confirmed install response shows immediate success and a card badge even when a bootstrap refresh has not yet reflected the installed content.');

 await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.dropReload=false;f.holdInstall=true;f.view='review';f.render();});await page.getByRole('dialog',{name:'Good things work better together.',exact:true}).waitFor();await dialog().getByRole('button',{name:'Install file',exact:true}).click();await dialog().getByRole('button',{name:'Installing…',exact:true}).waitFor();await page.evaluate(()=>{const f=window.__BROWSE_FIXTURE__;f.holdInstall=false;f.pendingInstall();});await page.waitForFunction(()=>document.querySelectorAll('[role=dialog]').length===0);
 checks.push('Shared installed-mod manager review also stays open during work and closes only after successful completion.');

 assert.deepEqual(errors,[]);
 const result={status:'passed',checks,scenarioCount:checks.length,errors,scope:'Production Discover/ProjectDetail/ModReview, disposable bridge and local browser; no real accounts/files/downloads/servers accessed',installedToRealInstance:false,gameStarted:false,published:false};
 await writeFile(path.join(report,'UI-TESTS.json'),JSON.stringify(result,null,2));console.log(JSON.stringify(result));
}finally{
 if(host){const owned=host.process();if(process.platform==='win32'&&owned.exitCode===null)spawnSync('taskkill',['/PID',String(owned.pid),'/T','/F'],{windowsHide:true,stdio:'ignore'});await Promise.race([host.kill(),new Promise(resolve=>setTimeout(resolve,2000))]);}
 if(browser)await Promise.race([browser.close(),new Promise(resolve=>setTimeout(resolve,2000))]);if(server){server.closeAllConnections();server.close();}stop();
}
