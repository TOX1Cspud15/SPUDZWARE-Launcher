// Verify the public release and download using only the trusted public key.
import {readFile,writeFile,mkdir} from 'node:fs/promises';
import path from 'node:path';
import assert from 'node:assert/strict';
import {verifyWindowsRelease} from '../verify_windows_update.mjs';
const root=path.resolve('.'),version='1.1.1',origin='https://api.spudzware.net';
const report=path.join(root,'Reports/desktop-library111');
async function get(route){
  const url=new URL(route,origin);assert.equal(url.origin,origin);
  const response=await fetch(url,{redirect:'error',signal:AbortSignal.timeout(60000)});
  assert.equal(response.status,200,`${url.pathname}: ${response.status}`);return response;
}
const query='platform=windows-x86_64&channel=stable&currentVersion=1.1.0';
const metadata=await (await get('/api/launcher/update/latest?'+query)).json();
assert.equal(metadata.version,version);assert.equal(metadata.channel,'stable');assert.equal(metadata.required,true);
assert.equal(metadata.minimumVersion,version);
const offered=metadata.platforms['windows-x86_64'];
const url=new URL(offered.url);assert.equal(url.origin,origin);assert(url.pathname.startsWith('/api/launcher/update/files/'));
const download=await get(url.href);
assert(Number(download.headers.get('content-length'))>0&&Number(download.headers.get('content-length'))<=256*1024*1024);
const bytes=Buffer.from(await download.arrayBuffer());
const config=JSON.parse(await readFile('src-tauri/tauri.conf.json','utf8'));
const proof=verifyWindowsRelease(bytes,offered.signature,config.plugins.updater.pubkey,version);
assert.equal(proof.sha256,offered.sha256);assert.equal(proof.size,offered.size);
const expected=JSON.parse(await readFile(path.join(report,'ARTIFACT.json'),'utf8')).files.find(f=>f.path.endsWith('SPUDZWARE-setup.exe'));
assert.equal(proof.sha256,expected.sha256);assert.equal(proof.size,expected.bytes);
assert.equal(metadata.notes,(await readFile(`Output/desktop-ready-${version}/RELEASE-NOTES.txt`,'utf8')).trim());
const check=await (await get('/api/launcher/update/check?'+query)).json();
assert.equal(check.updateAvailable,true);assert.equal(check.latestVersion,version);assert.equal(check.required,true);
const current=await (await get('/api/launcher/update/check?platform=windows-x86_64&channel=stable&currentVersion='+version)).json();
assert.equal(current.updateAvailable,false);assert.equal(current.latestVersion,version);
const dest=path.join(root,'Build/desktop-library111/public-download');await mkdir(dest,{recursive:true});
await writeFile(path.join(dest,'SPUDZWARE-setup.exe'),bytes);
await writeFile(path.join(dest,'SPUDZWARE-setup.exe.sig'),offered.signature+'\n');
const result={status:'passed',version,channel:'stable',required:true,downloadUrl:url.href,...proof,notesMatch:true,olderClientOfferedUpdate:true,currentClientUpToDate:true};
await writeFile(path.join(report,'PUBLIC-VERIFICATION.json'),JSON.stringify(result,null,2));
console.log(JSON.stringify(result));
