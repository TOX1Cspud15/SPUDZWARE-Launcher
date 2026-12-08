// Keep application/package versions consistent without updating dependency versions.
import {readFile,writeFile} from 'node:fs/promises';
import {fileURLToPath} from 'node:url';
import path from 'node:path';
const version=process.argv[2];
if(!/^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-((?:0|[1-9]\d*|\d*[A-Za-z-][0-9A-Za-z-]*)(?:\.(?:0|[1-9]\d*|\d*[A-Za-z-][0-9A-Za-z-]*))*))?$/.test(version??''))throw new Error('Provide an exact Stable or Beta release version, for example 0.4.13 or 0.4.13-beta.1.');
const root=path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const names=['package.json','package-lock.json','src-tauri/tauri.conf.json','crates/launcher-core/Cargo.toml','src-tauri/Cargo.toml','Cargo.lock'];
const changes=[];
for(const name of names){
 const file=path.join(root,name),old=await readFile(file,'utf8');let next;
 if(name.endsWith('.json')){const value=JSON.parse(old);value.version=version;if(name==='package-lock.json')value.packages[''].version=version;next=JSON.stringify(value,null,2)+'\n';}
 else if(name.endsWith('.toml')){next=old.replace(/(\[package\][\s\S]*?\nversion\s*=\s*)"[^"]+"/,`$1"${version}"`);if(next===old&&!old.includes(`version = "${version}"`))throw new Error(`Missing package version in ${name}`);}
 else {next=old;for(const packageName of ['launcher-core','spudzware-launcher']){const pattern=new RegExp(`(name = "${packageName}"\\nversion = )"[^"]+"`);if(!pattern.test(next))throw new Error(`Missing ${packageName} lock entry`);next=next.replace(pattern,`$1"${version}"`);}}
 changes.push({file,old,next});
}
const written=[];
try{for(const item of changes){await writeFile(item.file,item.next);written.push(item);}}
catch(e){for(const item of written.reverse())await writeFile(item.file,item.old);throw e;}
console.log(`Application and package versions set to ${version}; dependency versions preserved. Run the locked build before publishing.`);
