import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {spawnSync} from 'node:child_process';
import {copyFile, mkdir, mkdtemp, readFile, rm, writeFile} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

// Run the actual PowerShell entry point against copies of the signed release.
// No private key, saved credentials, network, upload or publication is needed.
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const script=path.resolve(process.argv[2] || path.join(root,'scripts/Sign-Windows-Update.ps1'));
const {version}=JSON.parse(await readFile(path.join(root,'package.json'),'utf8'));
const original=path.join(root,`Output/desktop-ready-${version}/SPUDZWARE-setup.exe`);
const originalSig=original+'.sig';
const sha=bytes=>createHash('sha256').update(bytes).digest('hex');
const before=await Promise.all([original,originalSig].map(async p=>sha(await readFile(p))));
const build=path.join(root,'Build');
await mkdir(build,{recursive:true});
const folder=await mkdtemp(path.join(build,'publisher-existing-signature-'));
const setup=path.join(folder,'setup with spaces.exe');
const sig=setup+'.sig';
const powershell=path.join(process.env.SystemRoot,'System32/WindowsPowerShell/v1.0/powershell.exe');
const checks=[];
async function fresh() {
  await copyFile(original,setup);
  await copyFile(originalSig,sig);
}
function run(releaseVersion=version) {
  const result=spawnSync(powershell,['-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',script,
    '-Artifact',setup,'-Version',releaseVersion,'-PrivateKeyPath',path.join(folder,'missing.key'),
    '-SourceRoot',path.join(folder,'no-tauri-cli'),'-RememberPassword'],{
    encoding:'utf8',timeout:20000,
    env:{...process.env,LOCALAPPDATA:path.join(folder,'unused-profile')},
  });
  assert.ifError(result.error);
  return {...result,output:result.stdout+result.stderr};
}
async function rejectedUnchanged(expected,releaseVersion=version) {
  const bytes=await readFile(setup),signature=await readFile(sig);
  const result=run(releaseVersion);
  assert.notEqual(result.status,0,result.output);
  assert.match(result.output,expected);
  assert.deepEqual(await readFile(setup),bytes,'Rejected installer was changed');
  assert.deepEqual(await readFile(sig),signature,'Rejected signature was changed');
}
try {
  await fresh();
  for (let i=0;i<2;i++) {
    const result=run();
    assert.equal(result.status,0,result.output);
    assert.match(result.output,/Already signed: existing signature verified/);
    assert.match(result.output,/No signing password is needed/);
    assert.equal(sha(await readFile(setup)),before[0]);
    assert.equal(sha(await readFile(sig)),before[1]);
  }
  checks.push('Repeated Sign / verify succeeds with the real release pair, no private key or Tauri CLI, and preserves both files');
  await rejectedUnchanged(/different compiled version/,'99.99.99');
  checks.push('Wrong release version rejected without replacing files');
  await writeFile(sig,'invalid existing signature');
  await rejectedUnchanged(/Both files were preserved/);
  checks.push('Invalid existing signature rejected without overwriting or requesting a password');
  await fresh();
  const tampered=await readFile(setup);tampered[tampered.length-1]^=1;await writeFile(setup,tampered);
  await rejectedUnchanged(/Both files were preserved/);
  checks.push('Installer tampering detected even when its compiled version still matches');
  await fresh();await rm(sig);
  const unsigned=run();
  assert.notEqual(unsigned.status,0);
  assert.match(unsigned.output,/original signing key file is missing/);
  await assert.rejects(readFile(sig),{code:'ENOENT'});
  checks.push('Unsigned builds still require the original signing key');
  assert.deepEqual(await Promise.all([original,originalSig].map(async p=>sha(await readFile(p)))),before);
  const report=path.join(root,'Reports/windows-publisher-signature-reuse');
  await mkdir(report,{recursive:true});
  await writeFile(path.join(report,script.includes(`${path.sep}Output${path.sep}`)?'PACKAGED-TEST.json':'SOURCE-TEST.json'),
    JSON.stringify({status:'passed',version,script,checks,originalInstallerSha256:before[0],
      originalSignatureSha256:before[1],installed:false,uploaded:false,published:false},null,2));
  console.log(`PASS: ${checks.length} real signing-workflow regression checks (${script}).`);
} finally {
  assert.equal(path.dirname(folder),build);
  assert(path.basename(folder).startsWith('publisher-existing-signature-'));
  await rm(folder,{recursive:true,force:true});
}
