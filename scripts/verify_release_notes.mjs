// Every Windows build must carry matching, nonempty offline release notes.
import {readFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
const manifest=JSON.parse(await readFile(new URL('../package.json',import.meta.url),'utf8'));
const release=JSON.parse(await readFile(new URL('../src/lib/release-notes.json',import.meta.url),'utf8'));
assert.equal(release.version,manifest.version,'Write release notes for this exact version before building.');
assert.equal(typeof release.notes,'string');
assert(release.notes.trim(),'Release notes cannot be empty.');
console.log(`Offline release notes checked for ${release.version}.`);
