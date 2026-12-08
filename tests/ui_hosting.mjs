import { chromium } from "playwright";
import { spawn } from "node:child_process";
import { writeFile } from "node:fs/promises";
import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import path from "node:path";
const root=path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const preview=spawn(process.execPath,["node_modules/vite/bin/vite.js","preview","--host","127.0.0.1","--port","1423","--strictPort"],{cwd:root,stdio:"pipe"});
let output="";preview.stdout.on("data",x=>output+=x);preview.stderr.on("data",x=>output+=x);
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms));
const checks=[];let browser;
function pass(check){checks.push({check,status:"passed"});}
try{
  for(let n=0;n<100&&!output.includes("127.0.0.1:1423");n++){if(preview.exitCode!==null)throw new Error(output);await wait(100);}
  browser=await chromium.launch({executablePath:process.env.SPUDZWARE_BROWSER_PATH||undefined,headless:true,args:["--no-sandbox"]});
  const page=await browser.newPage({viewport:{width:1366,height:900}});
  const errors=[];page.on("pageerror",e=>errors.push(e.message));
  await page.goto("http://127.0.0.1:1423",{waitUntil:"networkidle"});
  const nav=page.getByRole("navigation",{name:"Main navigation"});
  await nav.getByRole("button",{name:"Servers",exact:true}).click();
  assert.equal(await page.locator("h1").innerText(),"Your people. Your places.");
  await page.getByRole("tab",{name:"Local Hosting",exact:true}).click();
  assert.equal(await page.locator("h1").innerText(),"A world worth sharing.");
  assert.match(await page.locator(".local-hosting").innerText(),/Open the desktop launcher/);
  assert.equal(await page.getByRole("button",{name:"Connect SPUDZWARE Account",exact:true}).isDisabled(),true);
  assert.equal(await page.getByRole("button",{name:"New hosted server",exact:true}).isDisabled(),true);
  assert.equal(await page.locator(".local-host-card").count(),0);
  pass("Hosting tab displays desktop-only services without fabricated servers");
  await page.getByRole("tab",{name:"Saved Servers",exact:true}).click();
  assert.equal(await page.locator("h1").innerText(),"Your people. Your places.");
  assert.equal(await page.getByRole("button",{name:"Add server",exact:true}).count(),1);
  pass("Saved Servers and original add action preserved");
  await nav.getByRole("button",{name:"Settings",exact:true}).click();
  const categories=page.getByRole("navigation",{name:"Settings categories"});
  await categories.getByRole("button",{name:"Accounts",exact:true}).click();
  assert.equal(await page.getByRole("button",{name:"Microsoft Authentication Setup",exact:true}).count(),0);
  assert.equal(await page.getByRole("button",{name:"Connect SPUDZWARE Account",exact:true}).count(),1);
  pass("Microsoft account status and separate SPUDZWARE account controls coexist");
  await categories.getByRole("button",{name:"Advanced",exact:true}).click();
  await page.getByRole("heading",{name:"Microsoft Authentication Setup",exact:true}).waitFor();
  assert.equal(await page.locator('input[aria-label="Application Client ID"]').isDisabled(), true);
  pass("Developer Microsoft setup stays in Advanced and has no implicit enabled override");
  await categories.getByRole("button",{name:"About",exact:true}).click();
  assert.match(await page.locator(".launcher-updates").innerText(),/Launcher version 0.4.1/);
  assert.match(await page.locator(".launcher-updates").innerText(),/Stable channel/);
  assert.match(await page.locator(".launcher-updates").innerText(),/Open the desktop application to check and install signed launcher updates/);
  assert.equal(await page.getByRole("button",{name:"Download \/ Install",exact:true}).isDisabled(),true);
  pass("About shows version, Stable channel, and desktop-only signed-update guidance");
  for(const [width,height] of [[960,640],[1920,1080],[3840,2160]]){
    await page.setViewportSize({width,height});
    await nav.getByRole("button",{name:"Servers",exact:true}).click();
    await page.getByRole("tab",{name:"Local Hosting",exact:true}).click();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,`Hosting overflows at ${width}`);
    await nav.getByRole("button",{name:"Settings",exact:true}).click();
    await categories.getByRole("button",{name:"About",exact:true}).click();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,`Updates overflow at ${width}`);
    pass(`Hosting and update layout at ${width}×${height}`);
  }
  assert.deepEqual(errors,[]);
  assert.equal(await page.evaluate(()=>Object.keys(localStorage).some(key=>/token|password|session/i.test(key))),false);
  pass("No frontend errors or browser credential persistence");
  const report={tested_at:new Date().toISOString(),status:"passed",scope:"Production browser interface; no mocked desktop bridge, accounts or installed servers",checks};
  await writeFile(path.join(root,"tests","ui-hosting-results.json"),JSON.stringify(report,null,2)+"\n");
  console.log(JSON.stringify(report,null,2));
}finally{await browser?.close();preview.kill("SIGTERM");}
