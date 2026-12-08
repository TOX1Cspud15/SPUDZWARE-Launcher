import type { OperationTask } from "./types";
export type ComponentState = "QUEUED"|"DOWNLOADING"|"INSTALLING"|"VERIFYING"|"COMPLETE"|"FAILED"|"PAUSED";
export const installActions=["instance_install","repair_instance","create_instance","vr_create","instance_retry_validation","pack_import","pack_import_options","pack_resume","pack_resolve_preview","pack_update"];
export function latestInstall(tasks:OperationTask[],id?:string){return tasks.filter(t=>t.instance_id===id&&installActions.includes(t.action)).sort((a,b)=>Number(["running","cancelling"].includes(b.status))-Number(["running","cancelling"].includes(a.status))||b.started-a.started)[0];}
// Keep the worker's completed snapshot while the separate readiness check finishes.
export function matchingInstall(task:OperationTask|undefined,fingerprint:string|undefined){
 if(!task)return undefined;
 return ["running","cancelling"].includes(task.status)||!task.installation||task.installation.fingerprint===fingerprint?task:undefined;
}
export function installationSteps(task:OperationTask|undefined,vr:boolean){
 const rows=task?.installation?.components;
 if(rows)return rows;
 return [["prepare","Prepare installation"],["java","Java runtime"],["minecraft","Minecraft client"],["loader","Selected loader"],["libraries","Minecraft libraries"],["natives","Native libraries"],["assets","Game assets"],...(vr?[["vr","Vivecraft"]]:[]),["configure","Configure installation"],["validate","Validate installation"]].map(([id,name])=>({id,name,status:"QUEUED" as ComponentState,reused:false}));
}
export function installStatus(task?:OperationTask){
 if(!task)return "SYNCING PROGRESS";
 if(task.status==="cancelling")return task.control_requested==="pause"?"PAUSING":"CANCELLING";
 if(task.status==="running"||task.status==="queued"){
  const state=task.installation?.state;
  if(state&&["PREPARING","DOWNLOADING","INSTALLING","VALIDATING","RESUMING"].includes(state))return state;
  return task.download_summary?.speed?"DOWNLOADING":"PREPARING";
 }
 if(task.status==="complete")return task.installation&&task.installation.state!=="READY"?"REPAIR REQUIRED":"READY";
 return ({paused:"PAUSED",cancelled:"CANCELLED",interrupted:"INTERRUPTED",needs_attention:"NEEDS ATTENTION",failed:"REPAIR REQUIRED"}[task.status]??"SYNCING PROGRESS");
}
export function friendlyStage(task:OperationTask){
 if(task.status==="cancelling")return task.control_requested==="pause"?"Stopping transfers safely…":"Cancelling work safely…";
 if(task.status==="paused")return "Paused. Verified downloads are retained.";
 if(task.status==="cancelled")return "Cancelled. Keep this incomplete instance or remove it.";
 if(task.status==="interrupted")return "Previous session ended. Resume this installation.";
 if(task.status==="complete")return "Complete";
 return task.step||"Preparing installation…";
}
