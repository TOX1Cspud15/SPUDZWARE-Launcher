// Disposable settings/UI bridge. No real user data, account, game or publisher access.
import {useEffect,useState} from 'react';
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {Settings} from '../src/pages/Settings';
import {defaultSettings} from '../src/lib/types';
import {configureBackgroundOptimization,startPanelPolling} from '../src/lib/background-work';
const instance={id:'fixture-instance',name:'My Minecraft',minecraft:'26.3',loader:'fabric',loader_version:'0.19.5',java_major:25,ram_mb:4096,jvm_args:[],vr:false,mods:[],status:'ready'} as any;
const f={settings:{...defaultSettings},calls:[] as any[],visibility:'visible',focused:true,polls:0,update:()=>{},stop:()=>{},settingsView:true,deferPreview:false,completePreview:()=>{}};
Object.defineProperty(document,'visibilityState',{get:()=>f.visibility});Object.defineProperty(document,'hasFocus',{value:()=>f.focused});
Object.assign(window,{__PERFORMANCE_FIXTURE__:f,__TAURI_INTERNALS__:{metadata:{currentWindow:{label:'main'},currentWebview:{label:'main'}},
 async invoke(command:string,args:any){
  if(command!=='dispatch')throw new Error('Unexpected command '+command);const {action,payload}=args.request;f.calls.push({action,payload});
  if(action==='save_settings'){f.settings={...payload};f.update();return f.settings;}
  if(action==='game_performance_preview'){
   const plan={enabled:payload.enabled,automatic_memory:payload.enabled&&payload.automatic_memory,configured_limit_mb:4096,initial_heap_mb:payload.enabled?512:1024,maximum_heap_mb:payload.enabled&&payload.automatic_memory?3072:4096,recommendation_mb:3072,available_system_mb:8192,graphics_preserved:true,detail:payload.enabled?'Graphics, shaders and mods preserved.':'Experimental optimization is off.',warnings:[]};
   return f.deferPreview?new Promise(resolve=>{f.completePreview=()=>{f.deferPreview=false;resolve(plan);};}):plan;
  }
  throw new Error('Unexpected action '+action);
 }}});
function Fixture(){
 const [,render]=useState(0);f.update=()=>render(v=>v+1);
 useEffect(()=>configureBackgroundOptimization(f.settings.experimental_game_optimization),[f.settings.experimental_game_optimization]);
 const value:any={data:{system:{ram_mb:16384},instances:[instance],settings:f.settings,settings_damaged:false},selected:instance,settings:f.settings,jobs:[],page:'settings',
  navigate:()=>{},run:async(_label:string,fn:()=>Promise<unknown>)=>fn(),notify:()=>{},confirm:async()=>false,reload:async()=>{},select:()=>{},create:()=>{},signin:()=>{}};
 return <AppContext.Provider value={value}><Settings initialCategory="Minecraft"/></AppContext.Provider>;
}
f.stop=startPanelPolling(async()=>{f.polls++;},1000);
createRoot(document.getElementById('root')!).render(<Fixture/>);
