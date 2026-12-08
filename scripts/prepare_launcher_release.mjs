// Prepare the existing ServerPC/Tauri wire manifest using only public verification.
import {createHash, createPublicKey, verify} from 'node:crypto';
import {readFile, writeFile, mkdir} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const root = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
function decode(value, label) {
  const clean = value.trim();
  if (!clean || !/^[A-Za-z0-9+/]+={0,2}$/.test(clean) || clean.length % 4 !== 0) {
    throw new Error(`Invalid ${label} encoding.`);
  }
  const bytes = Buffer.from(clean, 'base64');
  if (bytes.toString('base64') !== clean) throw new Error(`Invalid ${label} encoding.`);
  return bytes;
}

export function verifyPublicArtifact(bytes, encodedSignature, encodedPublicKey) {
  const keyLines = decode(encodedPublicKey, 'public key').toString('utf8').trim().split(/\r?\n/);
  const sigLines = decode(encodedSignature, 'signature').toString('utf8').trim().split(/\r?\n/);
  if (keyLines.length !== 2 || sigLines.length !== 4 || !keyLines[0].startsWith('untrusted comment:') ||
      !sigLines[0].startsWith('untrusted comment:') || !sigLines[2].startsWith('trusted comment: ')) {
    throw new Error('Invalid Tauri/minisign public metadata.');
  }
  const key = decode(keyLines[1], 'public packet');
  const sig = decode(sigLines[1], 'signature packet');
  const global = decode(sigLines[3], 'trusted comment signature');
  if (key.length !== 42 || sig.length !== 74 || global.length !== 64 ||
      key.subarray(0, 2).toString() !== 'Ed' || sig.subarray(0, 2).toString() !== 'ED' ||
      !key.subarray(2, 10).equals(sig.subarray(2, 10))) {
    throw new Error('Unsupported signature or wrong publisher key.');
  }
  const publicKey = createPublicKey({key: Buffer.concat([
    Buffer.from('302a300506032b6570032100', 'hex'), key.subarray(10)
  ]), format: 'der', type: 'spki'});
  const artifactSig = sig.subarray(10);
  const trustedComment = sigLines[2].slice('trusted comment: '.length);
  const digest = createHash('blake2b512').update(bytes).digest();
  if (!verify(null, digest, publicKey, artifactSig) ||
      !verify(null, Buffer.concat([artifactSig, Buffer.from(trustedComment)]), publicKey, global)) {
    throw new Error('Artifact signature verification failed. Nothing was published.');
  }
  return trustedComment;
}

export function requireVersion(comment, announced) {
  const fields = comment.split('\t').filter(field => field.startsWith('version:'));
  if (fields.length !== 1 || fields[0].slice(8).replace(/^v/, '') !== announced) {
    throw new Error('The trusted signature must bind the exact announced application version. Rebuild/sign with the current Tauri CLI.');
  }
}

async function main() {
  const args = process.argv.slice(2), values = {};
  for (let i = 0; i < args.length; i += 2) {
    if (!['--artifact', '--signature', '--filename', '--notes', '--output'].includes(args[i]) || !args[i + 1] || values[args[i]]) {
      throw new Error('Usage: node scripts/prepare_launcher_release.mjs --artifact PATH --notes PATH --output PATH [--signature PATH] [--filename SAFE-NAME.exe]');
    }
    values[args[i]] = args[i + 1];
  }
  if (!values['--artifact'] || !values['--notes'] || !values['--output']) throw new Error('Artifact, notes and output paths are required.');
  const config = JSON.parse(await readFile(path.join(root, 'src-tauri/tauri.conf.json'), 'utf8'));
  const version = config.version;
  if (!/^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/.test(version) || config.plugins.updater.requireSignedVersion !== true) throw new Error('Use a Stable version and keep signed-version enforcement enabled.');
  const filename = values['--filename'] ?? `SPUDZWARE-Launcher-${version}-Windows-x64-Setup.exe`;
  if (!/^[A-Za-z0-9][A-Za-z0-9._-]{0,175}\.exe$/.test(filename)) throw new Error('Use a safe Windows installer filename.');
  const [bytes, signatureFile, notes] = await Promise.all([
    readFile(values['--artifact']), readFile(values['--signature'] ?? values['--artifact'] + '.sig', 'utf8'), readFile(values['--notes'], 'utf8')
  ]);
  if (bytes.length > 256 * 1024 * 1024 || bytes.subarray(0, 2).toString() !== 'MZ') throw new Error('Expected a Windows installer of at most 256 MiB.');
  if (Buffer.byteLength(notes) > 48000 || signatureFile.trim().length > 8192) throw new Error('Release metadata exceeds the launcher limits.');
  // Tauri .sig contains base64 of the complete four-line minisign signature.
  const signature = signatureFile.trim();
  requireVersion(verifyPublicArtifact(bytes, signature, config.plugins.updater.pubkey), version);
  const output = path.resolve(values['--output']);
  if ([values['--artifact'], values['--signature'] ?? values['--artifact'] + '.sig', values['--notes']].some(input => path.resolve(input) === output)) {
    throw new Error('Choose a separate manifest output path.');
  }
  const manifest = {
    version, notes, pub_date: new Date().toISOString(),
    platforms: {'windows-x86_64': {signature, url: `https://api.spudzware.net/api/launcher/update/files/${filename}`}}
  };
  await mkdir(path.dirname(output), {recursive: true});
  await writeFile(output, JSON.stringify(manifest, null, 2) + '\n', {flag: 'wx'});
  console.log(JSON.stringify({manifest: output, publishFilename: filename, bytes: bytes.length,
    sha256: createHash('sha256').update(bytes).digest('hex'), signatureVerified: true, signedVersion: version}, null, 2));
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch(error => {console.error(error.message); process.exitCode = 1;});
}
