// Public verification only. Never reads a private key or contacts a server.
import {readFile} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {verifyPublicArtifact, requireVersion} from './prepare_launcher_release.mjs';

export function verifyWindowsRelease(bytes, signature, publicKey, version) {
  const installer = bytes.subarray(0,2).toString() === 'MZ' || bytes.subarray(0,8).toString('hex') === 'd0cf11e0a1b11ae1';
  if (bytes.length < 8 || bytes.length > 256*1024*1024 || !installer) throw new Error('Choose the Windows setup EXE or MSI (maximum 256 MiB).');
  if (typeof signature !== 'string' || signature.length > 8192) throw new Error('Choose the matching Tauri .sig file.');
  const comment = verifyPublicArtifact(bytes, signature.trim(), publicKey);
  version ??= comment.split('\t').find(field => field.startsWith('version:'))?.slice(8).replace(/^v/, '');
  if (!/^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-[0-9A-Za-z.-]+)?$/.test(version)) throw new Error('Use the exact application release version.');
  requireVersion(comment, version);
  return {version, sha256:createHash('sha256').update(bytes).digest('hex'), size:bytes.length, signatureVerified:true};
}
async function main() {
  const [artifact, signatureFile, version] = process.argv.slice(2);
  if (!artifact || !signatureFile || process.argv.length > 5) throw new Error('Usage: node scripts/verify_windows_update.mjs INSTALLER INSTALLER.sig [VERSION]');
  const config = JSON.parse(await readFile(new URL('../src-tauri/tauri.conf.json', import.meta.url),'utf8'));
  if (config.plugins.updater.requireSignedVersion !== true) throw new Error('Signed-version enforcement must remain enabled.');
  const [bytes, signature] = await Promise.all([readFile(artifact),readFile(signatureFile,'utf8')]);
  const extension = path.extname(artifact).toLowerCase();
  const nsis = Buffer.concat([Buffer.from('efbeadde','hex'),Buffer.from('NullsoftInst')]);
  const properInstaller = extension === '.exe' && bytes.subarray(0,2).toString() === 'MZ' && bytes.includes(nsis)
    || extension === '.msi' && bytes.subarray(0,8).toString('hex') === 'd0cf11e0a1b11ae1';
  if (!properInstaller) throw new Error('Choose the packaged NSIS setup EXE or MSI.');
  console.log(JSON.stringify(verifyWindowsRelease(bytes,signature,config.plugins.updater.pubkey,version)));
}
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main().catch(error=>{console.error(error.message);process.exitCode=1;});
