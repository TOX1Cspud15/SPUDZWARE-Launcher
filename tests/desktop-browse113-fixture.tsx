// Production browsing and reviews, isolated from real accounts/files/downloads.
import {useState} from 'react';
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {Discover} from '../src/pages/Discover';
import {ModReview} from '../src/components/ModReview';
import {defaultSettings} from '../src/lib/types';
import type {Instance,ModVersion,SearchHit} from '../src/lib/types';
const makeInstance=(id:string,name:string,minecraft:string,loader:string)=>({id,name,minecraft,loader,loader_version:'fixture',status:'ready',java_major:21,ram_mb:4096,jvm_args:[],mods:[],vr:false,created_at:1} as Instance);
const original=[makeInstance('alpha','Alpha','26.3','fabric'),makeInstance('beta','Beta','1.21.1','forge'),{...makeInstance('draft','Draft','1.21.11','fabric'),status:'needs_repair'}];
const hit=(id:string,title:string,type='mod')=>({project_id:id,slug:id,title,project_type:type,description:'Fixture content for compatibility and installation checks.',author:'Fixture',downloads:1200,categories:[type],icon_url:null,versions:['26.3','1.21.1']} as SearchHit);
const mod=hit('fixture-mod','Orbit Tools');
const other=hit('other-mod','Other Tools');
const resource=hit('fixture-resource','Calm Textures','resourcepack');
const shader=hit('fixture-shader','Soft Light','shader');
const pack=hit('fixture-pack','Valley Pack','modpack');
const release=(projectId:string,instance:Instance):ModVersion=>({id:`${projectId}-${instance.id}`,project_id:projectId,name:`${instance.name} release`,version_number:`1.0-${instance.id}`,version_type:'release',game_versions:[instance.minecraft],loaders:[instance.loader],date_published:'2026-11-01',dependencies:[],files:[{url:'https://cdn.modrinth.com/fixture.jar',filename:projectId==='fixture-pack'?`${projectId}.mrpack`:`${projectId}.jar`,primary:true,size:64,hashes:{sha512:'0'.repeat(128)}}]});
const f={calls:[] as any[],instances:structuredClone(original),original:structuredClone(original),selected:'alpha',notifications:[] as string[],holdInstall:false,failInstall:false,dropReload:false,holdVersions:false,noVersionsFor:'',pendingInstall:null as null|(()=>void),pendingVersions:[] as (()=>void)[],pageKey:0,view:'browse',imports:[] as string[],created:0,render:()=>{},remount:()=>{},refresh:()=>{}};
const current=(id:string)=>f.instances.find(i=>i.id===id)!;
const plan=(payload:any)=>{const instance=current(payload.id);let version=release(payload.project_id,instance);const project=[mod,other,resource,shader,pack].find(h=>h.project_id===payload.project_id)!;if(payload.version_id===version.id+'-old')version={...version,id:version.id+'-old',version_number:'0.9-'+instance.id};if(version.id!==payload.version_id)throw new Error('Wrong release for target instance');return {instance_id:instance.id,root_project:payload.project_id,root_version:version.id,items:[{version,name:project.title,kind:project.project_type,dependency:false}],warnings:[],bytes:64};};
Object.assign(window,{__BROWSE_FIXTURE__:f,__TAURI_INTERNALS__:{metadata:{currentWindow:{label:'main'},currentWebview:{label:'main'}},async invoke(command:string,args:any){
 if(command!=='dispatch')throw new Error('Unexpected command '+command);
 const {action,payload}=args.request;f.calls.push({action,payload});
 if(action==='search')return {hits:payload.kind==='shader'?[shader]:payload.kind==='resourcepack'?[resource]:payload.kind==='modpack'?[pack]:[mod,other],total_hits:48,offset:payload.offset,limit:24};
 if(action==='project') {const h=[mod,other,resource,shader,pack].find(h=>h.project_id===payload.id)!;return {...h,id:h.project_id,body:'Project description.',license:{name:'Fixture license'},updated:'2026-11-01',gallery:[]};}
 if(action==='project_versions'){
   const targets=payload.minecraft?f.instances.filter(i=>i.minecraft===payload.minecraft&&(!payload.loader||i.loader===payload.loader)&&i.status==='ready'&&i.id!==f.noVersionsFor):original.filter(i=>i.status==='ready');
   const versions=targets.flatMap(i=>{const v=release(payload.id,i);return [v,{...v,id:v.id+'-old',version_number:'0.9-'+i.id}];});
   if(f.holdVersions)return new Promise(resolve=>f.pendingVersions.push(()=>resolve(versions)));
   return versions;
 }
 if(action==='mod_plan')return plan(payload);
 if(action==='install_mod_plan'){
   if(f.holdInstall)await new Promise<void>(resolve=>{f.pendingInstall=resolve;});
   f.pendingInstall=null;
   if(f.failInstall)throw new Error('Fixture download failed; no files installed');
   const instance=structuredClone(current(payload.instance_id));const item=payload.items[0];
   instance.mods=instance.mods.filter(m=>m.project_id!==item.version.project_id);
   instance.mods.push({project_id:item.version.project_id,version_id:item.version.id,name:item.name,version:item.version.version_number,filename:item.version.files[0].filename,enabled:true,kind:item.kind,hashes:{},url:'',published:''});
   if(!f.dropReload)f.instances=f.instances.map(i=>i.id===instance.id?instance:i);
   return instance;
 }
 if(action==='pack_download')return {path:'D:/fixture/valley.mrpack',preview:{}};
 throw new Error('Unexpected action '+action);
}}});
function Fixture(){
 const [instances,setInstances]=useState(()=>structuredClone(f.instances));const [,tick]=useState(0);
 f.refresh=()=>setInstances(structuredClone(f.instances));
 f.render=()=>tick(n=>n+1);f.remount=()=>{f.pageKey++;f.render();};
 const value:any={data:{instances},selected:instances.find(i=>i.id===f.selected)??null,settings:defaultSettings,jobs:[],page:'discover',navigate:()=>{},select:()=>{},reload:async()=>f.refresh(),notify:(message:string)=>f.notifications.push(message),confirm:async()=>false,create:()=>{f.created++;},signin:()=>{},play:()=>{},upload:async()=>{},importPack:async(path:string)=>{f.imports.push(path);},run:async(_label:string,work:()=>Promise<unknown>)=>{try{const result=await work();f.refresh();return result;}catch(error){f.notifications.push(String(error));return null;}}};
 return <AppContext.Provider value={value}>{f.view==='review'?<ModReview plan={plan({id:'alpha',project_id:mod.project_id,version_id:release(mod.project_id,current('alpha')).id})} onClose={()=>{f.view='browse';f.render();}}/>:<Discover key={f.pageKey}/>}</AppContext.Provider>;
}
createRoot(document.getElementById('root')!).render(<Fixture/>);
