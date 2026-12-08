// Public signature and isolated version-tool checks; no private keys are used.
import assert from 'node:assert/strict';
import {readFile, writeFile, mkdir, mkdtemp, rm} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
import path from 'node:path';
import os from 'node:os';
import {verifyPublicArtifact, requireVersion} from '../scripts/prepare_launcher_release.mjs';

const checks = [], pass = check => checks.push({check, status: 'passed'});
const key = 'untrusted comment: minisign public key E7620F1842B4E81F\nRWQf6LRCGA9i53mlYecO4IzT51TGPpvWucNSCh1CBM0QTaLn73Y7GFO3';
const sig = 'untrusted comment: signature from minisign secret key\nRUQf6LRCGA9i559r3g7V1qNyJDApGip8MfqcadIgT9CuhV3EMhHoN1mGTkUidF/z7SrlQgXdy8ofjb7bNJJylDOocrCo8KLzZwo=\ntrusted comment: timestamp:1556193335\tfile:test\ny/rUw2y8/hOUYjZU71eHp/Wo1KZ40fGy2VJEDl34XMJM+TX48Ss/17u3IvIfbVR1FkZZSNCisQbuQY+bHwhEBg==';
const b64 = text => Buffer.from(text).toString('base64');
assert.equal(verifyPublicArtifact(Buffer.from('test'), b64(sig), b64(key)), 'timestamp:1556193335\tfile:test');
pass('Official minisign-verify public fixture verifies its authentic message and comment');
assert.throws(() => verifyPublicArtifact(Buffer.from('Test'), b64(sig), b64(key)));
assert.throws(() => verifyPublicArtifact(Buffer.from('test'), '', b64(key)));
pass('Tampered and unsigned artifacts are rejected');
const config = JSON.parse(await readFile('src-tauri/tauri.conf.json', 'utf8'));
assert.throws(() => verifyPublicArtifact(Buffer.from('test'), b64(sig), config.plugins.updater.pubkey));
pass('An artifact from another publisher is rejected');
assert.throws(() => verifyPublicArtifact(Buffer.from('test'), b64(sig.replace('\tfile:test', '\tfile:test\tversion:0.4.1')), b64(key)));
pass('Forging a trusted signed-version field invalidates the comment signature');
requireVersion('timestamp:1\tfile:setup.exe\tversion:0.4.1', '0.4.1');
requireVersion('timestamp:1\tfile:setup.exe\tversion:v0.4.1', '0.4.1');
for (const comment of ['timestamp:1\tfile:test', 'version:0.4.0', 'file:version:0.4.1', 'version:0.4.1\tversion:0.4.0']) {
  assert.throws(() => requireVersion(comment, '0.4.1'));
}
pass('Version binding rejects missing, stale, ambiguous and misleading version fields');

const folder = await mkdtemp(path.join(os.tmpdir(), 'spudzware-publisher-tools-'));
try {
  const names = ['package.json', 'package-lock.json', 'src-tauri/tauri.conf.json', 'crates/launcher-core/Cargo.toml', 'src-tauri/Cargo.toml', 'Cargo.lock', 'scripts/set_release_version.mjs'];
  const originals = new Map();
  for (const name of names) {
    const bytes = await readFile(name); originals.set(name, bytes);
    await mkdir(path.dirname(path.join(folder, name)), {recursive: true});
    await writeFile(path.join(folder, name), bytes);
  }
  const run = version => spawnSync(process.execPath, [path.join(folder, 'scripts/set_release_version.mjs'), version], {encoding: 'utf8'});
  for (const invalid of ['0.4.1-beta.01', '01.4.1']) assert.notEqual(run(invalid).status, 0);
  for (const name of names) assert.deepEqual(await readFile(path.join(folder, name)), originals.get(name));
  pass('Invalid release versions leave every isolated source file unchanged');
  const result = run('0.4.1'); assert.equal(result.status, 0, result.stderr);
  for (const name of ['package.json', 'package-lock.json', 'src-tauri/tauri.conf.json']) {
    assert.equal(JSON.parse(await readFile(path.join(folder, name), 'utf8')).version, '0.4.1');
  }
  const oldLock = JSON.parse(originals.get('package-lock.json'));
  const newLock = JSON.parse(await readFile(path.join(folder, 'package-lock.json'), 'utf8'));
  assert.equal(newLock.packages[''].version, '0.4.1');
  newLock.version = oldLock.version; newLock.packages[''].version = oldLock.packages[''].version;
  assert.deepEqual(newLock, oldLock);
  for (const name of ['crates/launcher-core/Cargo.toml', 'src-tauri/Cargo.toml']) {
    const old = originals.get(name).toString(), next = await readFile(path.join(folder, name), 'utf8');
    assert.equal(next, old.replace(/(\[package\][\s\S]*?\nversion\s*=\s*)"[^"]+"/, '$1"0.4.1"'));
  }
  const cargo = await readFile(path.join(folder, 'Cargo.lock'), 'utf8');
  let expected = originals.get('Cargo.lock').toString();
  for (const name of ['launcher-core', 'spudzware-launcher']) expected = expected.replace(new RegExp(`(name = "${name}"\\nversion = )"[^"]+"`), '$1"0.4.1"');
  assert.equal(cargo, expected);
  pass('Future-version preparation updates all six version files without changing dependency versions');
  assert.equal(run('0.4.2-beta.1').status,0);
  for(const name of ['package.json','package-lock.json','src-tauri/tauri.conf.json'])assert.equal(JSON.parse(await readFile(path.join(folder,name),'utf8')).version,'0.4.2-beta.1');
  pass('An exact Beta prerelease can be prepared without modifying the real source');
  for (const name of names) assert.deepEqual(await readFile(name), originals.get(name));
  pass('Publisher-tool verification leaves the real project unchanged');
} finally {await rm(folder, {recursive: true, force: true});}
const report = {tested_at: new Date().toISOString(), status: 'passed', scope: 'Public cryptographic fixtures and isolated source version preparation; no private key, publication or production signed installer', checks};
await writeFile('tests/auth-updater-publisher-tools-results.json', JSON.stringify(report, null, 2) + '\n');
console.log(JSON.stringify(report, null, 2));
