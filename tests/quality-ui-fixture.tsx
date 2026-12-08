// Isolated interface fixtures. Never imported by production; no live account, server or game.
import {createRoot} from "react-dom/client";
import {App} from "../src/App";
import {defaultSettings} from "../src/lib/types";
import {launcherVersion} from "../src/lib/version";
import "../src/styles.css";
import "../src/quality.css";

const verified={id:"12345678123441238123123456789abc",username:"FixturePlayer",expires_at:Math.floor(Date.now()/1000)+3600,last_used:0,authentication_method:"browser"};
const mods=Array.from({length:6},(_,i)=>({project_id:`fixture-${i}`,version_id:`fixture-version-${i}`,name:`Interface fixture mod ${i+1}`,version:"1.0",filename:`fixture-${i}.jar`,enabled:i!==5,kind:"mod",hashes:{},url:"",published:"2026-01-01"}));
const instance={id:"fixture-instance",name:"Violet Valley",minecraft:"1.20.1",loader:"fabric",loader_version:"0.16.14",status:"ready",java_major:17,ram_mb:4096,custom_java:null,jvm_args:[],favorite:true,vr:false,created_at:0,last_played:null,playtime_seconds:0,sessions:0,mods,background:null};
const data:any={instances:[instance],accounts:[verified],settings:{...defaultSettings,selected_instance:instance.id,selected_account:verified.id},servers:[],java:[],system:{os:"Windows",os_version:"Interface fixture",arch:"x86_64",ram_mb:16384,cpu:"Fixture",gpu:"Fixture"},tasks:[],issues:[],safe_start:false,settings_damaged:false,downloads:[],running:[],vr:{steamvr_running:null,meta_runtime_running:null,headset:"Not tested",controllers:"Not tested",detail:"Interface fixture only"},data_dir:"C:/InterfaceFixture",version:launcherVersion,microsoft_publisher:{clientId:"bc47c2df-bfa1-4ae4-8968-51e5a424ac21",authority:"consumers",configured:true}};
const callbacks=new Map<number,{event:string;fn:(v:any)=>void}>();let next=0;
const fixture={data,calls:[] as string[],pendingLaunch:null as null|{resolve:(v:any)=>void;reject:(v:any)=>void},emit(topic:string,value:any){for(const {event,fn} of callbacks.values())if(event==="launcher-event")fn({event,id:0,payload:{topic,data:value}});},setAccount(mode:string){data.accounts=mode==="missing"?[]:mode==="invalid"?[{...verified,id:"invalid-id"}]:mode==="expired"?[{...verified,expires_at:1}]:[{...verified}];this.emit("changed",{});}};
Object.assign(window,{__QUALITY_FIXTURE__:fixture,__TAURI_EVENT_PLUGIN_INTERNALS__:{unregisterListener(_event:string,id:number){callbacks.delete(id);}},__TAURI_INTERNALS__:{metadata:{currentWindow:{label:"main"},currentWebview:{label:"main"}},transformCallback(fn:(v:any)=>void){const id=++next;callbacks.set(id,{event:"",fn});return id;},unregisterCallback(id:number){callbacks.delete(id);},async invoke(command:string,args:any){
 if(command==="plugin:event|listen"){const callback=callbacks.get(args.handler);if(callback)callback.event=args.event;return args.handler;}
 if(command==="plugin:event|unlisten"){callbacks.delete(args.eventId);return null;}
 if(command.startsWith("plugin:window|"))return null;
 if(command!=="dispatch")throw new Error(`Unexpected fixture command ${command}`);
 const {action,payload}=args.request;fixture.calls.push(action);
 if(action==="bootstrap")return structuredClone(data);
 if(action==="save_settings"){data.settings={...payload};return null;}
 if(action==="spudzware_account_status")return {connected:false,id:null,name:null,message:"Interface fixture — no live service account"};
 if(action==="local_host_list")return {account:{connected:false,id:null},servers:[],error:null};
 if(action==="mod_updates")return [];
 if(action==="launcher_update_check")return {status:"idle",current_version:launcherVersion};
 if(action==="launch")return new Promise((resolve,reject)=>{fixture.pendingLaunch={resolve,reject};});
 throw new Error(`Unexpected fixture action ${action}`);
}}});
createRoot(document.getElementById("root")!).render(<App/>);
const watermark=document.createElement("div");watermark.textContent="INTERFACE FIXTURE · NO LIVE ACCOUNT OR GAME";Object.assign(watermark.style,{position:"fixed",bottom:"8px",right:"12px",zIndex:"9999",fontSize:"9px",padding:"5px 8px",borderRadius:"5px",background:"#09090fee",color:"#b7accb",letterSpacing:"1px",pointerEvents:"none"});document.body.appendChild(watermark);
