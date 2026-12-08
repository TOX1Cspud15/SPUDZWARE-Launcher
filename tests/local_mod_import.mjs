import assert from 'node:assert/strict';
import ts from 'typescript';
import {readFile,writeFile} from 'node:fs/promises';
const source=await readFile('src/lib/local-mod-import.ts','utf8');
const js=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const {installLocalMod}=await import('data:text/javascript;base64,'+Buffer.from(js).toString('base64'));
const preview={sha256:'reviewed',errors:[],uncertain:false};
const upload={id:'target',path:'/local.jar',preview};
const plan={instance_id:'target',root_project:'api',items:[]};
const instance={id:'target'};const checks=[];
function bridge(current=preview,fail=''){const calls=[];return {calls,request:async(action,payload)=>{calls.push({action,payload});if(action===fail)throw Error('fixture failure');return action==='mod_upload_preview'?current:instance;}};}
let b=bridge();assert.equal(await installLocalMod(upload,false,[],b.request),instance);assert.deepEqual(b.calls.map(c=>c.action),['mod_upload_preview','import_file']);assert.equal(b.calls[1].payload.sha256,'reviewed');checks.push('Local import rechecks bytes and passes the reviewed checksum to the native importer');
b=bridge();await installLocalMod(upload,false,[plan],b.request);assert.deepEqual(b.calls.map(c=>c.action),['mod_upload_preview','install_mod_plan','import_file']);checks.push('Required dependencies install before the local mod');
b=bridge();await installLocalMod(upload,false,[{...plan,upload_sha256:'reviewed'}],b.request);assert.deepEqual(b.calls.map(c=>c.action),['mod_upload_preview','install_mod_plan']);checks.push('Exact recognized upload uses one managed installation without a duplicate local copy');
b=bridge({...preview,sha256:'changed'});await assert.rejects(installLocalMod(upload,false,[plan],b.request),/changed/);assert.equal(b.calls.length,1);checks.push('Changed local bytes block all installation mutations');
b=bridge();await assert.rejects(installLocalMod(upload,false,[{...plan,instance_id:'other'}],b.request),/different upload or instance/);assert.equal(b.calls.length,1);checks.push('A dependency plan cannot change a different instance');
b=bridge(preview,'install_mod_plan');await assert.rejects(installLocalMod(upload,false,[plan],b.request),/fixture failure/);assert.equal(b.calls.some(c=>c.action==='import_file'),false);checks.push('Failed dependency setup does not proceed to a misleading successful root import');
b=bridge({...preview,uncertain:true});await assert.rejects(installLocalMod(upload,false,[],b.request),/warnings/);assert.equal(b.calls.length,1);checks.push('New compatibility warnings require a fresh acknowledged review');
const result={status:'passed',checks};await writeFile('Reports/desktop-mod-import0411/IMPORT-FLOW-TESTS.json',JSON.stringify(result,null,2));console.log(JSON.stringify(result,null,2));
