// Actual artifact transport check against the local production router. This
// seeds an isolated registry; it does not publish, sign, install or launch APKs.
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {createReadStream} from 'node:fs';
import {mkdtemp, mkdir, copyFile, writeFile, rm, stat, open} from 'node:fs/promises';
import {once} from 'node:events';
import os from 'node:os';
import path from 'node:path';
import express from 'express';
import {createUpdateCenter} from '../serverpc/updater/update-center.mjs';

const artifact = path.resolve(process.argv[2]);
const scratch = await mkdtemp(path.join(os.tmpdir(), 'spudzware-apk-delivery-'));
let server;
try {
  const filename = path.basename(artifact);
  assert.ok(filename.endsWith('.apk'));
  await mkdir(path.join(scratch, 'files'));
  await copyFile(artifact, path.join(scratch, 'files', filename));
  await writeFile(path.join(scratch, 'launcher-releases.json'), JSON.stringify({schema:2, channels:{}, publishedFiles:[filename]}));
  const app = express(); app.use(createUpdateCenter({dataDir:scratch}));
  server = app.listen(0, '127.0.0.1'); await once(server, 'listening');
  const url = `http://127.0.0.1:${server.address().port}/api/launcher/update/files/${encodeURIComponent(filename)}`;
  const original = createHash('sha256');
  for await (const chunk of createReadStream(artifact)) original.update(chunk);
  const expected = original.digest('hex'), size = (await stat(artifact)).size;
  const response = await fetch(url);
  assert.equal(response.status, 200);
  const received = createHash('sha256'); let count = 0;
  for await (const chunk of response.body) { received.update(chunk); count += chunk.length; }
  const actual = received.digest('hex');
  assert.equal(count, size); assert.equal(actual, expected);
  assert.equal(Number(response.headers.get('content-length')), size);
  assert.equal(response.headers.get('content-disposition'), `attachment; filename="${filename}"`);
  console.log(JSON.stringify({artifact:filename,bytes:size,sha256_before:expected,sha256_after:actual,transfer:'PASS',content_type:response.headers.get('content-type')}));
  assert.equal(response.headers.get('content-type'), 'application/vnd.android.package-archive');
  assert.equal(response.headers.get('x-content-type-options'), 'nosniff');
  const ranged = await fetch(url, {headers:{Range:'bytes=0-1023'}});
  assert.equal(ranged.status, 206);
  assert.equal(ranged.headers.get('content-type'), 'application/vnd.android.package-archive');
  assert.equal(ranged.headers.get('content-range'), `bytes 0-1023/${size}`);
  const handle = await open(artifact), first = Buffer.alloc(1024);
  try { await handle.read(first, 0, first.length, 0); } finally { await handle.close(); }
  assert.deepEqual(Buffer.from(await ranged.arrayBuffer()), first);
  const head = await fetch(url, {method:'HEAD'});
  assert.equal(head.status, 200); assert.equal(Number(head.headers.get('content-length')), size);
  assert.equal(head.headers.get('content-type'), 'application/vnd.android.package-archive');
  const invalid = await fetch(url, {headers:{Range:`bytes=${size}-`}});
  assert.equal(invalid.status, 416);
  assert.equal((await fetch(url.replace(encodeURIComponent(filename), 'unpublished.apk'))).status, 404);
  console.log('PASS: complete APK bytes/hash, MIME, filename, length, HEAD, resumable range, invalid range and unpublished-file rejection. Local route only; public deployment and Android installation remain separate checks.');
} finally {
  if (server) { server.closeAllConnections(); await new Promise(resolve => server.close(resolve)); }
  await rm(scratch, {recursive:true, force:true});
}
