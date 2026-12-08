// Read-only local RPC handshake. Never retain account fields from Discord's READY frame.
import net from 'node:net';import {writeFile} from 'node:fs/promises';
const application='1372412142082457712';
async function probe(index){return await new Promise(resolve=>{
 const socket=net.createConnection(`\\\\?\\pipe\\discord-ipc-${index}`);let buffer=Buffer.alloc(0),done=false;
 const finish=value=>{if(done)return;done=true;clearTimeout(timer);socket.destroy();resolve(value);};
 const timer=setTimeout(()=>finish(null),1500);
 socket.once('connect',()=>{const body=Buffer.from(JSON.stringify({v:1,client_id:application})),header=Buffer.alloc(8);header.writeUInt32LE(body.length,4);socket.write(Buffer.concat([header,body]));});
 socket.on('error',()=>finish(null));socket.on('data',chunk=>{buffer=Buffer.concat([buffer,chunk]);if(buffer.length>65544)return finish(null);if(buffer.length<8)return;const n=buffer.readUInt32LE(4);if(n>65536)return finish(null);if(buffer.length<8+n)return;try{const reply=JSON.parse(buffer.subarray(8,8+n));finish({opcode:buffer.readUInt32LE(0),ready:reply.evt==='READY',error:reply.evt==='ERROR'});}catch{finish(null);}});
});}
let result=null;for(let index=0;index<10;index++){const response=await probe(index);if(response?.ready){result={...response,pipe:index};break;}}
const report={status:result?'passed':'unavailable',applicationId:application,readyHandshake:!!result,activityPublished:false,accountFieldsRetained:false};
await writeFile('Reports/desktop-discord0419/LIVE-DISCORD-HANDSHAKE.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
