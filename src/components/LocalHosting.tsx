import { PackReview,type PackChoices } from "./PackReview";
import { minecraftVersionChannels } from "../lib/types";
import type { PackPreview,LoaderOption,Manifest,MinecraftVersion,MinecraftVersionChannel } from "../lib/types";
import { useEffect, useRef, useState } from "react";
import { listen } from "@tauri-apps/api/event";
import { Copy, FolderOpen, Play, Plus, RefreshCw, Settings2, Square, Trash2, Wifi } from "lucide-react";
import { api, errorMessage, native, pick } from "../lib/api";
import { useApp } from "../lib/context";
import type { HostSettings, HostState, HostingOverview, HostConnectionCheck } from "../lib/hosting";
import { Button, Empty, Field, Loading, Modal, Note } from "./ui";
import { SpudzwareAccount } from "./SpudzwareAccount";
import {hostingState,hostingActionError,hostingJoinCheck} from "../lib/hosting-state";

interface Draft {loaderVersion?:string;id?:string;name:string;subdomain:string;settings:HostSettings}
export function LocalHosting() {
  const app=useApp();
  const [overview,setOverview]=useState<HostingOverview|null>(null),[error,setError]=useState(""),[refreshError,setRefreshError]=useState("");
  const [loading,setLoading]=useState(native()),[busy,setBusy]=useState<string|null>(null);
  const [draft,setDraft]=useState<Draft|null>(null);
  const [versions,setVersions]=useState<MinecraftVersion[]>([]);
  const [channel,setChannel]=useState<MinecraftVersionChannel>("release");
  const [catalogReady,setCatalogReady]=useState(false);
  const [catalogError,setCatalogError]=useState("");
  const [registryError,setRegistryError]=useState("");
  const [loaderOptions,setLoaderOptions]=useState<LoaderOption[]>([]),[registryLoading,setRegistryLoading]=useState(false);
  const [packUpload,setPackUpload]=useState<{path:string;preview:PackPreview}|null>(null),[packSubdomain,setPackSubdomain]=useState(""),[packRam,setPackRam]=useState(4096);
  const [copied,setCopied]=useState("");
  const [connectionChecks,setConnectionChecks]=useState<Record<string,HostConnectionCheck>>({}),[checkingConnection,setCheckingConnection]=useState<string|null>(null);
  const [eula,setEula]=useState<HostState|null>(null),[agreed,setAgreed]=useState(false);
  const [access,setAccess]=useState<{id:string;name:string;enabled:boolean|null}|null>(null);
  const [logs,setLogs]=useState<{name:string;id:string;text:string}|null>(null);
  const mounted=useRef(true),refreshing=useRef(false);
  const physical=app.data?.system.ram_mb??0;
  const safeMaximum=Math.max(512,physical-Math.max(2048,Math.floor(physical/4)));
  async function refresh(){
    if(!native()||refreshing.current)return;
    refreshing.current=true;
    try{const value=await api<HostingOverview>("local_host_list");if(mounted.current){setOverview(value);setRefreshError(value.error??"");}}
    catch(e){if(mounted.current)setRefreshError(errorMessage(e));}
    finally{refreshing.current=false;if(mounted.current)setLoading(false);}
  }
  useEffect(()=>{
    mounted.current=true;void refresh();
    const timer=setInterval(()=>void refresh(),15000);
    let stop:(()=>void)|undefined;
    if(native())void listen<{topic:string;data:HostState}>("launcher-event",event=>{
      if(event.payload.topic!=="local-host"||!mounted.current)return;
      const state=event.payload.data;
      setOverview(value=>value?{...value,servers:value.servers.some(s=>s.server.id===state.server.id)
        ?value.servers.map(s=>s.server.id===state.server.id?state:s):value.servers}:value);
    }).then(value=>{if(mounted.current)stop=value;else value();}).catch(e=>{if(mounted.current)setError(errorMessage(e));});
    return()=>{mounted.current=false;clearInterval(timer);stop?.();};
  },[]);
  const serverSoftware=draft?.settings.software;
  const editingServer=!!draft;
  const usePaperCatalog=serverSoftware==="paper";
  const catalogStartChannel=useRef<MinecraftVersionChannel>("release");
  const selectedVersion=draft?.settings.minecraftVersion;
  const versionChoices=versions.filter(v=>v.type===channel);
  const selectedLoader=loaderOptions.find(option=>option.loader===serverSoftware);
  useEffect(()=>{
    if(!editingServer||!native())return;
    let active=true;
    setCatalogReady(false);
    setCatalogError("");
    setVersions([]);
    const work=usePaperCatalog
      ?api<string[]>("local_host_paper_versions").then(ids=>ids.map(id=>({id,type:"release",releaseTime:"",url:""})))
      :api<Manifest>("versions").then(manifest=>manifest.versions);
    void work.then(rows=>{
      if(!active)return;
      setVersions(rows);
      setDraft(current=>{
        if(!current)return current;
        const currentVersion=rows.find(row=>row.id===current.settings.minecraftVersion);
        if(currentVersion||(current.id&&current.settings.minecraftVersion))return current;
        const first=rows.find(row=>row.type===catalogStartChannel.current);
        if(!first)return current;
        return {...current,loaderVersion:undefined,settings:{...current.settings,minecraftVersion:first.id}};
      });
      setCatalogReady(true);
    }).catch(e=>{if(active)setCatalogError(errorMessage(e));});
    return()=>{active=false;};
  },[usePaperCatalog,editingServer]);
  useEffect(()=>{
    if(!catalogReady)return;
    const type=versions.find(row=>row.id===selectedVersion)?.type;
    const match=minecraftVersionChannels.find(item=>item.id===type);
    if(match)setChannel(match.id);
  },[catalogReady,versions,selectedVersion]);
  useEffect(()=>{
    if(!catalogReady||!selectedVersion||!serverSoftware||serverSoftware==="paper")return;
    let active=true;
    setRegistryLoading(true);
    setRegistryError("");
    setLoaderOptions([]);
    void api<LoaderOption[]>("server_loaders",{minecraft:selectedVersion})
      .then(rows=>{if(active)setLoaderOptions(rows);})
      .catch(e=>{if(active)setRegistryError(errorMessage(e));})
      .finally(()=>{if(active)setRegistryLoading(false);});
    return()=>{active=false;};
  },[catalogReady,selectedVersion,serverSoftware]);
  function configure(server?:HostState){
    catalogStartChannel.current="release";
    setError("");setCatalogReady(false);setChannel("release");setRegistryLoading(false);setLoaderOptions([]);setRegistryError("");
    if(server)void api<{loader_version:string|null}>("local_host_pack_info",{id:server.server.id}).then(info=>setDraft(value=>value?.id===server.server.id?{...value,loaderVersion:info.loader_version||undefined}:value)).catch(()=>{});
    setDraft(server?{id:server.server.id,name:server.server.name,subdomain:server.server.subdomain,settings:{...server.server.settings}}:
      {name:"",subdomain:"",settings:{ramMb:Math.min(4096,safeMaximum),viewDistance:12,simulationDistance:10,maxPlayers:20,preferredLocalPort:25565,minecraftVersion:"1.21.8",software:"paper",javaArgs:""}});
  }
  async function uploadServerPack(){try{const path=await pick("pack");if(!path)return;const preview=await app.run("Inspecting server modpack",()=>api<PackPreview>("local_host_pack_preview",{path}));if(preview){setPackSubdomain("");setPackRam(Math.min(4096,safeMaximum));setPackUpload({path,preview});}}catch(e){setError(errorMessage(e));}}
  async function createPackServer(name:string,choices:PackChoices){if(!packUpload||busy)return;const upload=packUpload;setPackUpload(null);setBusy("pack");const settings:HostSettings={ramMb:packRam,viewDistance:12,simulationDistance:10,maxPlayers:20,preferredLocalPort:25565,minecraftVersion:choices.minecraft,software:choices.loader,javaArgs:""};await app.run("Preparing hosted modpack server",()=>api("local_host_pack_create",{path:upload.path,name,subdomain:packSubdomain,settings,...choices}),"Server modpack prepared. Start it after accepting the Minecraft EULA.");await refresh();setBusy(null);}

  async function save(){
    if(!draft||busy)return;
    setBusy("settings");setError("");
    try{await api(draft.id?"local_host_update":"local_host_create",draft);setDraft(null);await refresh();app.notify("ServerPC settings saved");}
    catch(e){setError(errorMessage(e));}finally{setBusy(null);}
  }
  async function action(server:HostState,name:"start"|"stop"|"restart",acceptEula=false){
    if(busy)return;
    if(name!=="stop"&&!overview?.account.connected){setError("SPUDZWARE SIGN-IN REQUIRED. Sign in above to connect your public address.");return;}
    if(name!=="stop"&&!server.eulaAccepted&&!acceptEula){setAgreed(false);setEula(server);return;}
    if(name==="restart"&&!await app.confirm("Save and restart this server?","Connected players will disconnect while the server saves its world and restarts."))return;
    if(name==="start"&&server.server.tunnelConnected&&server.tunnelStatus!=="connected"
      &&!await app.confirm("Host this server on this PC?","ServerPC reports another connected hosting agent. Starting here replaces that tunnel connection."))return;
    setBusy(server.server.id);setError("");
    let result:HostState|null=null;
    try{result=await api<HostState>(`local_host_${name}`,{id:server.server.id,acceptEula});app.notify(name==="stop"?"World saved and hosting stopped.":"Server and connection status updated.");}
    catch(e){setError(hostingActionError(errorMessage(e),name));await refresh();}
    if(result){setEula(null);await refresh();}setBusy(null);
  }
  async function retryConnection(server:HostState){
    if(busy)return;
    setBusy(server.server.id);setError("");
    try{await api("local_host_retry_connection",{id:server.server.id});await refresh();}
    catch(e){setError(hostingActionError(errorMessage(e),"connection"));await refresh();}
    finally{setBusy(null);}
  }
  async function remove(server:HostState){
    if(!await app.confirm("Remove this public server route?","ServerPC removes the public address. The world, plugins, and local server files remain on this PC.",true))return;
    setBusy(server.server.id);
    await app.run("Removing hosted server route",()=>api("local_host_delete",{id:server.server.id}),"Public route removed; local files retained");
    await refresh();setBusy(null);
  }
  async function showLogs(server:HostState){
    const text=await app.run("Reading hosted server logs",()=>api<string>("local_host_log_tail",{id:server.server.id}));
    if(text!==null)setLogs({name:server.server.name,id:server.server.id,text});
  }
  async function checkConnection(server:HostState){
    if(checkingConnection)return;
    setCheckingConnection(server.server.id);setError("");
    try{const result=await api<HostConnectionCheck>("local_host_connection_check",{id:server.server.id});if(mounted.current)setConnectionChecks(old=>({...old,[server.server.id]:result}));}
    catch(e){if(mounted.current)setError(errorMessage(e));}
    finally{if(mounted.current)setCheckingConnection(null);}
  }
  async function showAccess(server:HostState){
    setError("");setAccess({id:server.server.id,name:server.server.name,enabled:null});
    try{const value=await api<{enabled:boolean}>("local_host_whitelist",{id:server.server.id});
      setAccess(current=>current?.id===server.server.id?{...current,enabled:value.enabled}:current);
    }catch(e){setError(errorMessage(e));}
  }
  async function saveAccess(){
    if(!access||access.enabled===null||busy)return;
    setBusy(access.id);setError("");
    try{await api("local_host_whitelist",{id:access.id,enabled:access.enabled});setAccess(null);app.notify("Player access saved. Whitelist entries retained.");}
    catch(e){setError(errorMessage(e));}finally{setBusy(null);}
  }
  const servers=overview?.servers??[];
  const connected=overview?.account.connected??false;
  const accessServer=access?servers.find(s=>s.server.id===access.id):undefined;
  const accessBlocked=!!accessServer&&(accessServer.telemetry.serverRunning||["installing","starting","stopping","orphaned","needs recovery"].includes(accessServer.serverStatus));
  return <section className="local-hosting">
    <SpudzwareAccount currentAccount={overview?.account} onChange={()=>{setError("");void refresh();}}/>
    <div className="local-host-toolbar"><div><h2>Host on your PC. Share a SPUDZWARE address.</h2><p>Minecraft runs here while SPUDZWARE routes players through your outbound tunnel.</p></div>
      <div><Button disabled={!native()||loading} onClick={()=>{setLoading(true);void refresh();}}><RefreshCw size={16}/>Refresh</Button>
      <Button disabled={!native()||!connected||!!busy} onClick={()=>void uploadServerPack()}>Upload server modpack</Button>
      <Button variant="primary" disabled={!native()||!connected||!!busy} onClick={()=>configure()}><Plus size={16}/>New hosted server</Button></div></div>
    {!native()&&<Note>Open the desktop launcher to connect your account and host a server.</Note>}
    {!!servers.length&&<div className="hosting-summary" aria-label="Hosting overview"><div><span>Hosted servers</span><strong>{servers.length}</strong></div><div><span>Minecraft running</span><strong>{servers.filter(s=>hostingState(s).running).length}</strong></div><div><span>Addresses connected</span><strong>{servers.filter(s=>hostingState(s).online).length}</strong></div><div><span>Players online</span><strong>{servers.some(s=>hostingState(s).running&&s.telemetry.players===null)?"Not available":servers.filter(s=>hostingState(s).running).reduce((count,s)=>count+(s.telemetry.players??0),0)}</strong></div></div>}
    {error&&!draft&&<Note warning>{error}</Note>}
    {refreshError&&!draft&&<Note warning>{refreshError}</Note>}
    {loading&&!overview?<Loading label="Reading SPUDZWARE hosting statusâ€¦"/>:
      servers.length?<div className="local-host-grid">{servers.map(server=>{
        const {telemetry,server:record}=server;
        const owner=connected&&overview?.account.id===server.accountId;
        const {running:ready,online,connectionError,accountRequired,label:primary}=hostingState(server);
        const joinCheck=hostingJoinCheck(server,connectionChecks[record.id]);
        const recovery=["orphaned","needs recovery"].includes(server.serverStatus);
        const working=!!busy||recovery||["installing","starting","stopping"].includes(server.serverStatus);
        const task=app.data?.tasks.find(t=>t.instance_id===record.id&&["running","cancelling"].includes(t.status));
        return <article className="server-card local-host-card" key={record.id}>
          <div className="local-host-card-title"><Wifi size={24}/><div><h2>{record.name}</h2><small>{record.settings.software} Â· Minecraft {record.settings.minecraftVersion}</small></div></div>
          <span className="badge">{primary}</span><span className="eyebrow">YOUR SERVER ADDRESS</span>
          <button className="server-address" onClick={()=>void navigator.clipboard.writeText(record.hostname).then(()=>{setCopied(record.id);setTimeout(()=>setCopied(""),1800);}).catch(()=>setError("Could not copy the address."))}>{record.hostname}<Copy size={15}/>{copied===record.id?"Copied!":"Copy"}</button>
          <ol className="hosting-steps" aria-label={`Connection status for ${record.name}`}>
            <li data-state={ready?"success":["error","orphaned","needs recovery"].includes(server.serverStatus)?"error":"pending"}><span className="hosting-step-marker">1</span><div><strong>Minecraft server</strong><span>{ready?"Running on this PC":server.serverStatus==="starting"?"Starting Minecraftâ€¦":server.serverStatus==="installing"?"Setting up filesâ€¦":server.serverStatus==="stopping"?"Saving and stoppingâ€¦":primary==="REPAIR REQUIRED"?"Needs attention":"Stopped"}</span></div></li>
            <li data-state={online?"success":connectionError?"error":"pending"}><span className="hosting-step-marker">2</span><div><strong>Public address</strong><span>{online?"Connected to SPUDZWARE":ready?accountRequired?"Sign-in required":connectionError?"Connection needs attention":"Connectingâ€¦":"Waiting for Minecraft"}</span></div></li>
            <li data-state={joinCheck.state}><span className="hosting-step-marker">3</span><div><strong>Player connection check</strong><span>{checkingConnection===record.id?"Checking local and public Minecraftâ€¦":joinCheck.label}</span></div></li>
          </ol>
          <div className="hosting-check-row"><p>{checkingConnection===record.id?"Checking the address without restarting your server.":joinCheck.detail}</p><Button disabled={!ready||!online||!!busy||!!checkingConnection} busy={checkingConnection===record.id} onClick={()=>void checkConnection(server)}><RefreshCw size={15}/>Check connection</Button></div>
          {!online&&<p>{connectionError?"Your Minecraft server is running locally, but players cannot join using your SPUDZWARE address yet.":ready?"Connecting your SPUDZWARE addressâ€¦":primary==="SETTING UP"?`Preparing Minecraft ${record.settings.minecraftVersion}â€¦`:primary==="STARTING"?"Waiting for Minecraft to become readyâ€¦":primary==="REPAIR REQUIRED"?"Your server needs attention. View the log and retry.":"Start your server to let players join."}</p>}
          {accountRequired&&<Note warning>SPUDZWARE sign-in required. Sign in above, then retry the address connection. Minecraft is still running locally.</Note>}
          {ready&&<dl className="local-host-stats"><div><dt>Players</dt><dd>{telemetry.players===null?"Waiting for server":`${telemetry.players} / ${record.settings.maxPlayers}`}</dd></div><div><dt>RAM</dt><dd>{telemetry.ramUsedMb===null?"Startingâ€¦":`${telemetry.ramUsedMb} MB / ${telemetry.ramLimitMb} MB`}</dd></div></dl>}
          {task&&<div className="hosting-activity"><strong>SETTING UP YOUR SERVER</strong><p>Preparing Minecraft {record.settings.minecraftVersion}â€¦</p>{task.installation&&<progress max={task.installation.components.length} value={task.installation.components.filter(c=>c.status==="COMPLETE").length}/>}</div>}
          <details><summary>View technical details</summary><dl><div><dt>Minecraft server</dt><dd>{server.serverStatus}</dd></div><div><dt>Public address connection</dt><dd>{server.tunnelStatus}</dd></div><div><dt>Local port</dt><dd>{telemetry.localPort??"Waiting for serverâ€¦"}</dd></div></dl>{server.message&&<p>{server.message}</p>}{task&&<><p>{task.step}</p>{task.error&&<pre>{task.error}</pre>}</>}</details>
          {server.restartRequired&&<Note warning>Restart required to apply these settings.</Note>}

          {record.tunnelConnected&&server.tunnelStatus!=="connected"&&!telemetry.serverRunning&&<Note>ServerPC reports a hosting agent on another connection.</Note>}
          <div className="local-host-actions">{server.serverStatus==="orphaned"&&<Button variant="danger" disabled={!!busy} onClick={()=>void app.confirm("Force stop the recovered server process?","The previous sessionâ€™s console cannot be recovered. This can lose unsaved world progress. Only the verified server process will be stopped.",true).then(async yes=>{if(yes){await app.run("Stopping recovered hosting process",()=>api("local_host_force_stop",{id:record.id,confirmForce:true}));await refresh();}})}>Stop recovered process</Button>}
            {task?.cancellable&&server.serverStatus==="installing"&&<Button onClick={()=>void api("cancel_task",{id:task.id}).then(()=>refresh())}>Cancel setup</Button>}
            {ready&&!online&&<Button disabled={!!busy||!connected} onClick={()=>void retryConnection(server)}>Retry connection</Button>}
            {!telemetry.serverRunning&&<Button variant="primary" disabled={working||!owner||telemetry.serverRunning} busy={busy===record.id&&!telemetry.serverRunning} onClick={()=>void action(server,"start")}><Play size={15}/>{server.serverStatus==="starting"?"Startingâ€¦":server.serverStatus==="stopping"?"Stoppingâ€¦":"Start"}</Button>}
            {telemetry.serverRunning&&<Button disabled={!!busy||recovery||!telemetry.serverRunning} onClick={()=>void action(server,"stop")}><Square size={15}/>Stop server</Button>}
            {ready&&<Button disabled={working||!owner||!telemetry.serverRunning} onClick={()=>void action(server,"restart")}><RefreshCw size={15}/>Restart</Button>}
            <Button onClick={()=>void app.run("Opening local server files",()=>api("local_host_files",{id:record.id}))}><FolderOpen size={15}/>Open files</Button>
            <Button onClick={()=>void showLogs(server)}>Open logs</Button>
            <Button disabled={!owner||!!busy||recovery} onClick={()=>configure(server)}><Settings2 size={15}/>Settings</Button>
            <Button disabled={!owner||!!busy||recovery} onClick={()=>void showAccess(server)}>Player access</Button>
            <button className="icon-button danger" aria-label={`Remove public route for ${record.name}`} disabled={telemetry.serverRunning||!!busy||!owner||recovery} onClick={()=>void remove(server)}><Trash2 size={16}/></button>
          </div>
        </article>;
      })}</div>:<Empty title="Your next world can live here." detail={connected?"Create a Minecraft server, accept the Minecraft EULA, and share the address assigned by SPUDZWARE.":"Connect your SPUDZWARE account to create and manage local hosted servers."} icon={<Wifi size={28}/>}/>}
    {access&&<Modal title={`Player access Â· ${access.name}`} onClose={()=>{if(!busy)setAccess(null);}}
      footer={<><Button disabled={!!busy} onClick={()=>setAccess(null)}>Cancel</Button><Button variant="primary" disabled={!!busy||access.enabled===null||accessBlocked} onClick={()=>void saveAccess()}>Save access</Button></>}>
      <p>Whitelist is optional and off for new servers. Minecraft account verification stays enabled.</p>
      <label><input type="checkbox" checked={access.enabled===true} disabled={access.enabled===null||accessBlocked||!!busy} onChange={e=>setAccess({...access,enabled:e.target.checked})}/> Only approved players can join</label>
      {access.enabled===null&&<p>Reading this serverâ€™s access settingâ€¦</p>}
      <p>Turning whitelist off keeps your approved-player list and world unchanged.</p>
      {accessBlocked&&<Note>Stop and save this server before changing player access. No server will be stopped automatically.</Note>}
      {error&&<Note warning>{error}</Note>}
    </Modal>}
    {draft&&<Modal title={draft.id?"Hosted server settings":"New hosted server"} onClose={()=>{if(!busy)setDraft(null);}}
      footer={<><Button disabled={!!busy} onClick={()=>setDraft(null)}>Cancel</Button><Button variant="primary" busy={busy==="settings"} disabled={!draft.name.trim()||!draft.subdomain||physical<3072||draft.settings.ramMb>safeMaximum||!catalogReady||!(versions.some(v=>v.id===selectedVersion)||(usePaperCatalog&&selectedVersion==="latest"))||(serverSoftware!=="paper"&&(registryLoading||!selectedLoader?.supported||(serverSoftware!=="vanilla"&&!selectedLoader.versions.some(v=>v.version===draft.loaderVersion))))} onClick={()=>void save()}>Save to ServerPC</Button></>}>
      <div className="hosting-form">
        <Field label="Server name"><input maxLength={48} value={draft.name} onChange={e=>setDraft({...draft,name:e.target.value})}/></Field>
        <Field label="SPUDZWARE subdomain" hint="The public address is assigned by ServerPC."><div className="hosting-subdomain"><input maxLength={24} pattern="[a-z0-9-]+" value={draft.subdomain} onChange={e=>setDraft({...draft,subdomain:e.target.value.toLowerCase()})}/><span>.spudzware.net</span></div></Field>
        <Field label="Server software"><select value={draft.settings.software} onChange={e=>{
          const software=e.target.value;
          if(software==="paper"||serverSoftware==="paper"){
            catalogStartChannel.current="release";
            setCatalogReady(false);setChannel("release");
          }
          setRegistryLoading(false);setLoaderOptions([]);setRegistryError("");
          setDraft({...draft,loaderVersion:undefined,settings:{
            ...draft.settings,software,minecraftVersion:software==="paper"?"":draft.settings.minecraftVersion,
          }});
        }}>{["paper","vanilla","fabric","forge","neoforge","quilt"].map(family=><option key={family} value={family}>{family}</option>)}</select></Field>
        <div style={{gridColumn:"1 / -1"}}>
          <div className="segment" role="group" aria-label="Minecraft version channel">
            {minecraftVersionChannels.map(({id,label})=><button
              key={id}
              type="button"
              className={channel===id?"active":""}
              aria-pressed={channel===id}
              disabled={!!busy||(!usePaperCatalog&&!catalogReady)}
              onClick={()=>{
                if(channel===id)return;
                if(usePaperCatalog){
                  catalogStartChannel.current=id;
                  setChannel(id);
                  setCatalogReady(false);
                  setRegistryLoading(false);
                  setLoaderOptions([]);setRegistryError("");
                  setDraft({...draft,loaderVersion:undefined,settings:{
                    ...draft.settings,software:"vanilla",minecraftVersion:"",
                  }});
                  return;
                }
                const first=versions.find(v=>v.type===id);
                if(!first)return;
                setChannel(id);
                setLoaderOptions([]);setRegistryError("");
                setDraft({...draft,loaderVersion:undefined,settings:{
                  ...draft.settings,minecraftVersion:first.id,
                }});
              }}
            >{label}</button>)}
          </div>
          {usePaperCatalog&&<small>Paper lists supported releases. Choosing Snapshots, Beta, or Alpha switches this draft to Vanilla.</small>}
        </div>
        <Field label="Minecraft version"><select disabled={!catalogReady} value={selectedVersion} onChange={e=>{
          setLoaderOptions([]);setRegistryError("");
          setDraft({...draft,settings:{...draft.settings,minecraftVersion:e.target.value},loaderVersion:undefined});
        }}>
          {!versionChoices.some(v=>v.id===selectedVersion)&&<option>{selectedVersion}</option>}{versionChoices.map(v=><option key={v.id}>{v.id}</option>)}</select></Field>
        {catalogError&&<Note warning>{catalogError}</Note>}
        {registryError&&serverSoftware!=="paper"&&<Note warning>{registryError}</Note>}
        {!["paper","vanilla"].includes(draft.settings.software)&&<Field label="Official loader release"><select disabled={registryLoading} value={draft.loaderVersion||""} onChange={e=>setDraft({...draft,loaderVersion:e.target.value})}><option value="">Select a compatible release</option>{loaderOptions.find(o=>o.loader===draft.settings.software)?.versions.map(v=><option key={v.version}>{v.version}</option>)}</select></Field>}
        {(!catalogReady&&!catalogError||registryLoading&&serverSoftware!=="paper")&&<Loading label="Checking official server releasesâ€¦"/>}
        {draft.settings.software!=="paper"&&loaderOptions.find(o=>o.loader===draft.settings.software)?.supported===false&&<Note warning>{loaderOptions.find(o=>o.loader===draft.settings.software)?.reason||"No official loader release for this Minecraft version."}</Note>}

        <Field label="RAM (GB)" hint={physical?`${(physical/1024).toFixed(1)} GB physical RAM detected; leave room for Windows and Minecraft.`:"Hardware detection is unavailable. Restart normally before configuring RAM."}><input type="number" min={0.5} max={safeMaximum/1024} step={0.5} value={draft.settings.ramMb/1024} onChange={e=>setDraft({...draft,settings:{...draft.settings,ramMb:Math.round(Number(e.target.value)*1024)}})}/></Field>
        <Field label="Max players"><input type="number" min={1} max={1000} value={draft.settings.maxPlayers} onChange={e=>setDraft({...draft,settings:{...draft.settings,maxPlayers:Number(e.target.value)}})}/></Field>
        <Field label="View distance"><input type="number" min={2} max={64} value={draft.settings.viewDistance} onChange={e=>setDraft({...draft,settings:{...draft.settings,viewDistance:Number(e.target.value)}})}/></Field>
        <Field label="Simulation distance"><input type="number" min={2} max={64} value={draft.settings.simulationDistance} onChange={e=>setDraft({...draft,settings:{...draft.settings,simulationDistance:Number(e.target.value)}})}/></Field>
      </div>
      {draft.settings.ramMb>physical/2&&<Note warning>This selection uses more than half your system RAM. Close other applications and allow room for Minecraft.</Note>}
      {draft.settings.ramMb>safeMaximum&&<Note warning>Reduce RAM to leave enough memory for the system.</Note>}
      {error&&<Note warning>{error}</Note>}
      <Note>ServerPC saves these settings. A running server keeps its current settings until you request a restart.</Note>
    </Modal>}
    {packUpload&&<PackReview server preview={packUpload.preview} onClose={()=>setPackUpload(null)} disabled={!packSubdomain||physical<3072||packRam<512||packRam>safeMaximum} onImport={(name,choices)=>void createPackServer(name,choices)}><Field label="SPUDZWARE subdomain"><div className="hosting-subdomain"><input maxLength={24} value={packSubdomain} onChange={e=>setPackSubdomain(e.target.value.toLowerCase())}/><span>.spudzware.net</span></div></Field><Field label="Server RAM (GB)"><input type="number" min={0.5} max={safeMaximum/1024} step={0.5} value={packRam/1024} onChange={e=>setPackRam(Math.round(Number(e.target.value)*1024))}/></Field><Note>Keep the client's Minecraft, loader release, and pack version aligned with this server. The server waits for your explicit EULA acceptance before it starts.</Note></PackReview>}
    {eula&&<Modal title="Minecraft EULA" onClose={()=>{if(!busy)setEula(null);}} footer={<><Button disabled={!!busy} onClick={()=>setEula(null)}>Cancel</Button><Button variant="primary" disabled={!agreed||!!busy} busy={busy===eula.server.id} onClick={()=>void action(eula,"start",true)}>Accept and start server</Button></>}>
      <p>Read Mojang's Minecraft EULA before running this server.</p>
      <Button onClick={()=>void app.run("Opening Minecraft EULA",()=>api("open_url",{url:"https://www.minecraft.net/en-us/eula"}))}>Read Minecraft EULA</Button>
      <label className="hosting-eula"><input type="checkbox" checked={agreed} onChange={e=>setAgreed(e.target.checked)}/> I have read and agree to the Minecraft EULA.</label>
    </Modal>}
    {logs&&<Modal title={`${logs.name} Â· server logs`} onClose={()=>setLogs(null)} footer={<><Button onClick={()=>void app.run("Opening hosted server logs",()=>api("local_host_logs",{id:logs.id}))}>Open log folder</Button><Button onClick={()=>void navigator.clipboard.writeText(logs.text).then(()=>app.notify("Redacted logs copied")).catch(e=>app.notify(errorMessage(e),"error"))}>Copy redacted logs</Button></>}>
      <pre className="launcher-log-text">{logs.text||"No console output yet."}</pre>
    </Modal>}
  </section>;
}
