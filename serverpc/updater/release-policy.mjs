import {createHash} from 'node:crypto';
export const platforms = new Set(['windows-x86_64', 'android', 'quest-arm64']);
export const channels = new Set(['stable', 'beta', 'dev']);
export const packages = {android: 'net.spudzware.launcher.mobile', 'quest-arm64': 'net.spudzware.launcher.quest'};
export function version(value) {
  if (typeof value !== 'string' || value.length > 128) throw new Error('Invalid version');
  const m = /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-((?:0|[1-9]\d*|\d*[A-Za-z-][0-9A-Za-z-]*)(?:\.(?:0|[1-9]\d*|\d*[A-Za-z-][0-9A-Za-z-]*))*))?(?:\+([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$/.exec(value);
  if (!m) throw new Error('Use a full semantic version, for example 0.9.1');
  return {value, numbers: m.slice(1, 4).map(BigInt), pre: m[4]?.split('.') ?? []};
}
export function compareVersions(a, b) {
  const A = version(a), B = version(b);
  for (let i = 0; i < 3; i++) if (A.numbers[i] !== B.numbers[i]) return A.numbers[i] > B.numbers[i] ? 1 : -1;
  if (!A.pre.length || !B.pre.length) return !A.pre.length && !B.pre.length ? 0 : !A.pre.length ? 1 : -1;
  for (let i = 0; i < Math.max(A.pre.length, B.pre.length); i++) {
    const x = A.pre[i], y = B.pre[i];if (x === undefined || y === undefined) return x === undefined ? -1 : 1;if (x === y) continue;
    const nx = /^\d+$/.test(x), ny = /^\d+$/.test(y);if (nx && ny) return BigInt(x) > BigInt(y) ? 1 : -1;if (nx !== ny) return nx ? -1 : 1;return x > y ? 1 : -1;
  }return 0;
}
export function safeFilename(value) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,175}$/.test(value) || value.includes('..')) throw new Error('Unsafe filename');return value;
}
export function digest(bytes) {return createHash('sha256').update(bytes).digest('hex');}
export function releaseMetadata(input) {
  const {platform, channel = 'stable'} = input;if (!platforms.has(platform) || !channels.has(channel)) throw new Error('Unknown platform/channel');
  const parsed = version(input.version);if (channel === 'stable' && parsed.pre.length) throw new Error('Stable releases cannot be prereleases');
  const filename = safeFilename(input.filename);if (!/^[a-f0-9]{64}$/.test(input.sha256 ?? '')) throw new Error('Expected artifact SHA-256 is required');
  if (typeof input.notes !== 'string' || Buffer.byteLength(input.notes) > 48000) throw new Error('Release notes exceed the limit');
  if (typeof input.required !== 'boolean') throw new Error('Required update must be true or false');
  const minimumVersion = input.minimumVersion || null;if (minimumVersion && compareVersions(minimumVersion, input.version) > 0) throw new Error('Minimum version exceeds this release');
  const r = {platform, channel, version: input.version, filename, sha256: input.sha256, notes: input.notes, required: input.required, minimumVersion};
  if (platform === 'windows-x86_64') {if (!filename.endsWith('.exe') || typeof input.signature !== 'string' || input.signature.length > 8192 || !input.signature.trim()) throw new Error('Windows requires an EXE and matching Tauri signature');r.signature = input.signature.trim();}
  else {if (!filename.endsWith('.apk') || input.packageId !== packages[platform]) throw new Error('APK must match the platform package ID');if (!/^[a-f0-9]{64}$/.test(input.signerSha256 ?? '') || !Number.isSafeInteger(input.versionCode) || input.versionCode < 1) throw new Error('APK signer SHA-256 and integer versionCode are required');Object.assign(r, {packageId: input.packageId, signerSha256: input.signerSha256, versionCode: input.versionCode});}
  return r;
}
