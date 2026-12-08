import {useState} from 'react';
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {defaultSettings} from '../src/lib/types';
import {ModReview} from '../src/components/ModReview';
import {InstancePage} from '../src/pages/InstancePage';
import {LogViewer} from '../src/components/LogViewer';
import {startPanelPolling} from '../src/lib/background-work';
const instance:any={id:'fixture',name:'Friends survival',minecraft:'1.21.8',loader:'fabric',loader_version:'0.16.14',java_major:21,ram_mb:4096,jvm_args:[],vr:false,status:'ready',mods:[{project_id:'project',name:'Example mod',version:'1.0',enabled:true,kind:'mod',filename:'example.jar',hashes:{}}]};
const version:any={id:'new',project_id:'project',name:'Example mod',version_number:'1.1',game_versions:['1.21.8'],loaders:['fabric'],files:[],dependencies:[]};
const plan:any={instance_id:'fixture',root_project:'project',root_version:'new',items:[{version,name:'Example mod',kind:'mod',dependency:false},{version:{...version,id:'dep',project_id:'dependency',version_number:'2.0'},name:'Required library',kind:'mod',dependency:true}],warnings:[],bytes:4096};
const f={calls:[] as any[],navigations:[] as any[],visibility:'visible',polls:0};
Object.defineProperty(document,'visibilityState',{get:()=>f.visibility});
Object.assign(window,{__CROSS_FIXTURE__:f,__TAURI_INTERNALS__:{metadata:{currentWindow:{label:'main'},currentWebview:{label:'main'}},convertFileSrc:()=>'',async invoke(command:string,args:any){
 if(command==='plugin:dialog|save')return 'D:\\Shared\\Friends-survival.spw';
 if(command!=='dispatch')throw new Error(command);const {action,payload}=args.request;f.calls.push({action,payload});
 if(action==='backups')return [];if(action==='logs')return 'MixinApplyError: Example mod failed';if(action==='doctor')return [{title:'A mod could not apply its game patch',detail:'Review the named mod and its dependencies.',confidence:'Likely',evidence:'MixinApplyError: Example mod failed'}];
 if(action==='install_mod_plan')return instance;if(action==='pack_export_options')return {excluded_private_files:[],missing_files:[],bundled_files:0};throw new Error('Unexpected action '+action);
 }}});
function Fixture(){const [view,setView]=useState('review');const app:any={data:{instances:[instance],running:[],settings:defaultSettings,system:{ram_mb:16384},data_dir:''},selected:instance,settings:defaultSettings,jobs:[],page:'instance',reload:async()=>{},notify:()=>{},select:()=>{},navigate:(...a:any[])=>f.navigations.push(a),confirm:async()=>true,run:async(_label:string,task:()=>Promise<any>)=>task(),play:async()=>{}};
return <AppContext.Provider value={app}><div style={{padding:24}}><nav>{['review','share','logs'].map(name=><button key={name} onClick={()=>setView(name)}>{name}</button>)}</nav>{view==='review'?<ModReview plan={plan} onClose={()=>setView("share")} onInstalled={()=>setView("share")}/>:view==='share'?<InstancePage/>:<LogViewer instance={instance}/>}</div></AppContext.Provider>}
startPanelPolling(async()=>{f.polls++;},200);
createRoot(document.getElementById('root')!).render(<Fixture/>);
