// Run the unchanged supplied ServerPC module as a local contract fixture.
// This does not deploy a backend or test public DNS/account credentials.
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {createServer} from "node:http";
import net from "node:net";
import {once} from "node:events";
import {copyFile,mkdtemp,mkdir,rm,writeFile} from "node:fs/promises";
import path from "node:path";
import {fileURLToPath,pathToFileURL} from "node:url";
import express from "express";
import {WebSocket} from "ws";
const root=path.dirname(path.dirname(fileURLToPath(import.meta.url)));
assert.ok(process.env.SPUDZWARE_SERVERPC_REFERENCE,"Set SPUDZWARE_SERVERPC_REFERENCE to backend/local-host-service.js from the supplied ServerPC ZIP");
const fixture=await mkdtemp(path.join(root,"tests",".serverpc-harness-"));
const module=path.join(fixture,"local-host-service.mjs");
await copyFile(process.env.SPUDZWARE_SERVERPC_REFERENCE,module);
const dataDir=path.join(fixture,"data");await mkdir(dataDir);
const reserve=net.createServer();reserve.listen(0,"127.0.0.1");await once(reserve,"listening");
const relayPort=reserve.address().port;await new Promise(resolve=>reserve.close(resolve));
process.env.SPUDZWARE_LOCAL_HOST_TOKEN_SECRET=crypto.randomBytes(48).toString("hex");
process.env.SPUDZWARE_LOCAL_HOST_RELAY_PORT_START=String(relayPort);
process.env.SPUDZWARE_LOCAL_HOST_RELAY_PORT_END=String(relayPort);
const {createLocalHostService}=await import(pathToFileURL(module).href);
const app=express();app.use(express.json({limit:"64kb"}));
const session=crypto.randomBytes(32).toString("hex"),other=crypto.randomBytes(32).toString("hex");
const bridges=[];
const service=createLocalHostService({app,dataDir,
  requireUser(req,res){if(req.headers.authorization===`Bearer ${session}`)return {id:"fixture-owner"};if(req.headers.authorization===`Bearer ${other}`)return {id:"fixture-other"};res.status(401).json({error:"Fixture authentication required"});return null;},
  requireDeveloper(){return true;},hostnameIsTakenExternal(){return false;},
  async bridgeJson(endpoint,body){bridges.push({endpoint,body});return {ok:true};},
});
const http=createServer(app),wss=service.attachWebSocketServer(http);
http.listen(0,"127.0.0.1");await once(http,"listening");
const origin=`http://127.0.0.1:${http.address().port}`;
const checks=[],players=[];let agent,serverId;
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms));
function pass(check){checks.push({check,status:"passed"});}
async function api(method,endpoint,body,auth=session){const response=await fetch(origin+endpoint,{method,headers:{"Content-Type":"application/json",...(auth?{Authorization:`Bearer ${auth}`}:{})},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(8000)});const text=await response.text();return {status:response.status,body:text?JSON.parse(text):null};}
function inbox(socket){const messages=[];socket.on("message",(data,binary)=>messages.push({binary,data:binary?Buffer.from(data):JSON.parse(String(data))}));return async predicate=>{const deadline=Date.now()+8000;while(Date.now()<deadline){const index=messages.findIndex(predicate);if(index>=0)return messages.splice(index,1)[0];await wait(10);}throw new Error("Protocol fixture timed out");};}
function decode(frame){const n=frame.readUInt16BE(0);return {id:frame.subarray(2,2+n).toString("utf8"),bytes:frame.subarray(2+n)};}
function encode(id,bytes){const key=Buffer.from(id,"utf8"),prefix=Buffer.alloc(2);prefix.writeUInt16BE(key.length);return Buffer.concat([prefix,key,bytes]);}
async function bytesFrom(socket,size){let bytes=Buffer.alloc(0);const deadline=Date.now()+8000;while(bytes.length<size&&Date.now()<deadline){const chunk=socket.read(size-bytes.length);if(chunk)bytes=Buffer.concat([bytes,chunk]);else await wait(10);}assert.equal(bytes.length,size);return bytes;}
async function until(predicate){const deadline=Date.now()+8000;while(Date.now()<deadline){if(await predicate())return;await wait(20);}throw new Error("Fixture state timed out");}
try{
  const c=await api("GET","/api/launcher/local-host/capabilities",undefined,null);
  assert.equal(c.status,200);assert.equal(c.body.protocolVersion,1);assert.equal(c.body.websocketUrl,"wss://api.spudzware.net/api/launcher/local-host/tunnel");
  assert.equal((await api("GET","/api/launcher/local-host/servers",undefined,null)).status,401);
  pass("Protocol capabilities and separately authenticated listing");
  const settings={ramMb:8192,viewDistance:16,simulationDistance:10,maxPlayers:70,preferredLocalPort:25565,minecraftVersion:"1.21.8",software:"paper",javaArgs:""};
  const created=await api("POST","/api/launcher/local-host/servers",{name:"Contract fixture",subdomain:"contract-fixture",settings});
  assert.equal(created.status,201);serverId=created.body.server.id;
  assert.deepEqual(created.body.server.settings,settings);assert.equal(created.body.server.relayPort,relayPort);
  const endpoint=`/api/launcher/local-host/servers/${serverId}`;
  assert.equal((await api("GET","/api/launcher/local-host/servers")).body.servers.length,1);
  assert.equal((await api("GET",endpoint+"/status")).body.server.id,serverId);
  assert.equal((await api("GET",endpoint+"/status",undefined,other)).status,403);
  pass("Create/list/status preserve saved settings and enforce ownership");
  const deviceId=crypto.randomUUID();
  const credential=await api("POST",endpoint+"/agent-token",{deviceId,deviceName:"Gaming PC"});
  const renewed=await api("POST",endpoint+"/agent-token",{deviceId,deviceName:"Gaming PC"});
  assert.equal(credential.status,200);assert.notEqual(credential.body.token,session);assert.notEqual(credential.body.token,renewed.body.token);
  const claims=JSON.parse(Buffer.from(credential.body.token.split(".")[0],"base64url"));
  assert.equal(claims.typ,"spudz-local-host");assert.equal(claims.serverId,serverId);assert.equal(claims.deviceId,deviceId);assert.equal(claims.exp-claims.iat,30*60*1000);
  pass("Agent credentials are scoped, short lived, separate and renewed");
  agent=new WebSocket(`ws://127.0.0.1:${http.address().port}/api/launcher/local-host/tunnel?token=${encodeURIComponent(renewed.body.token)}`);
  const take=inbox(agent);await once(agent,"open");
  const welcome=(await take(x=>!x.binary&&x.data.type==="welcome")).data;
  assert.equal(welcome.protocolVersion,1);assert.equal(welcome.serverId,serverId);assert.deepEqual(welcome.settings,settings);
  const telemetry={localPort:25566,serverRunning:true,players:null,ramUsedMb:null,ramLimitMb:8192};
  agent.send(JSON.stringify({type:"heartbeat",telemetry}));agent.send(JSON.stringify({type:"server_state",status:"online",telemetry}));
  await until(async()=> (await api("GET",endpoint+"/status")).body.server.telemetry?.localPort===25566);
  assert.equal((await api("GET",endpoint+"/status")).body.server.telemetry.players,null);
  pass("WebSocket welcome and telemetry preserve unknown values");
  const changed={...settings,ramMb:10240,viewDistance:20};
  assert.equal((await api("PATCH",endpoint,{settings:changed})).status,200);
  assert.deepEqual((await take(x=>!x.binary&&x.data.type==="settings_update")).data.settings,changed);
  const action=await api("POST",endpoint+"/action",{action:"status"});
  const command=(await take(x=>!x.binary&&x.data.type==="command")).data;
  assert.equal(command.commandId,action.body.commandId);assert.equal(command.serverId,serverId);
  agent.send(JSON.stringify({type:"command_result",commandId:command.commandId,action:"status",ok:true,message:"Protocol fixture response"}));
  await until(async()=> (await api("GET",endpoint+"/status")).body.server.lastEvent?.commandId===command.commandId);
  pass("Settings push and correlated command/result dispatch");
  for(let i=0;i<2;i++){const socket=net.createConnection({host:"127.0.0.1",port:relayPort});players.push(socket);await once(socket,"connect");socket.fixtureId=(await take(x=>!x.binary&&x.data.type==="tcp_open")).data.connectionId;}
  assert.notEqual(players[0].fixtureId,players[1].fixtureId);
  for(const [i,socket] of players.entries()){const raw=Buffer.from([i,0,255,128,13,10,127]);socket.write(raw);const frame=(await take(x=>x.binary&&decode(x.data).id===socket.fixtureId)).data;assert.deepEqual(decode(frame).bytes,raw);assert.equal(frame.readUInt16BE(0),Buffer.byteLength(socket.fixtureId));agent.send(encode(socket.fixtureId,raw));assert.deepEqual(await bytesFrom(socket,raw.length),raw);}
  const closed=once(players[0],"close");agent.send(JSON.stringify({type:"tcp_close",connectionId:players[0].fixtureId}));await closed;
  assert.equal(players[1].destroyed,false);agent.send(encode(players[1].fixtureId,Buffer.from("still-connected")));assert.equal((await bytesFrom(players[1],15)).toString(),"still-connected");
  pass("Two actual raw TCP streams use exact framing and independent close");
  const allClosed=once(players[1],"close");agent.close();await allClosed;
  await until(async()=> (await api("GET",endpoint+"/status")).body.server.status==="offline");
  assert.equal((await api("POST",endpoint+"/action",{action:"start"})).status,409);
  pass("Tunnel disconnect closes remaining player sockets and reports offline");
  assert.equal((await api("DELETE",endpoint)).body.ok,true);serverId=undefined;
  assert.equal((await api("GET",endpoint+"/status")).status,404);assert.ok(bridges.some(x=>x.endpoint==="/network/local-host/delete"));
  pass("Delete releases fixture route and relay; bridge calls stay isolated");
  const update="/api/launcher/update/latest?channel=stable&platform=windows-x86_64&currentVersion=0.2.0";
  assert.equal((await api("GET",update,undefined,null)).status,404);
  assert.equal((await api("POST","/api/developer/launcher/releases",{version:"0.2.1",platforms:{}})).status,400);
  await writeFile(path.join(dataDir,"launcher-releases.json"),JSON.stringify({channels:{stable:{version:"0.2.1",platforms:{"windows-x86_64":{file:"unsigned-fixture.exe"}}}}}));
  assert.equal((await api("GET",update,undefined,null)).status,404);
  assert.equal((await api("GET",update.replace("currentVersion=0.2.0","currentVersion=0.2.1"),undefined,null)).status,204);
  pass("Update registry rejects unsigned platforms and reports missing/current releases");
  const report={tested_at:new Date().toISOString(),status:"passed",scope:"Unchanged supplied ServerPC V1.22.8 local HTTP/WebSocket/TCP contract fixture; no production accounts, DNS, public routing or cryptographic update installation claim",checks};
  await writeFile(path.join(root,"tests","serverpc-contract-results.json"),JSON.stringify(report,null,2)+"\n");console.log(JSON.stringify(report,null,2));
}finally{
  players.forEach(x=>x.destroy());agent?.terminate();
  for(const id of service.records.keys())await api("DELETE",`/api/launcher/local-host/servers/${id}`).catch(()=>{});
  wss.clients.forEach(x=>x.terminate());await new Promise(resolve=>wss.close(resolve));
  http.closeAllConnections();await new Promise(resolve=>http.close(resolve));
  delete process.env.SPUDZWARE_LOCAL_HOST_TOKEN_SECRET;
  await rm(fixture,{recursive:true,force:true});
}
