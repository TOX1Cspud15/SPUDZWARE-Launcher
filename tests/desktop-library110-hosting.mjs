// Exercise the production status model without accounts, DNS or live servers.
import ts from 'typescript';
import {readFile,writeFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
const source=await readFile('src/lib/hosting-state.ts','utf8');
const compiled=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}});
const model={};new Function('exports',compiled.outputText)(model);
const server={server:{hostname:'friends.spudzware.net'},serverStatus:'online',tunnelStatus:'connected',telemetry:{serverRunning:true,localPort:25565}};
const check={checked_at:1000,hostname:'friends.spudzware.net',local_port:25565,current:true,local:{ok:true,error:null},public:{ok:true,error:null},matches_local:true};
const cases=[
 ['No public probe is not a successful player check',server,undefined,'pending','Not checked'],
 ['Fresh matching local/public statuses are reported as responding',server,check,'success','Server responding'],
 ['A disconnected relay invalidates an earlier matching result',{...server,tunnelStatus:'disconnected'},check,'pending','Check again'],
 ['A stopped Minecraft process invalidates an earlier result',{...server,serverStatus:'offline',telemetry:{...server.telemetry,serverRunning:false}},check,'pending','Check again'],
 ['Another public hostname never inherits success',{...server,server:{hostname:'other.spudzware.net'}},check,'pending','Check again'],
 ['A changed local port invalidates success',{...server,telemetry:{...server.telemetry,localPort:25566}},check,'pending','Check again'],
 ['A route that reaches a holding server is not considered a match',server,{...check,matches_local:false},'error','Different server response'],
 ['A public timeout is actionable while Minecraft remains local',server,{...check,public:{ok:false,error:'Timed out'}},'error','Public address not responding'],
 ['A failed local status cannot be hidden by a public response',server,{...check,local:{ok:false,error:'No local response'}},'error','Local server not responding'],
 ['A run that changed during the check is not current',server,{...check,current:false},'pending','Check again'],
];
for(const [name,state,probe,expected,label] of cases){const result=model.hostingJoinCheck(state,probe,1030);assert.equal(result.state,expected,name);assert.equal(result.label,label,name);}
assert.equal(model.hostingJoinCheck(server,check,1061).state,'pending');
assert.equal(model.hostingState({...server,tunnelStatus:'unauthorized'}).online,false);
const result={status:'passed',checks:cases.map(c=>c[0]).concat(['Results expire after 60 seconds','An unauthorized relay never reports Online']),liveServicesAccessed:false};
await writeFile((process.env.SPUDZWARE_REPORT_DIR??'Reports/desktop-library110')+'/HOSTING-CHECKS.json',JSON.stringify(result,null,2));console.log(JSON.stringify(result));
