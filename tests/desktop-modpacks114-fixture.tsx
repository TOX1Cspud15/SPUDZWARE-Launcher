// Render the production detail/review/install flow with isolated bridge answers.
import {useState} from 'react';
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {ProjectDetail} from '../src/components/ProjectDetail';
import {PackReview} from '../src/components/PackReview';
import {installNewModpack} from '../src/lib/pack-install';
import {defaultSettings,type Instance,type ModVersion,type PackPreview,type SearchHit} from '../src/lib/types';
const home={id:'existing',name:'Keep my world',minecraft:'26.3',loader:'fabric',status:'ready',mods:[]} as unknown as Instance;
const hit={project_id:'valley',slug:'valley',title:'Valley Pack',project_type:'modpack'} as SearchHit;
function release(id:string,date:string,kind:string,file=id+'.mrpack'):ModVersion{return {id,project_id:'valley',name:id,version_number:id,date_published:date,version_type:kind,game_versions:['1.20.1'],loaders:['forge'],files:[{filename:file,primary:true,url:'https://example.invalid/'+file,size:1,hashes:{}}],dependencies:[]};}
const preview:PackPreview={name:'Valley Pack',version:'latest',minecraft:'1.20.1',loader:'forge',loader_version:'47.4.26',format:'Modrinth',sha256:'a'.repeat(64),files:12,mods:10,bytes:4096,notice:'Files are checked again before installation.',warnings:[],errors:[],missing:[]};
const f={calls:[] as any[],errors:[] as string[],created:[] as Instance[],navigations:[] as any[],empty:false,onlyBeta:false,failBegin:false,holdResume:false,resume:null as null|(()=>void),reset:()=>{},success:[] as string[]};
Object.assign(window,{__PACK_FIXTURE__:f,__TAURI_INTERNALS__:{async invoke(command:string,args:any){
 if(command!=='dispatch')throw Error(command);const {action,payload}=args.request;f.calls.push({action,payload});
 if(action==='project')return {...hit,id:'valley',description:'An automatically configured modpack.',downloads:1,updated:'2026-11-06',gallery:[],license:{name:'Fixture license'}};
 if(action==='project_versions')return f.onlyBeta?[release('old-beta','2024-01-01','beta'),release('new-beta','2026-01-01','beta')]:[release('old','2023-01-01','release'),release('beta','2027-01-01','beta'),release('latest','2026-01-01','release'),release('not-a-pack','2028-01-01','release','source.zip')];
 if(action==='pack_download')return {path:'D:/fixture/'+payload.version_id+'.mrpack',preview:{...preview,version:payload.version_id}};
 if(action==='pack_begin'){if(f.failBegin)throw Error('Archive changed since review; installation was not started');const instance={...home,id:'created-'+(f.created.length+1),name:payload.name,minecraft:payload.minecraft,loader:payload.loader,loader_version:payload.loader_version,status:'setting_up'};f.created.push(instance);return instance;}
 if(action==='pack_resume'){if(f.holdResume)await new Promise<void>(resolve=>f.resume=resolve);return {...f.created.at(-1),status:'ready'};}
 // A fully pinned manifest must not require a redundant loader-catalog request.
 throw Error('Unexpected '+action);
}}});
function Fixture(){
 const [key,setKey]=useState(0),[open,setOpen]=useState(true),[pack,setPack]=useState<{path:string;preview:PackPreview}|null>(null),[status,setStatus]=useState('');
 f.reset=()=>{f.calls=[];f.errors=[];f.created=[];f.navigations=[];f.success=[];setOpen(true);setPack(null);setStatus('');setKey(x=>x+1);};
 const app:any={data:{instances:f.empty?[]:[home]},selected:home,settings:defaultSettings,run:async(label:string,work:()=>Promise<any>,success?:string)=>{setStatus(label);try{const result=await work();if(success){f.success.push(success);setStatus(success);}return result;}catch(error){f.errors.push(String(error));setStatus(String(error));return null;}},navigate:(...args:any[])=>f.navigations.push(args),importPack:async(path:string,_id?:string,inspected?:PackPreview)=>setPack({path,preview:inspected!})};
 return <AppContext.Provider value={app}><main><p role="status">{status}</p><p>Existing instance: 26.3 / Fabric — unchanged</p></main>{open&&<ProjectDetail key={key} hit={hit} initialTargetId="existing" onClose={()=>setOpen(false)}/>} {pack&&<PackReview key={pack.path} preview={pack.preview} onClose={()=>setPack(null)} onImport={(name,choices)=>{const chosen=pack;setPack(null);void installNewModpack(app,chosen.path,name,choices);}}/>}</AppContext.Provider>;
}
createRoot(document.getElementById('root')!).render(<Fixture/>);
