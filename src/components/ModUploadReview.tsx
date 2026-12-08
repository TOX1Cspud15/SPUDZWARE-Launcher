import { useEffect, useState } from "react";
import { api, bytes } from "../lib/api";
import type { Instance, ModPlan } from "../lib/types";
import { Button, Field, Modal, Note } from "./ui";
export interface ModUploadPreview {
  filename:string; size:number; sha256:string;
  descriptors:{id:string;version:string;loader:string;minecraft:string[];client_only:boolean}[];
  minecraft:string; loader:string; warnings:string[]; errors:string[]; uncertain:boolean;
  suggested_profile?:{minecraft:string;loader:string;name:string}|null;
  dependencies?:{id:string;requirement:unknown;project:string|null}[];
}
export function ModUploadReview({preview,onClose,onInstall,path,targetId,instances,onTargetChange,onCreateProfile}:{
  preview:ModUploadPreview; onClose:()=>void; onInstall:(confirmed:boolean,plans:ModPlan[])=>void;
  path?:string; targetId?:string; instances?:Instance[]; onTargetChange?:(id:string)=>void; onCreateProfile?:()=>void;
}) {
  const [confirmed,setConfirmed]=useState(false),[automatic,setAutomatic]=useState(true);
  const [plans,setPlans]=useState<ModPlan[]>([]),[loading,setLoading]=useState(false),[error,setError]=useState("");
  const automaticIds=(preview.dependencies??[]).filter(d=>d.project).map(d=>d.project).join(",");
  useEffect(()=>{
    setConfirmed(false); setPlans([]); setError("");
    if(!targetId||!path||preview.errors.length>0){setLoading(false);return;}
    let active=true; setLoading(true);
    api<ModPlan[]>("mod_upload_dependency_plans",{id:targetId,path,sha256:preview.sha256})
      .then(value=>{if(active)setPlans(value);})
      .catch(e=>{if(active)setError(String(e));})
      .finally(()=>{if(active)setLoading(false);});
    return()=>{active=false;};
  },[preview.sha256,targetId,path,automaticIds]);
  const dependencies=Array.from(new Map(plans.flatMap(p=>p.items).map(item=>[item.version.id,item])).values());
  return <Modal wide title="Review uploaded mod" onClose={onClose} footer={<>
    <Button onClick={onClose}>Cancel</Button>
    <Button variant="primary" disabled={preview.errors.length>0||(preview.uncertain&&!confirmed)||(automatic&&(loading||!!error))}
      onClick={()=>onInstall(confirmed,automatic?plans:[])}>Install uploaded mod</Button>
  </>}>
    <p>{preview.filename} · {bytes(preview.size)}</p>
    {instances&&onTargetChange&&<Field label="Install into instance"><select value={targetId} onChange={e=>onTargetChange(e.target.value)}>
      {instances.map(i=><option key={i.id} value={i.id}>{i.name} · {i.minecraft} · {i.loader}</option>)}
    </select></Field>}
    <Note>Target: Minecraft {preview.minecraft} · {preview.loader}. A backup is created before installation. Your worlds and original upload stay in place.</Note>
    {preview.suggested_profile&&onCreateProfile&&<Note warning>
      This file declares Minecraft {preview.suggested_profile.minecraft} / {preview.suggested_profile.loader}. Use a matching instance for this version of the mod.
      <div className="button-row"><Button onClick={onCreateProfile}>Create {preview.suggested_profile.minecraft} / {preview.suggested_profile.loader} instance</Button></div>
      This prepares a separate instance; your existing instances are preserved.
    </Note>}
    <div className="review-list">{preview.descriptors.slice(0,100).map((d,n)=><div key={n}><span>{d.id}</span><strong>{d.version} · {d.loader} · {d.minecraft.join(" or ")||"Minecraft version unknown"}{d.client_only?" · client only":""}</strong></div>)}</div>
    {path&&targetId&&<label className="checkbox"><input type="checkbox" checked={automatic} onChange={e=>setAutomatic(e.target.checked)}/> Find and install required dependencies automatically</label>}
    {automatic&&loading&&<Note>Finding compatible dependency releases…</Note>}
    {automatic&&!!dependencies.length&&<div className="review-list">{dependencies.map(d=><div key={d.version.id}><span>{d.name}</span><strong>{d.version.version_number} · required dependency · {bytes(d.version.files.find(f=>f.primary)?.size??0)}</strong></div>)}</div>}
    {automatic&&error&&<Note warning>Dependencies could not be prepared: {error}. Retry this review or turn off automatic dependencies to import only the local file.</Note>}
    {(preview.dependencies??[]).filter(d=>!d.project).map(d=><Note warning key={d.id}>Also required: {d.id} {JSON.stringify(d.requirement)}. This upload does not identify an automatic download source; install a compatible release of this dependency.</Note>)}
    {preview.warnings.slice(0,100).map((w,n)=><Note warning key={`w${n}`}>{w}</Note>)}
    {preview.errors.slice(0,100).map((e,n)=><Note warning key={`e${n}`}>{e}</Note>)}
    {preview.uncertain&&<label className="checkbox"><input type="checkbox" checked={confirmed} onChange={e=>setConfirmed(e.target.checked)}/> Install this file anyway. I understand the compatibility warnings above.</label>}
    <Note>Installing a file does not change the Minecraft version or loader it was written for. Play checks the complete mod setup before starting Minecraft.</Note>
  </Modal>;
}
