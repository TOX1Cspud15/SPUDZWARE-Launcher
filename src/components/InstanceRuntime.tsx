import { useEffect, useRef, useState } from "react";
import { Check, ChevronDown, ChevronRight, Download, LoaderCircle, Play, Plus, Wrench } from "lucide-react";
import { runtimeCheck, readinessAction } from "../lib/runtime-checks";
import { api, bytes, errorMessage, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { Instance, Loader, LoaderOption, Manifest, OperationTask } from "../lib/types";
import { installationSteps, latestInstall, matchingInstall, installStatus, friendlyStage } from "../lib/installation-state";
import { Button, Field, Loading, Modal, Note } from "./ui";

export interface RuntimeState {
  instanceId: string; fingerprint: string; status: string; playEnabled: boolean; resumable: boolean; reason: string; task?: OperationTask;
  checksDeferred?: boolean;
}
interface RuntimeReview {
  originalFingerprint: string; instance: Instance; vivecraft: { id: string; version: string } | null;
  platform: string; renderer: string; knownDownloadBytes: number; estimateComplete: boolean; components: string[]; warning: string;
}
const loaders: Loader[] = ["vanilla", "fabric", "quilt", "forge", "neoforge"];
const label = (value: string) => value === "neoforge" ? "NeoForge" : value.charAt(0).toUpperCase() + value.slice(1);
export function useRuntimeState(instance: Instance | null) {
  const app = useApp();
  const [state, setState] = useState<RuntimeState | null>(null), [checking, setChecking] = useState(false), [error, setError] = useState("");
  const [revision, setRevision] = useState(0);
  const checkedRevision = useRef(0);
  const task = latestInstall(app.data?.tasks??[],instance?.id);
  useEffect(() => {
    let active = true, sequence = 0; setState(null); setError("");
    if (!instance || !native()) return;
    const detailed = checkedRevision.current !== revision;
    checkedRevision.current = revision;
    const check=(verifyFiles=false)=>{
      const request=++sequence;setChecking(true);setError("");
      runtimeCheck(`${instance.id}:${verifyFiles?"verify":"status"}:${JSON.stringify(instance)}`, () => api<RuntimeState>("instance_runtime_state", { id: instance.id, navigation_only:!verifyFiles }),verifyFiles?95_000:10_000).then(v => { if (active&&request===sequence) setState(v); })
        .catch(e => { if (active&&request===sequence) { setState(null);setError(errorMessage(e)); } }).finally(() => { if (active&&request===sequence) setChecking(false); });
    };
    const focus=()=>check(false);
    const visible=()=>{if(document.visibilityState==="visible")check(false);};
    check(detailed);window.addEventListener("focus",focus);document.addEventListener("visibilitychange",visible);
    return () => { active = false;window.removeEventListener("focus",focus);document.removeEventListener("visibilitychange",visible); };
  }, [instance?.id, instance?.minecraft, instance?.loader, instance?.loader_version, instance?.java_major, instance?.custom_java, instance?.status, instance?.vr, JSON.stringify(instance?.mods), task?.status, app.data?.running.includes(instance?.id??""), revision]);
  return { state, checking, error, task, retry: () => setRevision(value => value + 1) };
}
export function InstanceSelector({state:currentState,checking}:{state:RuntimeState|null;checking:boolean}) {
  const app = useApp(); const [open, setOpen] = useState(false); const instance = app.selected;
  const state = (i: Instance) => i.id===currentState?.instanceId?currentState.status:i.id===instance?.id&&checking?"Checking runtime":({ ready: "Ready", not_installed: "Needs install", repair_required:"Repair required", broken:"Broken", update_available: "Update available", failed: "Needs attention", installing: "Installing" }[i.status] ?? label(i.status));
  return <>
    <button className="instance-selector" aria-label="Choose Minecraft instance" aria-haspopup="dialog" onClick={() => setOpen(true)}>
      <span className="instance-selector-mark">{instance?.vr ? "VR" : "MC"}</span>
      <span><strong>{instance?.name ?? "Create your first instance"}</strong><small>{instance ? `Minecraft ${instance.minecraft} · ${label(instance.loader)} ${instance.loader_version ?? ""}` : "A home for each way you play"}</small></span>
      <span className="selector-state">{instance ? state(instance) : "Get started"}</span><ChevronDown size={24}/>
    </button>
    {open && <Modal title="My Minecraft instances" kicker="YOUR COLLECTION" onClose={() => setOpen(false)} footer={<><Button onClick={() => { setOpen(false); app.navigate("library"); }}>Manage instances</Button><Button variant="primary" onClick={() => { setOpen(false); app.create(); }}><Plus size={16}/>Create new instance</Button></>}>
      <div className="instance-choice-list">{app.data?.instances.map(i => <button key={i.id} aria-pressed={i.id === instance?.id} onClick={() => { app.select(i.id); setOpen(false); }}>
        <span><strong>{i.name}</strong><small>Minecraft {i.minecraft} · {label(i.loader)} {i.loader_version}</small><em>{state(i)}</em></span>{i.id === instance?.id ? <Check size={22}/> : <ChevronRight size={22}/>}
      </button>)}</div>
    </Modal>}
  </>;
}
export function InstanceConfiguration({ instance }: { instance: Instance }) {
  const app = useApp();const [editor, setEditor] = useState<"version" | "loader" | null>(null);
  useEffect(() => { setEditor(null); }, [instance.id]);
  return <section className="runtime-configuration">
    <span className="eyebrow">INSTANCE CONFIGURATION</span>
    <dl className="runtime-facts"><div><dt>Minecraft</dt><dd>{instance.minecraft}</dd></div><div><dt>Loader</dt><dd>{label(instance.loader)} <small>{instance.loader_version}</small></dd></div><div><dt>Runtime</dt><dd>{instance.vr ? "PC VR" : "Windows desktop"}</dd></div><div><dt>Java</dt><dd>Java {instance.java_major}</dd></div></dl>
    <div className="configuration-actions"><Button onClick={() => setEditor("version")}>Change version</Button><Button onClick={() => setEditor("loader")}>Change loader</Button><Button variant="ghost" onClick={() => app.navigate("instance", instance.id, "settings")}>Instance settings</Button></div>
    {editor && <RuntimeEditor key={instance.id} instance={instance} start={editor} onClose={() => setEditor(null)}/>}
  </section>;
}
function RuntimeEditor({ instance, start, onClose }: { instance: Instance; start: "version" | "loader"; onClose: () => void }) {
  const app=useApp(); const [step,setStep]=useState<"version"|"loader"|"review">(start), [mc,setMc]=useState(instance.minecraft), [loader,setLoader]=useState<Loader>(instance.loader), [loaderVersion,setLoaderVersion]=useState(instance.loader_version??"");
  const [manifest,setManifest]=useState<Manifest|null>(null), [options,setOptions]=useState<LoaderOption[]>([]), [loading,setLoading]=useState(false), [error,setError]=useState(""), [review,setReview]=useState<RuntimeReview|null>(null), [query,setQuery]=useState(""),[showSnapshots,setShowSnapshots]=useState(false);
  useEffect(()=>{let alive=true;api<Manifest>("versions").then(v=>alive&&setManifest(v)).catch(e=>alive&&setError(errorMessage(e)));return()=>{alive=false;};},[]);
  useEffect(()=>{
    let alive=true;setLoading(true);setError("");setOptions([]);setReview(null);
    api<LoaderOption[]>("loaders",{minecraft:mc}).then(rows=>{if(!alive)return;setOptions(rows);const current=rows.find(row=>row.loader===loader);
      if(!current?.supported){setLoaderVersion("");setError(`This loader is not available for Minecraft ${mc}. Choose another loader.`);}
      else if(loader==="vanilla")setLoaderVersion("");
      else{const sameVersion=mc===instance.minecraft&&current.versions.find(v=>v.version===instance.loader_version);setLoaderVersion(sameVersion?instance.loader_version!:(current.versions.find(v=>v.stable)?.version??""));}
    }).catch(e=>alive&&setError(errorMessage(e))).finally(()=>alive&&setLoading(false));return()=>{alive=false;};
  },[mc]);
  const chosen=options.find(row=>row.loader===loader), valid=chosen?.supported&&(loader==="vanilla"||chosen.versions.some(v=>v.version===loaderVersion));
  const choose=(type:Loader)=>{setLoader(type);setError("");setReview(null);const option=options.find(v=>v.loader===type);setLoaderVersion(type==="vanilla"?"":option?.versions.find(v=>v.stable)?.version??"");};
  const payload={id:instance.id,minecraft:mc,loader,loader_version:loader==="vanilla"?null:loaderVersion};
  const next=async()=>{if(step==="version"){setStep("loader");return;}setLoading(true);setError("");try{const v=await api<RuntimeReview>("instance_update_review",payload);setReview(v);setStep("review");}catch(e){setError(errorMessage(e));}finally{setLoading(false);}};
  const apply=async()=>{if(!review)return;setLoading(true);setError("");try{await api("instance_update_apply",{...payload,originalFingerprint:review.originalFingerprint});await app.reload();onClose();}catch(e){setError(errorMessage(e));setLoading(false);}};
  const versions=manifest?.versions.filter(v=>(v.type==="release"||showSnapshots)&&v.id.toLowerCase().includes(query.toLowerCase()))??[];
  const groups=[{name:"Recommended",rows:versions.filter(v=>v.id===manifest?.latest.release)}, {name:"Latest releases",rows:versions.filter(v=>v.id!==manifest?.latest.release).slice(0,7)}, {name:"Other supported versions",rows:versions.filter(v=>v.id!==manifest?.latest.release).slice(7)}];
  return <Modal wide title={step==="version"?"Change Minecraft version":step==="loader"?"Change loader":"Instance update"} kicker={instance.name} onClose={onClose} busy={loading} footer={<>
    <Button onClick={step==="review"?()=>setStep("loader"):onClose} disabled={loading}>{step==="review"?"Back":"Cancel"}</Button>
    <Button variant="primary" busy={loading} disabled={loading||(step==="version"?!manifest?.versions.some(v=>v.id===mc):!valid)} onClick={()=>void(step==="review"?apply():next())}>{step==="review"?"Apply changes":step==="version"?"Next · Check loaders":"Next · Review changes"}</Button>
  </>}>
    {error&&<Note warning>{error}</Note>}
    {step==="version"?<><Field label="Find a known version"><input value={query} onChange={e=>setQuery(e.target.value)} placeholder="Search Minecraft versions"/></Field><label className="checkbox"><input type="checkbox" checked={showSnapshots} onChange={e=>setShowSnapshots(e.target.checked)}/>Include official snapshots</label><div className="version-picker">{groups.map(group=>group.rows.length>0&&<section key={group.name}><h3>{group.name}</h3>{group.rows.map(v=><button key={v.id} aria-pressed={mc===v.id} onClick={()=>setMc(v.id)}>Minecraft {v.id}{mc===v.id&&<Check size={18}/>}</button>)}</section>)}</div></>:
    step==="loader"?<><p className="dialog-intro">Minecraft <strong>{mc}</strong> · Choose the runtime you want to use.</p>{loading?<Loading label="Resolving compatible loaders…"/>:<div className="loader-picker">{loaders.map(type=>{const item=options.find(v=>v.loader===type);return <button key={type} aria-pressed={loader===type} disabled={!item?.supported} onClick={()=>choose(type)}><strong>{label(type)}</strong><span>{item?.supported?"Available":"Unavailable"}</span><small>{item?.supported?`For Minecraft ${mc}`:item?.reason??"Metadata unavailable"}</small>{loader===type&&<Check size={19}/>}</button>;})}</div>}
      {loader!=="vanilla"&&chosen?.supported&&<Field label="Loader version" hint="Newest known compatible stable release is selected by default."><select aria-label="Loader version" value={loaderVersion} onChange={e=>setLoaderVersion(e.target.value)}><option value="" disabled>Choose a compatible release</option>{chosen.versions.map(v=><option key={v.version} value={v.version}>{label(loader)} {v.version}{v.stable?" · Stable":" · Prerelease"}</option>)}</select></Field>}
    </>:review&&<><ReviewFacts review={review}/><Note>{review.warning}</Note><p>Apply saves this configuration. Review Install or Update separately to prepare its files.</p></>}
  </Modal>;
}
function ReviewFacts({review}:{review:RuntimeReview}){return <dl className="runtime-review-facts"><div><dt>Minecraft</dt><dd>{review.instance.minecraft}</dd></div><div><dt>Loader</dt><dd>{label(review.instance.loader)} {review.instance.loader_version}</dd></div><div><dt>Java</dt><dd>Java {review.instance.java_major}</dd></div><div><dt>VR</dt><dd>{review.vivecraft?`Vivecraft ${review.vivecraft.version}`:"Desktop"}</dd></div><div><dt>Renderer</dt><dd>{review.renderer}</dd></div><div><dt>Platform</dt><dd>{review.platform}</dd></div></dl>;}
export function RuntimeAction({instance,runtime}:{instance:Instance;runtime:ReturnType<typeof useRuntimeState>}){
  const app=useApp();const [install,setInstall]=useState(false);
  useEffect(()=>setInstall(false),[instance.id]);
  const running=app.data?.running.includes(instance.id),active=runtime.task&&["running","cancelling"].includes(runtime.task.status);
  const status=running?"RUNNING":active?installStatus(runtime.task):runtime.checking?"READING STATUS":runtime.state?.status??(native()?"CHECK REQUIRED":"DESKTOP APP REQUIRED");
  const attention=readinessAction(status,!!runtime.error);
  const ready=runtime.state?.playEnabled&&!runtime.error&&!active&&!runtime.checking,action=attention??(active?"VIEW PROGRESS":ready?"PLAY":status==="UPDATE AVAILABLE"?"UPDATE":status==="REPAIR REQUIRED"||status==="BROKEN"?"REPAIR":["PAUSED","INSTALLATION PAUSED","INTERRUPTED","CANCELLED"].includes(status)?"RESUME INSTALL":"INSTALL");
  return <section className={`runtime-action ${ready?"is-ready":""}`} aria-live="polite">
    <span className="eyebrow">{status}</span><h2>{ready?"Your world is ready.":status==="INSTALLING"?"Preparing your world.":"Make it ready to play."}</h2>
    <p>Minecraft {instance.minecraft} · {label(instance.loader)} {instance.loader_version}</p>
    <Button variant="primary" className="runtime-primary" disabled={!!running||runtime.checking||!native()} onClick={()=>{if(ready)void app.play(instance,instance.vr);else if(attention==="JAVA SETTINGS")app.navigate("settings");else if(attention==="REVIEW MODS")app.navigate("mods");else if(attention==="CHECK AGAIN")runtime.retry();else setInstall(true);}}>{runtime.checking?<LoaderCircle className="spin"/>:ready?<Play fill="currentColor"/>:action==="REPAIR"?<Wrench/>:<Download/>}{runtime.checking?"CHECKING…":action}</Button>
    <small>{ready?runtime.state?.checksDeferred?"Installed. Files, mods and account are checked when you press Play.":"Required game files, Java and runtime checks passed.":attention?"Your installation is kept. Review the details below, then check again.":["PAUSED","INSTALLATION PAUSED"].includes(status)?"Installation was interrupted. Completed downloads are retained.":"Review components and download size before installing."}</small>
    {!ready&&(runtime.state?.reason||runtime.error)&&<details className="runtime-error"><summary>Why this runtime needs attention</summary><p>{runtime.state?.reason||runtime.error}</p></details>}
    {install&&<InstallReview instance={instance} existingTask={runtime.task} runtimeState={runtime.state} onClose={()=>setInstall(false)}/>}
  </section>;
}
function InstallReview({instance,existingTask,runtimeState,onClose}:{instance:Instance;existingTask?:OperationTask;runtimeState:RuntimeState|null;onClose:()=>void}){
  const app=useApp();const [plan,setPlan]=useState<RuntimeReview|null>(null),[error,setError]=useState(""),[busy,setBusy]=useState(false),[requested,setStarted]=useState(false);
  useEffect(()=>{let active=true;api<RuntimeReview>("instance_update_review",{id:instance.id,minecraft:instance.minecraft,loader:instance.loader,loader_version:instance.loader_version}).then(v=>active&&setPlan(v)).catch(e=>active&&setError(errorMessage(e)));return()=>{active=false;};},[instance.id]);
  const candidate=latestInstall(app.data?.tasks??[],instance.id)??existingTask;
  const task=matchingInstall(candidate,plan?.originalFingerprint);
  const taskActive=!!task&&["running","cancelling"].includes(task.status),active=busy||taskActive,started=requested||!!task,complete=task?.status==="complete"&&task.installation?.state==="READY",phase=installStatus(task),validationFailed=phase==="REPAIR REQUIRED"&&task?.installation?.components.some(c=>c.id==="validate"&&c.status==="FAILED");
  const needsRepair=phase==="REPAIR REQUIRED"||runtimeState?.status==="REPAIR REQUIRED";
  useEffect(()=>{if(active)setStarted(true);},[active]);
  const steps=installationSteps(started?task:undefined,instance.vr),done=steps.filter(s=>s.status==="COMPLETE").length;
  const summary=task?.download_summary;
  const visiblePhase=active&&!taskActive?(task?.status==="paused"||task?.status==="interrupted"?"RESUMING":"PREPARING"):complete?(runtimeState?.status??"CHECKING FILES"):phase;
  const stop=async(pause:boolean)=>{if(!taskActive||!task)return;try{await api(pause?"pause_task":"cancel_task",{id:task.id});await app.reload();}catch(e){setError(errorMessage(e));}};

  const install=async()=>{setStarted(true);setBusy(true);setError("");try{await api("instance_install",{id:instance.id});}catch(e){setError(errorMessage(e));}finally{await app.reload();setBusy(false);}};
  const startOver=async()=>{if(!await app.confirm("Start this installation over?","Clear only staged managed installation data. Worlds, screenshots, mods, resource packs, options and user configuration are preserved. Verified shared downloads stay cached."))return;setBusy(true);try{await api("instance_start_over",{id:instance.id});await app.reload();setStarted(false);setError("");}catch(e){setError(errorMessage(e));}finally{setBusy(false);}};
  return <Modal wide title={started?visiblePhase:needsRepair?"REPAIR REQUIRED":"Ready to install"} kicker={instance.name} onClose={onClose} footer={<>
    <Button onClick={onClose}>Close</Button>{active?<><Button disabled={!taskActive||!task?.cancellable||task.status==="cancelling"} onClick={()=>void stop(true)}>Pause</Button><Button disabled={!taskActive||!task?.cancellable||task.status==="cancelling"} onClick={()=>void stop(false)}>Cancel</Button></>:complete&&runtimeState?.playEnabled?<Button variant="primary" onClick={()=>{onClose();void app.play(instance,instance.vr);}}><Play/>Play</Button>:<><Button onClick={()=>void startOver()} disabled={busy}>Start over</Button>{validationFailed&&<Button disabled={busy} onClick={()=>void api("instance_retry_validation",{id:instance.id}).then(()=>app.reload()).catch(e=>setError(errorMessage(e)))}>Retry validation</Button>}<Button variant="primary" busy={busy} disabled={busy||!plan} onClick={()=>void install()}>{needsRepair?"Repair":started?"Retry / Resume install":"Install"}</Button></>}
  </>}>
    {!active&&phase==="CANCELLED"&&<Note><p>This incomplete instance is kept with its verified downloads.</p><div className="button-row"><Button onClick={onClose}>Keep incomplete instance</Button><Button onClick={()=>void(async()=>{if(await app.confirm("Remove incomplete instance?","Move this instance, including any worlds, to a dated recovery folder in Backups.")){await app.run("Removing incomplete instance",()=>api("delete_instance",{id:instance.id}));onClose();app.navigate("library");}})()}>Remove incomplete instance</Button></div></Note>}
    {plan?<ReviewFacts review={plan}/>:!error&&<Loading label="Preparing installation plan…"/>}
    {plan&&!started&&<p className="download-estimate">Known client, library and asset download: {bytes(plan.knownDownloadBytes)}. Java and loader downloads are additional; verified cached files are reused.</p>}
    {started&&<div className="installation-progress" role="status">{task?.installation?<><strong>Overall installation · {done} / {steps.length} components</strong><progress value={done} max={steps.length}/></>:<p>Waiting for the worker’s component snapshot…</p>}<h3>{task&&(!busy||taskActive)?friendlyStage(task):"Preparing installation…"}</h3>{summary&&<><h4>Downloads</h4><p>{summary.files_complete} / {summary.files_total} files{summary.files_total>0&&summary.files_complete===summary.files_total&&task?.installation?.components.filter(c=>!["prepare","configure","validate"].includes(c.id)).every(c=>c.status==="COMPLETE")?" — Complete":""}</p><p>{bytes(summary.received)}{summary.known_total?` / ${bytes(summary.known_total)} known bytes`:""}{taskActive&&summary.speed?` · ${bytes(summary.speed)}/s`:""} received over the network · {summary.reused_files} cached files reused</p></>}{phase==="VALIDATING"&&task?.installation&&<><h4>Validation progress</h4><progress value={task.installation.validation_done} max={task.installation.validation_total||1}/><p>{task.installation.validation_done} / {task.installation.validation_total} checks</p></>}</div>}

    {(!started||task?.installation)&&<ol className="install-component-list">{steps.map(s=><li key={s.id} data-status={s.status}><span>{s.status==="COMPLETE"?<Check size={18}/>:s.status==="QUEUED"?<span className="queued-dot"/>:<LoaderCircle size={18}/>}</span><strong>{s.name}</strong><small>{started?s.reused&&s.status==="COMPLETE"?"Already installed":s.status:"Included"}</small></li>)}</ol>}
    {(error||task?.error&&!["paused","cancelled","interrupted"].includes(task.status))&&<Note warning><strong>{validationFailed?"Validation failed. Retry validation or repair the installation.":"Installation could not finish."}</strong><details><summary>Details</summary><p>{error||task?.error}</p></details></Note>}
  </Modal>;
}
