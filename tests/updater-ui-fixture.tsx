// Isolated test bridge: no real installer, account, private key, server or production API.
import {useState} from "react";
import {createRoot} from "react-dom/client";
import {AppContext} from "../src/lib/context";
import {LauncherUpdates} from "../src/components/LauncherUpdates";
import "../src/styles.css";
const initial={currentVersion:"0.4.0",channel:"stable",keyConfigured:true,installSupported:true,checked:true,available:false,status:"up_to_date",downloadReady:false};
const fixture={value:{...initial} as any,calls:[] as any[],callbacks:new Map<number,{event?:string;fn:(value:unknown)=>void}>(),pending:new Map<string,{resolve:(v:unknown)=>void;reject:(e:unknown)=>void}>(),delay:false,failDownload:false,confirmResult:false,confirmCalls:0,running:[] as string[],hosting:0,refresh:()=>{},emit:(event:string,payload:unknown)=>{for(const item of fixture.callbacks.values())if(item.event===event)item.fn({event,id:0,payload});}};
let callback=0;
Object.assign(window,{__UPDATER_FIXTURE__:fixture,__TAURI_EVENT_PLUGIN_INTERNALS__:{unregisterListener(_event:string,id:number){fixture.callbacks.delete(id);}},__TAURI_INTERNALS__:{
 transformCallback(fn:(v:unknown)=>void){const id=++callback;fixture.callbacks.set(id,{fn});return id;},unregisterCallback(id:number){fixture.callbacks.delete(id);},
 async invoke(command:string,args:any){
  if(command==="plugin:event|listen"){fixture.callbacks.get(args.handler)!.event=args.event;return args.handler;}
  if(command==="plugin:event|unlisten"){fixture.callbacks.delete(args.eventId);return null;}
  if(command!=="dispatch")throw new Error("Unexpected fixture command");
  const {action,payload}=args.request;fixture.calls.push({action,payload});
  if(action==="launcher_update_status"||action==="launcher_update_check")return {...fixture.value};
  if(action==="launcher_update_download"){
   if(fixture.failDownload)throw new Error("Update verification failed. The update was not installed.");
   fixture.emit("launcher-update-progress",{received:100,total:1000,step:"Downloading update…",cancellable:true});
   if(fixture.delay)return new Promise((resolve,reject)=>fixture.pending.set(payload.attemptId,{resolve,reject}));
   fixture.value={...fixture.value,downloadReady:true,status:"downloaded"};return {...fixture.value};
  }
  if(action==="launcher_update_cancel"){fixture.pending.get(payload.attemptId)?.reject(new Error("Update download cancelled."));fixture.pending.delete(payload.attemptId);return null;}
  if(action==="launcher_update_install")return {installed:true,restartRequired:true};
  throw new Error("Unexpected fixture action");
 }
}});
function Fixture(){const [visible,setVisible]=useState(true),[version,render]=useState(0);fixture.refresh=()=>render(n=>n+1);
 const context={data:{version:"0.4.0",running:fixture.running,hosting_active:fixture.hosting},confirm:async()=>{fixture.confirmCalls++;return fixture.confirmResult;}} as any;
 return <AppContext.Provider value={context}><main style={{padding:24,maxWidth:1100,margin:"auto"}}><p>UPDATER INTERFACE TEST — no real installer</p><button onClick={()=>setVisible(v=>!v)}>Toggle updater page</button>{visible&&<div key={version}><LauncherUpdates/></div>}</main></AppContext.Provider>;
}
createRoot(document.getElementById("root")!).render(<Fixture/>);
