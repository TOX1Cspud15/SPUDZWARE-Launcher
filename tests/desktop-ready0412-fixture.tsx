// Disposable bridge: no account, installer, game, private key, or public service access.
import {useState} from 'react';
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {RuntimeAction,useRuntimeState} from '../src/components/InstanceRuntime';
import {LaunchPreparation} from '../src/components/LaunchPreparation';
import {LauncherUpdates,StartupUpdateNotice} from '../src/components/LauncherUpdates';
import {defaultSettings} from '../src/lib/types';
let callback=0;
const f={mode:'home',appVersion:'0.4.12',started:false,gameRunning:true,windowVisible:null as boolean|null,failed:false,tasks:[] as any[],page:'home',instance:{id:'fixture',name:'Fixture',minecraft:'26.3',loader:'fabric',loader_version:'0.19.5',java_major:25,status:'ready',vr:false,mods:[]} as any,
 calls:[] as any[],callbacks:new Map<number,{event?:string;fn:(v:unknown)=>void}>(),jobs:[] as any[],running:[] as string[],hosting:0,confirmResult:false,confirmCalls:0,delay:false,failDownload:false,pending:new Map<string,{resolve:(v:unknown)=>void;reject:(e:unknown)=>void}>(),
 settings:{...defaultSettings},value:{currentVersion:'0.4.12',channel:'stable',keyConfigured:true,installSupported:true,checked:true,available:false,status:'up_to_date',downloadReady:false} as any,
 text:'<log4j:Event level="INFO"><log4j:Message><![CDATA[Creating game window]]></log4j:Message></log4j:Event>',refresh:()=>{},emit:(event:string,payload:unknown)=>{for(const item of f.callbacks.values())if(item.event===event)item.fn({event,id:0,payload});}};
Object.assign(window,{__READY_FIXTURE__:f,__TAURI_EVENT_PLUGIN_INTERNALS__:{unregisterListener(_event:string,id:number){f.callbacks.delete(id);}},__TAURI_INTERNALS__:{
 transformCallback(fn:(v:unknown)=>void){const id=++callback;f.callbacks.set(id,{fn});return id;},unregisterCallback(id:number){f.callbacks.delete(id);},
 async invoke(command:string,args:any){
  if(command==='plugin:event|listen'){f.callbacks.get(args.handler)!.event=args.event;return args.handler;}
  if(command==='plugin:event|unlisten'){f.callbacks.delete(args.eventId);return null;}
  if(command!=='dispatch')throw new Error('Unexpected fixture command');
  const {action,payload}=args.request;f.calls.push({action,payload});
  if(action==='instance_runtime_state')return {instanceId:'fixture',status:'READY',playEnabled:true,checksDeferred:!!payload.navigation_only};
  if(action==='launch_progress')return {running:f.gameRunning,windowVisible:f.windowVisible,log:payload.include_log?f.text:''};
  if(action==='launcher_update_status'||action==='launcher_update_check')return {...f.value};
  if(action==='save_settings'){f.settings={...payload};return f.settings;}
  if(action==='launcher_update_download'){
   if(f.failDownload)throw new Error('Update verification failed. The update was not installed.');
   f.emit('launcher-update-progress',{received:100,total:1000,step:'Downloading update…',cancellable:true});
   if(f.delay)return new Promise((resolve,reject)=>f.pending.set(payload.attemptId,{resolve,reject}));
   f.value={...f.value,downloadReady:true,status:'downloaded'};return {...f.value};
  }
  if(action==='launcher_update_cancel'){f.pending.get(payload.attemptId)?.reject(new Error('Update download cancelled.'));f.pending.delete(payload.attemptId);return null;}
  if(action==='launcher_update_install')return {installed:true,restartRequired:true};
  throw new Error('Unexpected fixture action '+action);
 }
}});
if(new URLSearchParams(window.location.search).has('launch-preview')){f.mode='launch';f.started=true;}
function Home(){const runtime=useRuntimeState(f.instance);return <><RuntimeAction instance={f.instance} runtime={runtime}/><button onClick={runtime.retry}>Manual detailed check</button></>;}
function Fixture(){const [,render]=useState(0);f.refresh=()=>render(v=>v+1);
 const app={data:{version:f.appVersion,tasks:f.tasks,running:f.running,hosting_active:f.hosting},settings:f.settings,jobs:f.jobs,page:f.page,selected:f.instance,
 reload:async()=>f.refresh(),navigate:(page:string)=>{f.page=page;f.refresh();},play:async()=>{f.calls.push({action:'fixture_play'});},confirm:async()=>{f.confirmCalls++;return f.confirmResult;}} as any;
 return <AppContext.Provider value={app}>{f.mode==='home'?<Home/>:f.mode==='launch'?<LaunchPreparation instanceId='fixture' name='Fixture' failed={f.failed} started={f.started} onClose={()=>{f.mode='hidden';f.refresh();}}/>:f.mode==='update'?<LauncherUpdates/>:f.mode==='notice'?<StartupUpdateNotice/>:null}</AppContext.Provider>;
}
const root=createRoot(document.getElementById('root')!);root.render(<Fixture/>);
export const closeFixture=()=>root.unmount();
