import {useEffect,useRef,useState} from "react";
import {launcherVersion} from "../lib/version";
import {Download,RefreshCw} from "lucide-react";
import {listen} from "@tauri-apps/api/event";
import {api,errorMessage,native} from "../lib/api";
import {useApp} from "../lib/context";
import type {LauncherUpdate} from "../lib/hosting";
import {Button,Modal,Note} from "./ui";
import {ReleaseHighlights,ReleaseNotes} from "./ReleaseHighlights";
type Progress={received:number;total:number|null;step:string;cancellable?:boolean};
export function LauncherUpdates(){
  const app=useApp();const currentApp=useRef(app);currentApp.current=app;
  const alive=useRef(true),attempt=useRef<string|null>(null);
  const [update,setUpdate]=useState<LauncherUpdate|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState("");
  const [progress,setProgress]=useState<Progress|null>(null),[hostingPrompt,setHostingPrompt]=useState(false);
  useEffect(()=>{
    alive.current=true;let active=true;const stops:(()=>void)[]=[];
    if(native()){
      void api<LauncherUpdate>("launcher_update_status").then(v=>{if(active)setUpdate(v);}).catch(e=>{if(active)setError(errorMessage(e));});
      void listen<Progress>("launcher-update-progress",e=>{if(active)setProgress(e.payload);}).then(v=>{if(active)stops.push(v);else v();}).catch(e=>{if(active)setError(errorMessage(e));});
      void listen<LauncherUpdate>("launcher-update-status",e=>{if(active)setUpdate(e.payload);}).then(v=>{if(active)stops.push(v);else v();}).catch(e=>{if(active)setError(errorMessage(e));});
    }
    return()=>{active=false;alive.current=false;stops.forEach(stop=>stop());};
  },[]);
  async function check(){
    if(busy)return;setBusy(true);setError("");setProgress(null);
    try{const result=await api<LauncherUpdate>("launcher_update_check");if(alive.current)setUpdate(result);}
    catch(e){if(alive.current)setError(errorMessage(e));}
    finally{if(alive.current)setBusy(false);}
  }
  async function changeChannel(channel:string){
    if(busy)return;
    try{const settings=await api("save_settings",{...app.settings,update_channel:channel});void settings;await app.reload();await check();}
    catch(e){setError(errorMessage(e));}
  }
  async function install(stopHosting=false){
    if(!alive.current||busy)return;
    setHostingPrompt(false);setBusy(true);setError("");
    try{await api("launcher_update_install",{stopHosting});}
    catch(e){if(alive.current)setError(errorMessage(e));}
    finally{if(alive.current)setBusy(false);}
  }
  async function chooseInstallation(){
    if(!alive.current)return;
    const state=currentApp.current;
    if(state.data?.running.length){setError("The update is verified. Close Minecraft when you are ready to install it.");return;}
    if(state.data?.hosting_active){setHostingPrompt(true);return;}
    const yes=await state.confirm("Install the signed launcher update?","The verified update will open its installer and close SPUDZWARE. Install now when you are ready to restart.");
    if(yes&&alive.current)await install(false);
  }
  async function download(){
    if(busy||!update?.keyConfigured||!update.installSupported)return;
    if(update.downloadReady){await chooseInstallation();return;}
    const id=crypto.randomUUID();attempt.current=id;setBusy(true);setError("");setProgress({received:0,total:null,step:"Checking for updates…",cancellable:true});
    let ready=false;
    try{const result=await api<LauncherUpdate>("launcher_update_download",{attemptId:id});if(alive.current){setUpdate(result);ready=!!result.downloadReady;}}
    catch(e){if(alive.current)setError(errorMessage(e));}
    finally{attempt.current=null;if(alive.current)setBusy(false);}
    // No delayed install after navigating away. Native download readiness can be reopened later.
    if(ready&&alive.current){
      const state=currentApp.current;
      if(state.data?.running.length)setError("The update is verified. Close Minecraft when you are ready to install it.");
      else if(state.data?.hosting_active)setHostingPrompt(true);
      else {
        const yes=await state.confirm("Install the signed launcher update?","Signature verified. The installer will close SPUDZWARE and restart it after updating. Install now?");
        if(yes&&alive.current){
          // React's busy state settles before an event-driven choice; this path uses
          // the native install guard again, including any newly started game/server.
          setBusy(true);
          try{await api("launcher_update_install",{stopHosting:false});}
          catch(e){if(alive.current)setError(errorMessage(e));}
          finally{if(alive.current)setBusy(false);}
        }
      }
    }
  }
  async function cancel(){
    const id=attempt.current;if(!id)return;
    try{await api("launcher_update_cancel",{attemptId:id});if(alive.current)setProgress(p=>p?{...p,step:"Cancelling update download…",cancellable:false}:p);}
    catch(e){if(alive.current)setError(errorMessage(e));}
  }
  const status=update?.status;
  return <section className="launcher-updates">
    <div className="local-host-toolbar"><div><strong>Launcher version {app.data?.version??launcherVersion}</strong><p>Update channel <select aria-label="Update channel" value={app.settings.update_channel==="beta"?"beta":"stable"} disabled={!native()||busy||!!(update?.available&&update.required)} onChange={e=>void changeChannel(e.target.value)}><option value="stable">Stable</option><option value="beta">Beta (opt in)</option></select></p><p className="subtle">Stable updates are required before Play. Beta is opt-in; Beta releases may be optional or required.</p></div><Button disabled={!native()||busy} busy={busy&&!attempt.current} onClick={()=>void check()}><RefreshCw size={16}/>Check for Updates</Button></div>
    {!native()&&<Note>Open the desktop application to check and install signed launcher updates.</Note>}
    {(error||update?.error)&&<Note warning>{error||update?.error}</Note>}
    {status==="checking"&&<p role="status">Checking for updates…</p>}
    {update?.available&&<div className="launcher-update-release"><h3>{update.required?"Update required":"Update available"} · SPUDZWARE {update.version}</h3>{update.required&&<p>Install this signed update before starting Minecraft. Save and close any running game first.</p>}<ReleaseNotes version={update.version??"unknown"} notes={update.notes}/></div>}
    {status==="up_to_date"&&!error&&<p className="subtle">SPUDZWARE Launcher is up to date.</p>}
    {status==="no_release"&&!error&&<p className="subtle">No update has been published on the {update?.channel??"stable"} channel yet.</p>}
    {native()&&update&&!update.keyConfigured&&<Note warning>Update installation is disabled until the publisher supplies a valid public signing key. You can still check release information.</Note>}
    {update?.keyConfigured&&!update.installSupported&&<Note>The configured update package targets Windows x64.</Note>}
    {progress&&<div role="status"><p>{progress.step}</p>{progress.total?<progress max={progress.total} value={progress.received}/>:progress.received>0?<p>{(progress.received/1024/1024).toFixed(1)} MB downloaded</p>:null}</div>}
    {update?.downloadReady&&<p className="subtle">Signature verified. Install the update when you are ready.</p>}
    <Button variant="primary" disabled={!native()||!update?.available||!update.keyConfigured||!update.installSupported||busy} busy={busy&&!!attempt.current} onClick={()=>void download()}><Download size={16}/>{update?.downloadReady?"Install verified update":"Download / Install"}</Button>
    {busy&&attempt.current&&progress?.cancellable&&<Button onClick={()=>void cancel()}>Cancel download</Button>}
    {hostingPrompt&&<Modal title="A Local Hosted server is currently running." kicker="LAUNCHER UPDATE" onClose={()=>setHostingPrompt(false)} footer={<><Button variant="primary" onClick={()=>void install(true)}>Stop Hosting &amp; Install</Button><Button onClick={()=>setHostingPrompt(false)}>Install Later</Button><Button variant="ghost" onClick={()=>setHostingPrompt(false)}>Cancel</Button></>}>
      <p>Your downloaded update is verified. SPUDZWARE will save and stop Local Hosting only when you choose Stop Hosting &amp; Install.</p>
    </Modal>}
  </section>;
}
export function StartupUpdateNotice(){
  const app=useApp(),[update,setUpdate]=useState<LauncherUpdate|null>(null),[closed,setClosed]=useState(false),[reviewing,setReviewing]=useState(false);
  useEffect(()=>{if(!native())return;let active=true,stop:(()=>void)|undefined;void api<LauncherUpdate>("launcher_update_status").then(v=>{if(active)setUpdate(v);}).catch(()=>{});void listen<LauncherUpdate>("launcher-update-status",e=>{if(active)setUpdate(e.payload);}).then(v=>{if(active)stop=v;else v();});return()=>{active=false;stop?.();};},[]);
  const required=!!(update?.available&&update.required);
  if(app.data?.running.length||(required&&reviewing&&app.page==="settings"))return null;
  if(!update?.available||(!required&&(closed||update.downloadReady)))return <ReleaseHighlights version={app.data?.version}/>;
  return <Modal title={required?"Update required":"SPUDZWARE update available"} dismissible={!required} onClose={()=>{if(!required)setClosed(true);}} footer={<><Button variant="primary" onClick={()=>{setClosed(true);setReviewing(true);app.navigate("settings","About");}}>Update now</Button>{!required&&<Button onClick={()=>setClosed(true)}>Later</Button>}</>}><p>Version {update.version} · {update.channel} channel</p>{required&&<p>This signed update is required before Play. Open the updater to download and install it, or close the launcher.</p>}<ReleaseNotes version={update.version??"unknown"} notes={update.notes}/></Modal>;
}
