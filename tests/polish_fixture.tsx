import realMinecraftHead from "./fixtures/public-minecraft-head.png";
import React, {act} from 'react';
import {createRoot, type Root} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {Settings} from '../src/pages/Settings';
import {SignIn} from '../src/components/SignIn';
import {InstanceSettings} from '../src/components/InstanceSettings';
import {InstanceCard} from '../src/components/InstanceCard';

let root:Root|null=null, view='artwork';
const calls:any[]=[];
const png=realMinecraftHead;
const owner:any={id:'ms-stable-account',username:'Player_1',java_owned:true,minecraft_profile_id:'12345678123441238123123456789abc',avatar:png,expires_at:Date.now()/1000+3600,last_used:1};
let instance:any={id:'12345678-1234-4123-8123-123456789abc',name:'My world',minecraft:'1.20.1',loader:'fabric',mods:[],java_major:17,ram_mb:2048,custom_java:null,jvm_args:[],status:'ready',playtime_seconds:0,profile_image_mode:'default',pack_image:'/fixtures/pack.png'};
let configured=true;
let next=0;
Object.assign(window,{__TAURI_EVENT_PLUGIN_INTERNALS__:{unregisterListener(){}},__TAURI_INTERNALS__:{
  transformCallback(){return ++next;},unregisterCallback(){},convertFileSrc:(path:string)=>'asset://localhost/'+encodeURIComponent(path),
  async invoke(command:string,args:any){
    if(command==='plugin:dialog|open')return '/fixtures/custom.png';
    if(command.startsWith('plugin:event|'))return 1;
    const {action,payload}=args.request;calls.push({action,payload});
    if(action==='instance_image_set'){instance={...instance,profile_image_mode:payload.mode==='reset'?'default':payload.mode,profile_image:payload.mode==='custom'?payload.path:null};return {};}
    if(action==='auth_browser_login')return {account:owner};
    if(action==='spudzware_status')return {authenticated:false};
    return {};
  }
}});
function draw(){
  const app:any={settings:{schema:1,developer_mode:true,microsoft_development_override_enabled:true,microsoft_client_id:'bc47c2df-bfa1-4ae4-8968-51e5a424ac21',microsoft_authority:'consumers',selected_account:owner.id,default_ram_mb:2048,concurrent_downloads:4,update_channel:'stable'},
    data:{accounts:[owner],instances:[instance],running:[],java:[],issues:[],system:{ram_mb:8192},microsoft_auth:{configured,developmentBuild:true},microsoft_publisher:{clientId:'bc47c2df-bfa1-4ae4-8968-51e5a424ac21'}},jobs:[],notify:()=>{},navigate:()=>{},signin:()=>{},play:()=>{},confirm:async()=>true,reload:async()=>{},run:async(_label:string,work:()=>any)=>{const result=await work();draw();return result;}};
  root!.render(<AppContext.Provider value={app}><main>{view==='advanced'?<Settings initialCategory="Advanced"/>:view==='accounts'?<Settings initialCategory="Accounts" accountPage/>:view==='signin'?<SignIn onClose={()=>{}}/>:view==='card'?<InstanceCard instance={instance}/>:<InstanceSettings instance={instance}/>}</main></AppContext.Provider>);
}
export async function render(nextView:string,available=true){
  if(root)await act(async()=>root!.unmount());
  view=nextView;configured=available;calls.length=0;document.body.innerHTML='<div id="root"></div>';root=createRoot(document.getElementById('root')!);
  await act(async()=>{draw();await new Promise(r=>setTimeout(r,0));});
}
export async function click(label:string){const button=[...document.querySelectorAll('button')].find(b=>b.textContent?.trim()===label);if(!button)throw Error('Missing button: '+label);await act(async()=>{button.click();await new Promise(r=>setTimeout(r,0));});}
export const recorded=()=>calls;
export async function close(){if(root)await act(async()=>root!.unmount());root=null;}
