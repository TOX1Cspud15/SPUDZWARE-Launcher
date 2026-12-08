// Controlled metadata/operation transport for production Home and configuration components only.
// It never authenticates, downloads Minecraft, starts a process, or claims a hardware result.
import { useState } from "react";
import { createRoot } from "react-dom/client";
import { AppContext } from "../src/lib/context";
import { Home } from "../src/pages/Home";
import { CreateWizard } from "../src/components/CreateWizard";
import { Modal } from "../src/components/ui";
import { defaultSettings, type Bootstrap, type Instance, type Loader, type OperationTask } from "../src/lib/types";
import "../src/styles.css";
import "../src/quality.css";
const ids=["00000000-0000-4000-8000-000000000001","00000000-0000-4000-8000-000000000002","00000000-0000-4000-8000-000000000003"];
const instance=(id:string,name:string,mc:string,loader:Loader,version:string|null):Instance=>({id,name,minecraft:mc,loader,loader_version:version,status:"not_installed",java_major:mc.startsWith("26")?25:21,ram_mb:4096,custom_java:null,jvm_args:[],favorite:false,vr:false,created_at:1,last_played:null,playtime_seconds:0,sessions:0,mods:[],background:null});
const data:Bootstrap={version:"0.4.1",settings:{...defaultSettings,selected_instance:ids[0]},instances:[instance(ids[0],"SPUDZ SMP","1.21.11","fabric","0.19.5"),instance(ids[1],"Quest VR","1.21.1","quilt","0.30.1"),instance(ids[2],"Vanilla Test","1.20.1","vanilla",null)],accounts:[],servers:[],java:[],tasks:[],issues:[],downloads:[],running:[],safe_start:false,settings_damaged:false,system:{os:"Windows",os_version:"UI fixture",arch:"x86_64",cpu:"Controlled fixture",gpu:"Not queried",ram_mb:16384},data_dir:"CONTROLLED-FIXTURE",vr:{steamvr_running:null,meta_runtime_running:null,headset:"NOT RUN",controllers:"NOT RUN",detail:"No headset"}};
const manifest={latest:{release:"26.3",snapshot:""},versions:["26.3","26.2","26.1.2","1.21.11","1.21.10","1.21.9","1.21.8","1.21.1","1.20.1","1.19.2"].map(id=>({id,type:"release",releaseTime:"2026-01-01",url:"https://piston-meta.mojang.com/CONTROLLED-FIXTURE"}))};
const fingerprint=(i:Instance)=>JSON.stringify([i.id,i.minecraft,i.loader,i.loader_version,i.vr]);
let refresh=()=>{},selection=()=>{},finish:((value:unknown)=>void)|undefined,reject:((reason:Error)=>void)|undefined;
const fixture={data,calls:[] as {action:string,payload:any}[],blockedLoader:"",repairReason:"",failNext:"", task:undefined as OperationTask|undefined,
  refresh:()=>refresh(),
  progress(stage:string,completed:number,total:number){if(!fixture.task)throw Error("No operation");fixture.task.step=stage;fixture.task.steps.push(stage);fixture.task.completed=completed;fixture.task.total=total;refresh();},
  complete(){if(!fixture.task)throw Error("No operation");fixture.task.status="completed";const i=data.instances.find(i=>i.id===fixture.task!.instance_id)!;i.status="ready";fixture.repairReason="";refresh();finish?.(structuredClone(i));},
  fail(component:string){fixture.task!.status="failed";fixture.task!.step=component;fixture.task!.error=`Controlled checksum failure: ${component}`;data.instances.find(i=>i.id===fixture.task!.instance_id)!.status="failed";refresh();reject?.(new Error(fixture.task!.error));},
  switch(id:string){data.settings.selected_instance=id;selection();refresh();},
};
Object.assign(window,{__UI_FLOW_FIXTURE__:fixture,__TAURI_INTERNALS__:{
  async invoke(command:string,args:any){if(command!=="dispatch")return null;const {action,payload}=args.request;fixture.calls.push({action,payload});
    const selected=data.instances.find(i=>i.id===payload.id)??data.instances.find(i=>i.id===data.settings.selected_instance);
    if(action==="versions")return structuredClone(manifest);
    if(action==="loaders")return ["vanilla","fabric","quilt","forge","neoforge"].map(loader=>({loader,supported:!(payload.minecraft==="26.3"&&loader===fixture.blockedLoader),reason:"Unavailable in controlled metadata",versions:loader==="vanilla"?[]:[{version:"TEST-ONLY-2",stable:true},{version:"TEST-ONLY-1",stable:true}]}));
    if(action==="select_instance"){data.settings.selected_instance=payload.id;selection();return null;}
    if(action==="instance_runtime_state")return {instanceId:selected!.id,fingerprint:fingerprint(selected!),status:fixture.task?.instance_id===selected!.id&&["running","cancelling"].includes(fixture.task.status)?"INSTALLING":selected!.status==="ready"?(fixture.repairReason?"REPAIR REQUIRED":"READY"):selected!.status==="update_available"?"UPDATE AVAILABLE":selected!.status==="failed"?fixture.task?.status==="cancelled"?"INSTALLATION PAUSED":"REPAIR REQUIRED":"NOT INSTALLED",playEnabled:selected!.status==="ready"&&!fixture.repairReason,resumable:fixture.task?.status==="cancelled",reason:fixture.repairReason,task:fixture.task};
    if(action==="instance_update_review"){const draft={...selected!,minecraft:payload.minecraft,loader:payload.loader,loader_version:payload.loader==="vanilla"?null:payload.loader_version,java_major:payload.minecraft.startsWith("26")?25:21};return {originalFingerprint:fingerprint(selected!),instance:draft,vivecraft:null,platform:"Windows desktop",renderer:"Desktop OpenGL",knownDownloadBytes:512000000,estimateComplete:false,components:["Minecraft client","Minecraft libraries","Assets","Java runtime","Selected loader","Native libraries","Validate installation"],warning:"User folders are preserved. Controlled metadata for interface tests only."};}
    if(action==="instance_update_apply"){if(payload.originalFingerprint!==fingerprint(selected!)||selected!.id!==data.settings.selected_instance)throw Error("The instance changed while you were reviewing. Open the picker again.");Object.assign(selected!,{minecraft:payload.minecraft,loader:payload.loader,loader_version:payload.loader==="vanilla"?null:payload.loader_version,java_major:payload.minecraft.startsWith("26")?25:21,status:"update_available"});refresh();return structuredClone(selected);}
    if(action==="create_instance_draft"){const i=instance(crypto.randomUUID(),payload.name,payload.minecraft,payload.loader,payload.loader_version);data.instances.push(i);data.settings.selected_instance=i.id;selection();refresh();return structuredClone(i);}
    if(action==="instance_install"){fixture.task={id:crypto.randomUUID(),action,label:"Install Minecraft runtime",instance_id:payload.id,status:"running",step:"Downloading and verifying the Minecraft client",completed:128,total:512,unit:"files",steps:["Downloading and verifying the Minecraft client"],started:Date.now()/1000,ended:null,cancellable:true,error:null};data.tasks.unshift(fixture.task);refresh();return new Promise((resolve,fail)=>{finish=resolve;reject=fail;});}
    if(action==="cancel_task"){fixture.task!.status="cancelled";selected!.status="failed";refresh();reject?.(new Error("Controlled pause; cached downloads retained"));return null;}
    if(action==="instance_start_over"){selected!.status="not_installed";refresh();return structuredClone(selected);}
    throw Error(`Unexpected controlled request ${action}`);
  }
}});
function Fixture(){const [version,setVersion]=useState(0),[selectedId,setSelectedId]=useState(data.settings.selected_instance!),[wizard,setWizard]=useState(false),[dialog,setDialog]=useState("");
  refresh=()=>setVersion(v=>v+1);selection=()=>setSelectedId(data.settings.selected_instance!);
  const snapshot=structuredClone(data),selected=snapshot.instances.find(i=>i.id===selectedId)??null;
  return <AppContext.Provider value={{data:snapshot,selected,settings:snapshot.settings,page:"home",jobs:[],navigate:(page,id)=>{if(id)fixture.switch(id);if(page!=="home")setDialog(page);},select:id=>{data.settings.selected_instance=id;setSelectedId(id);fixture.calls.push({action:"select_instance",payload:{id}});},reload:async()=>refresh(),run:async(_label,job)=>{try{return await job();}finally{refresh();}},confirm:async()=>true,notify:()=>{},create:()=>setWizard(true),signin:()=>setDialog("Minecraft account"),play:async(i,vr)=>{fixture.calls.push({action:"launch",payload:{id:i.id,vr}});},importPack:async()=>{}}}>
    <div className="fixture-shell" data-version={version}><header><strong><span>◆</span> SPUDZWARE</strong><small>YOUR WORLD. YOUR WAY.</small><button onClick={()=>setDialog("Settings")}>Settings</button></header><main><Home/></main><footer>CONTROLLED UI PREVIEW · NO LIVE DOWNLOADS, MICROSOFT ACCOUNT OR GAME</footer></div>
    {wizard&&<CreateWizard onClose={()=>setWizard(false)}/>}{dialog&&<Modal title={dialog} onClose={()=>setDialog("")}><p>The existing {dialog} feature remains available in the production launcher.</p></Modal>}
  </AppContext.Provider>;
}
createRoot(document.getElementById("root")!).render(<Fixture/>);
const styles=document.createElement("style");styles.textContent=`body{margin:0;min-width:0;overflow:auto;background:#09090f}.fixture-shell{max-width:1390px;margin:auto}.fixture-shell>header{height:83px;display:flex;align-items:center;gap:20px;padding:0 40px;border-bottom:1px solid #30263d;background:#0d0b13}.fixture-shell>header strong{font-size:20px;letter-spacing:.08em}.fixture-shell>header strong span{color:#b998f3}.fixture-shell>header small{color:#ac98c4;letter-spacing:.08em;font-size:11px}.fixture-shell>header button{margin-left:auto;background:#201728;color:#ded1ed;border:1px solid #43314f;border-radius:10px;padding:12px 20px}.fixture-shell>main{padding:32px 40px}.fixture-shell>footer{text-align:center;padding:20px;color:#877897;font-size:10px;letter-spacing:.08em}@media(max-width:680px){.fixture-shell>header{padding:0 20px;height:70px}.fixture-shell>header small{display:none}.fixture-shell>main{padding:25px 20px}.fixture-shell>header strong{font-size:17px}}`;document.head.appendChild(styles);
