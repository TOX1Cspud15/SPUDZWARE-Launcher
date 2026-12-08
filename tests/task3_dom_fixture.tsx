// Production React components with isolated API/state fixtures, no real installs.
import React,{act} from "react";import {createRoot} from "react-dom/client";
import {AppContext} from "../src/lib/context";import {RuntimeAction} from "../src/components/InstanceRuntime";import {Downloads} from "../src/pages/Downloads";import {Settings} from "../src/pages/Settings";import {defaultSettings} from "../src/lib/types";
const fixture={calls:[] as any[],task:null as any,planFingerprint:"f",callbacks:new Map<number,any>(),next:0};
const instance={id:"i",name:"Spudz",minecraft:"1.21.1",loader:"fabric",loader_version:"0.19.3",java_major:21,vr:false,mods:[],status:"installing"};
Object.assign(window,{__TASK3_DOM__:fixture,__TAURI_EVENT_PLUGIN_INTERNALS__:{unregisterListener(_event:string,id:number){fixture.callbacks.delete(id);}},__TAURI_INTERNALS__:{transformCallback(fn:any){const id=++fixture.next;fixture.callbacks.set(id,fn);return id;},unregisterCallback(id:number){fixture.callbacks.delete(id);},async invoke(command:string,args:any){if(command==="plugin:event|listen")return args.handler;if(command==="plugin:event|unlisten")return null;const {action,payload}=args.request;fixture.calls.push({action,payload});if(action==="instance_update_review")return {originalFingerprint:fixture.planFingerprint,instance,platform:"Windows x64",renderer:"OpenGL",vivecraft:null,knownDownloadBytes:1000,components:[]};if(action==="spudzware_account_status")return {connected:false};if(action==="pause_task"||action==="cancel_task"||action==="instance_retry_validation")return null;throw new Error("Isolated API action not available: "+action);}}});
let root:any,lastApp:any;
export async function render(mode:string,task:any,developer=false,planFingerprint="f"){
 fixture.task=task;fixture.planFingerprint=planFingerprint;fixture.calls=[];if(root)await act(async()=>root.unmount());document.body.innerHTML='<div id="root"></div>';root=createRoot(document.getElementById("root")!);
 const settings={...defaultSettings,developer_mode:developer};const downloads=Array.from({length:1000},(_,i)=>({id:String(i),operation_id:task?.id,label:"Raw internal asset "+i,status:"complete",received:100}));const app={data:{tasks:task?[task]:[],downloads,system:{ram_mb:16384},running:[],java:[],instances:[instance],accounts:[],version:"0.4.1"},settings,jobs:[],reload:async()=>{},confirm:async()=>false,notify:()=>{},navigate:()=>{},run:async(_label:string,work:any)=>work(),play:()=>{},signin:()=>{}};
 lastApp=app;
 const view=mode==="runtime"?<RuntimeAction instance={instance as any} runtime={{task,state:{instanceId:"i",status:task?.installation?.state??"NOT INSTALLED",playEnabled:false},checking:false,error:""} as any}/>:mode==="downloads"?<Downloads/>:<Settings initialCategory={mode==="accounts"?"Accounts":"Advanced"}/>;
 await act(async()=>{root.render(<AppContext.Provider value={app as any}>{view}</AppContext.Provider>);await new Promise(r=>setTimeout(r,0));});
}
export async function advance(task:any,verified:boolean){const app={...lastApp,data:{...lastApp.data,tasks:[task]}};await act(async()=>{root.render(<AppContext.Provider value={app}><RuntimeAction instance={instance as any} runtime={{task,state:{instanceId:"i",status:verified?"READY":task.status==="complete"?"REPAIR REQUIRED":task.installation?.state??"INTERRUPTED",playEnabled:verified},checking:false,error:""} as any}/></AppContext.Provider>);await new Promise(r=>setTimeout(r,0));});}
export async function click(text:string){const button=[...document.querySelectorAll("button")].find(b=>b.textContent?.trim()===text);if(!button)throw new Error("Missing button "+text);await act(async()=>{button.click();await new Promise(r=>setTimeout(r,0));});}
export async function toggleDeveloper(){const button=document.querySelector<HTMLButtonElement>('button[role="switch"]');if(!button)throw new Error("Missing developer toggle");await act(async()=>{button.click();await new Promise(r=>setTimeout(r,0));});}
export async function close(){if(root)await act(async()=>root.unmount());}

export { mergeTask, taskEvent, taskSnapshot } from "../src/lib/task-state";
export { installStatus } from "../src/lib/installation-state";
export function calls(){return fixture.calls;}

export {groupedOperations} from "../src/pages/Downloads";
