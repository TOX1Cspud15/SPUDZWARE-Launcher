// Additive Express router; existing hosting/auth/Minecraft routes are unchanged.
import express from 'express';
import fs from 'node:fs';
import fsp from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {platforms, channels, compareVersions, safeFilename, releaseMetadata} from './release-policy.mjs';
import {verifyPublicArtifact, requireVersion} from '../../scripts/prepare_launcher_release.mjs';
import {chunkedArtifacts} from './chunked-artifacts.mjs';
import {apkPlatforms,rememberApks,completedUploads,retireOlderApks,pruneRetiredApks} from './apk-retention.mjs';
const config = JSON.parse(fs.readFileSync(fileURLToPath(new URL('../../src-tauri/tauri.conf.json', import.meta.url)), 'utf8'));
export function createUpdateCenter(options = {}) {
  const router = express.Router(), data = path.resolve(options.dataDir ?? process.env.SPUDZWARE_UPDATE_DATA_DIR ?? './data/launcher-updates');
  const files = path.join(data, 'files'), registryFile = path.join(data, 'launcher-releases.json');
  const token = options.adminToken ?? process.env.SPUDZWARE_UPDATE_ADMIN_TOKEN ?? '';
  const base = 'https://api.spudzware.net', max = options.maxBytes ?? 1024 * 1024 * 1024, windowsKey = options.windowsKey ?? config.plugins.updater.pubkey;
  const error = (res, code, message) => res.status(code).json({ok: false, error: message});
  const admin = (req, res, next) => {if (!token) return error(res, 503, 'Update publishing is not configured');const expected = Buffer.from(token), supplied = Buffer.from(String(req.headers.authorization ?? '').replace(/^Bearer /, ''));if (expected.length !== supplied.length || !crypto.timingSafeEqual(expected, supplied)) return error(res, 401, 'Unauthorized');next();};
  const init = () => fsp.mkdir(files, {recursive: true});
  const read = async () => {await init();try {return JSON.parse(await fsp.readFile(registryFile, 'utf8'));} catch (e) {if (e.code !== 'ENOENT') throw e;return {schema: 2, channels: {}, highestVersions: {}, publishedFiles: []};}};
  const atomic = async registry => {const tmp = `${registryFile}.${crypto.randomUUID()}.tmp`;try {await fsp.writeFile(tmp, JSON.stringify(registry, null, 2) + '\n', {mode: 0o600, flag: 'wx'});await fsp.rename(tmp, registryFile);} finally {await fsp.rm(tmp, {force: true});}};
  const transaction = async work => {await init();const lock = path.join(data, '.publisher-lock'), deadline = Date.now() + 10000;for (;;) {try {await fsp.mkdir(lock);break;} catch (e) {if (e.code !== 'EEXIST' || Date.now() > deadline) throw new Error('Publisher is busy; inspect its lock after an interrupted process');await new Promise(resolve => setTimeout(resolve, 25));}}try {return await work();} finally {await fsp.rmdir(lock);}};
  const hashFile = async file => {const h = crypto.createHash('sha256');for await (const chunk of fs.createReadStream(file)) h.update(chunk);return h.digest('hex');};
  const publicRelease = r => ({...r, signature: undefined, url: `${base}/api/launcher/update/files/${r.filename}`});
  const target = req => {const platform = String(req.query.platform ?? 'windows-x86_64'), channel = String(req.query.channel ?? 'stable'), current = String(req.query.currentVersion ?? '0.0.0');if (!platforms.has(platform) || !channels.has(channel)) throw new Error('Unknown platform/channel');compareVersions(current, current);return {platform, channel, current};};
  router.get('/api/launcher/update/latest', async (req, res) => {
    try {const t = target(req), r = (await read()).channels[t.channel]?.[t.platform];res.setHeader('Cache-Control', 'no-store');if (!r) return res.sendStatus(404);if (compareVersions(r.version, t.current) <= 0) return res.sendStatus(204);
      const required = r.required || !!r.minimumVersion && compareVersions(t.current, r.minimumVersion) < 0;if (t.platform !== 'windows-x86_64') return res.json({...publicRelease(r), required});
      return res.json({version: r.version, notes: r.notes, pub_date: r.pubDate, platform: t.platform, channel: t.channel, required, minimumVersion: r.minimumVersion, platforms: {'windows-x86_64': {signature: r.signature, url: `${base}/api/launcher/update/files/${r.filename}`, sha256: r.sha256, size: r.size}}});
    } catch (e) {return error(res, 400, e.message);}
  });
  router.get('/api/launcher/update/check', async (req, res) => {
    try {const t = target(req), r = (await read()).channels[t.channel]?.[t.platform];res.setHeader('Cache-Control', 'no-store');if (!r) return res.json({updateAvailable: false, reason: 'no_release', platform: t.platform, channel: t.channel});if (compareVersions(r.version, t.current) <= 0) return res.json({updateAvailable: false, reason: 'up_to_date', platform: t.platform, channel: t.channel, latestVersion: r.version});return res.json({...publicRelease(r), required: r.required || !!r.minimumVersion && compareVersions(t.current, r.minimumVersion) < 0, updateAvailable: true, latestVersion: r.version});
    } catch (e) {return error(res, 400, e.message);}
  });
  router.get('/api/launcher/update/files/:filename', async (req, res) => {
    try {const filename = safeFilename(req.params.filename), registry = await read();if (!registry.publishedFiles?.includes(filename) && !Object.values(registry.channels).some(c => Object.values(c).some(r => r.filename === filename))) return res.sendStatus(404);
      const file = path.join(files, filename), stat = await fsp.stat(file);if (!stat.isFile()) return res.sendStatus(404);res.setHeader('Accept-Ranges', 'bytes');res.setHeader('Cache-Control', 'public, max-age=31536000, immutable');res.setHeader('Content-Disposition', `attachment; filename="${filename}"`);let start = 0, end = stat.size - 1;
      if (req.headers.range) {const m = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range);if (!m || !m[1] && !m[2]) return res.status(416).set('Content-Range', `bytes */${stat.size}`).end();if (!m[1]) start = Math.max(0, stat.size - Number(m[2]));else start = Number(m[1]);if (m[1] && m[2]) end = Math.min(Number(m[2]), end);if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || start > end || start >= stat.size) return res.status(416).set('Content-Range', `bytes */${stat.size}`).end();res.status(206).set('Content-Range', `bytes ${start}-${end}/${stat.size}`);}
      res.setHeader('Content-Type', filename.toLowerCase().endsWith('.apk') ? 'application/vnd.android.package-archive' : 'application/octet-stream');res.setHeader('X-Content-Type-Options', 'nosniff');
      res.setHeader('Content-Length', end - start + 1);const stream = fs.createReadStream(file, {start, end});res.on('close', () => stream.destroy());stream.on('error', () => res.destroy());stream.pipe(res);
    } catch (e) {return error(res, e.code === 'ENOENT' ? 404 : 400, 'Update file unavailable');}
  });
  router.get('/api/launcher/update/admin/status', admin, async (_req, res) => {try {res.json({ok: true, registry: await read(), capabilities: {platforms: options.allowedPlatforms??[...platforms], apkRetention: {perApp: 1, totalPublishedApks: 2, cleanup: 'after_publish', acrossChannels: true}, chunkedUploads: true, chunkBytes: 8 * 1024 * 1024, maxBytes: max}});} catch {error(res, 500, 'Release registry unavailable');}});
  router.use(chunkedArtifacts({dataDir:data,admin,maxBytes:max}));
  router.put('/api/launcher/update/admin/artifacts/:filename', admin, async (req, res) => {
    let tmp;try {await init();const original = safeFilename(req.params.filename), expected = String(req.headers['x-spudzware-sha256'] ?? '').toLowerCase();if (!/^[a-f0-9]{64}$/.test(expected)) return error(res, 400, 'Expected SHA-256 is required');const declared = Number(req.headers['content-length']);if (!Number.isSafeInteger(declared) || declared < 1 || declared > max) return error(res, 413, 'Invalid or oversized artifact');
      const filename = safeFilename(`${expected}-${original.slice(-110)}`);tmp = path.join(files, `${crypto.randomUUID()}.upload`);const h = crypto.createHash('sha256');let count = 0;const handle = await fsp.open(tmp, 'wx', 0o600);try {for await (const chunk of req) {count += chunk.length;if (count > max || count > declared) throw new Error('Artifact exceeds its declared size');h.update(chunk);await handle.writeFile(chunk);}} finally {await handle.close();}
      if (count !== declared || h.digest('hex') !== expected) {await fsp.rm(tmp,{force:true});tmp=null;return error(res, 400, 'Uploaded artifact SHA-256 or size mismatch');}try {await fsp.link(tmp, path.join(files, filename));} catch (e) {if (e.code !== 'EEXIST' || await hashFile(path.join(files, filename)) !== expected) throw e;}await fsp.rm(tmp,{force:true});tmp=null;return res.json({ok: true, filename, sha256: expected, size: count, status: 'UPLOADED', published: false});
    } catch (e) {if(tmp){await fsp.rm(tmp,{force:true});tmp=null;}if (!res.destroyed) error(res, 400, e.message);} finally {if (tmp) await fsp.rm(tmp, {force: true});}
  });
  router.post('/api/launcher/update/admin/publish', admin, express.json({limit: '128kb'}), async (req, res) => {
    try {const r = releaseMetadata(req.body);let cleanup=null;await transaction(async () => {const file = path.join(files, r.filename), stat = await fsp.stat(file);if (!stat.isFile() || stat.size < 1 || stat.size > max || await hashFile(file) !== r.sha256) throw new Error('Upload and verify the matching build first');if (r.platform === 'windows-x86_64') {if (stat.size > 256 * 1024 * 1024) throw new Error('Windows update exceeds 256 MiB');const bytes = await fsp.readFile(file);if (bytes.subarray(0, 2).toString() !== 'MZ') throw new Error('Expected a Windows installer');requireVersion(verifyPublicArtifact(bytes, r.signature, windowsKey), r.version);}
      const registry = await read();registry.highestVersions ??= {};registry.publishedFiles ??= [];const identity = `${r.channel}/${r.platform}`, previous = registry.highestVersions[identity] ?? registry.channels[r.channel]?.[r.platform]?.version;if (previous && compareVersions(r.version, previous) <= 0) throw new Error('Release versions must increase; existing releases cannot be replaced or downgraded');rememberApks(registry);r.size = stat.size;r.pubDate = new Date().toISOString();registry.channels[r.channel] ??= {};registry.channels[r.channel][r.platform] = r;registry.highestVersions[identity] = r.version;registry.publishedFiles.push(r.filename);let uploads=[];if(apkPlatforms.has(r.platform)){uploads=await completedUploads(data);retireOlderApks(registry,r,uploads);}await atomic(registry);if(apkPlatforms.has(r.platform)){try{cleanup=await pruneRetiredApks(data,registry,r.platform,uploads);await atomic(registry);}catch{cleanup={failed:[{reason:'Release is live, but cleanup needs attention.'}]};}}});res.json({ok: true, release: publicRelease(r), status: 'LIVE', cleanup});} catch (e) {error(res, 400, e.code === 'ENOENT' ? 'Artifact not uploaded' : e.message);}
  });
  router.post('/api/launcher/update/admin/unpublish', admin, express.json({limit: '16kb'}), async (req, res) => {try {const {platform, channel = 'stable'} = req.body;if (!platforms.has(platform) || !channels.has(channel)) throw new Error('Unknown platform/channel');await transaction(async () => {const registry = await read();if (registry.channels[channel]) delete registry.channels[channel][platform];await atomic(registry);});res.json({ok: true, platform, channel, status: 'UNPUBLISHED'});} catch (e) {error(res, 400, e.message);}});
  return router;
}
export {compareVersions, safeFilename};
export default createUpdateCenter();
