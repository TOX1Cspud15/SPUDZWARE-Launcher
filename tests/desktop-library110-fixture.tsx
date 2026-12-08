// Production App/components with an isolated, public-data-only native bridge.
// No installed accounts, worlds, network services, or game processes are accessed.
import { createRoot } from "react-dom/client";
import { App } from "../src/App";
import { defaultSettings } from "../src/lib/types";
import manifest from "../package.json";
const ids = ["11000000-0000-4000-8000-000000000001", "11000000-0000-4000-8000-000000000002", "11000000-0000-4000-8000-000000000003"];
const instance = (n:number,name:string,minecraft:string) => ({id:ids[n],name,minecraft,loader:"fabric",loader_version:"0.19.5",status:"ready",java_major:25,ram_mb:2048,custom_java:null,jvm_args:[],favorite:n===1,vr:false,created_at:1700000000,last_played:1700000000,playtime_seconds:60,sessions:1,mods:[],background:null});
const now=()=>Math.floor(Date.now()/1000);
const account={connected:true,id:"public-fixture",name:"Spuddy",message:null,deviceName:"Gaming PC"};
const host=(id:string,name:string,running:boolean,tunnel:string)=>({server:{id,name,subdomain:name.toLowerCase(),hostname:`${name.toLowerCase()}.spudzware.net`,settings:{ramMb:2048,viewDistance:10,simulationDistance:8,maxPlayers:20,preferredLocalPort:25565,minecraftVersion:"26.3",software:"fabric",javaArgs:""},status:running?"online":"offline",tunnelConnected:tunnel==="connected",deviceId:"fixture"},serverStatus:running?"online":"offline",tunnelStatus:tunnel,telemetry:{localPort:25565,players:running?2:null,ramUsedMb:running?700:null,ramLimitMb:2048,serverRunning:running},restartRequired:false,eulaAccepted:true,message:null,accountId:account.id});
const world=(n:number,folder:string,name:string,played:number,quick=true)=>({instance_id:ids[n],instance_name:["My Minecraft","Harbour Survival","Creative Workshop"][n],minecraft:["26.3","1.21.1","1.19"][n],loader:"fabric",folder,name,last_played:played,modified:played,version:["26.3","1.21.1","1.19"][n],data_version:4500,mode:n===2?"Creative":"Survival",thumbnail:`/fixture/${folder}/icon.png`,quick_play:quick,warning:null});
let serial=0;
const f={ids,calls:[] as {action:string;payload:any}[],unexpected:[] as string[],callbacks:new Map<number,{event?:string;fn:(v:unknown)=>void}>(),
  holdSizes:false,sizeTasks:[] as any[],pendingSizes:new Map<string,(v:unknown)=>void>(),
  worlds:[world(1,"Harbour 世界","Harbour House",now()-3600),world(0,"Spudz survival","Spudz Survival",now()-86400),world(2,"Creative","Workshop",now()-172800,false)],
  hosts:[host("21000000-0000-4000-8000-000000000001","Friends",true,"connected"),host("21000000-0000-4000-8000-000000000002","Building",true,"unauthorized"),host("21000000-0000-4000-8000-000000000003","Creative",false,"disconnected")],
  data:{instances:[instance(0,"My Minecraft","26.3"),instance(1,"Harbour Survival","1.21.1"),instance(2,"Creative Workshop","1.19")],accounts:[{id:"fixture-account",username:"Player",expires_at:now()+36000,last_used:now(),java_owned:true,minecraft_profile_id:"0123456789abcdef0123456789abcdef",reauthentication_required:false,authentication_method:"browser"}],settings:{...defaultSettings,selected_instance:ids[0],selected_account:"fixture-account"},tasks:[],issues:[],safe_start:false,settings_damaged:false,running:[] as string[],downloads:[],servers:[],java:[],vr:{},system:{ram_mb:8192},data_dir:"D:/fixture-data",version:manifest.version,desktop:{preferences:{schema:1,home:{background:"instance",compact:false,pinned:[] as string[],custom_background:null as string|null},instances:{[ids[1]]:{group:"Survival",tags:["Friends"]},[ids[2]]:{group:"Creative",tags:["Building"]}}},background_path:null as string|null,error:null}},
  emit(event:string,payload:any){for(const item of f.callbacks.values())if(item.event===event)item.fn({event,id:0,payload});},
};
localStorage.setItem("spudzware-release-notes-seen",manifest.version);
Object.assign(window,{__LIBRARY_FIXTURE__:f,__TAURI_EVENT_PLUGIN_INTERNALS__:{unregisterListener(_event:string,id:number){f.callbacks.delete(id);}},__TAURI_INTERNALS__:{metadata:{currentWindow:{label:"main"},currentWebview:{label:"main"}},
 transformCallback(fn:(v:unknown)=>void){const id=++serial;f.callbacks.set(id,{fn});return id;},unregisterCallback(id:number){f.callbacks.delete(id);},convertFileSrc(){return "/fixture-image.svg";},
 async invoke(command:string,args:any){
   if(command==="plugin:event|listen"){f.callbacks.get(args.handler)!.event=args.event;return args.handler;}
   if(command==="plugin:event|unlisten"){f.callbacks.delete(args.eventId);return null;}
   if(command==="plugin:dialog|open")return "D:/fixture/custom.png";
   if(command!=="dispatch"){f.unexpected.push(command);throw new Error(`Unexpected fixture command ${command}`);}
   const {action,payload}=args.request;f.calls.push({action,payload});
   switch(action){
    case "bootstrap":return structuredClone(f.data);
    case "operation_tasks":return structuredClone(f.sizeTasks);
    case "cancel_task":{const task=f.sizeTasks.find(t=>t.id===payload.id);if(task){task.status="cancelled";f.pendingSizes.get(task.instance_id)?.([]);f.pendingSizes.delete(task.instance_id);}return null;}
    case "launcher_update_check":case "launcher_update_status":return {currentVersion:manifest.version,channel:"stable",keyConfigured:true,installSupported:true,checked:true,available:false,status:"up_to_date"};
    case "instance_runtime_state":return {instanceId:payload.id,fingerprint:"fixture",status:"READY",playEnabled:true,resumable:false,reason:"",checksDeferred:!!payload.navigation_only};
    case "select_instance":f.data.settings.selected_instance=payload.id;return null;
    case "save_instance":Object.assign(f.data.instances.find(i=>i.id===payload.id)!,payload);return {};
    case "desktop_organize":f.data.desktop.preferences.instances[payload.id]={group:payload.group.trim(),tags:[...new Set<string>(payload.tags.map((s:string)=>s.trim()))]};return structuredClone(f.data.desktop);
    case "desktop_home_save":Object.assign(f.data.desktop.preferences.home,payload);return structuredClone(f.data.desktop);
    case "desktop_home_background":f.data.desktop.preferences.home.custom_background="0".repeat(64)+".png";f.data.desktop.background_path="D:/fixture-data/settings/home-artwork/"+f.data.desktop.preferences.home.custom_background;return structuredClone(f.data.desktop);
    case "desktop_worlds":return {worlds:structuredClone(f.worlds),warnings:[]};
    case "desktop_recent_world":return structuredClone(f.worlds[0]);
    case "desktop_world_sizes":if(f.holdSizes){f.sizeTasks.push({id:`size-${payload.id}`,instance_id:payload.id,action:"desktop_world_sizes",status:"running"});return new Promise(resolve=>f.pendingSizes.set(payload.id,resolve));}await new Promise(r=>setTimeout(r,100));return payload.targets.map(([id,folder]:string[])=>({instance_id:id,folder,size:1024*1024*32,error:null}));
    case "desktop_world_open":return null;
    case "launch":f.data.running=[payload.id];return {minimize:false};
    case "launch_progress":return {running:true,windowVisible:true,log:""};
    case "local_host_list":return {account,servers:structuredClone(f.hosts),error:null};
    case "local_host_connection_check":{const server=f.hosts.find(s=>s.server.id===payload.id)!;return {checked_at:now(),hostname:server.server.hostname,local_port:server.telemetry.localPort,current:true,local:{ok:true,version:"26.3",error:null},public:{ok:true,version:"26.3",error:null},matches_local:true};}
    case "spudzware_account_status":return account;
    default:f.unexpected.push(action);throw new Error(`Unexpected fixture action ${action}`);
   }
 }
}});
createRoot(document.getElementById("root")!).render(<App/>);
