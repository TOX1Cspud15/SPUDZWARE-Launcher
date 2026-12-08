// Isolated bridge fixture. No account, filesystem, loader installer or remote
// service is called. The production components themselves are rendered.
import {useState} from "react";
import {createRoot} from "react-dom/client";
import {AppContext} from "../src/lib/context";
import {defaultSettings, type PackPreview} from "../src/lib/types";
import {SpudzwareAccount} from "../src/components/SpudzwareAccount";
import {PackReview} from "../src/components/PackReview";
import {ModUploadReview, type ModUploadPreview} from "../src/components/ModUploadReview";
import "../src/styles.css";
const disconnected={connected:false,id:null,name:null,message:null};
const connected={connected:true,id:"fixture-user",email:"fixture@example.test",name:"Fixture user",deviceName:"Gaming PC",message:null};
const policy={expires_in_seconds:60,min_password_length:8,max_password_length:64,message:"Check your SPUDZWARE email for a six-digit code."};
const fixture={calls:[] as any[],pending:new Map<string,{resolve:(value:any)=>void;reject:(error:any)=>void}>(),defer:new Set<string>(),account:disconnected as any,link:{code:"PUBLIC-CODE",verification_url:"https://spudzware.net/link",expires_in_seconds:60,interval_seconds:5,device_name:"Gaming PC"},pollStatus:"pending",recovery:true,failNext:"",imports:[] as any[],notifications:[] as string[]};
Object.assign(window,{__SERVICES_FIXTURE__:fixture,__TAURI_INTERNALS__:{async invoke(command:string,args:any){
 if(command!=="dispatch")throw new Error("Unexpected fixture command");
 const {action,payload}=args.request;fixture.calls.push({action,payload});
 if(fixture.defer.has(action))return new Promise((resolve,reject)=>fixture.pending.set(payload.attemptId||action,{resolve,reject}));
 if(fixture.failNext===action){fixture.failNext="";throw new Error('Service request failed: resetToken=fixture-private-grant linkId=fixture-private-link newPassword=fixture-private-password');}
 if(action==="spudzware_account_status")return fixture.account;
 if(action==="spudzware_account_link_start")return fixture.link;
 if(action==="spudzware_account_link_poll"){if(fixture.pollStatus==="approved")fixture.account=connected;return {status:fixture.pollStatus,account:fixture.pollStatus==="approved"?connected:null,interval_seconds:5};}
 if(action.endsWith("_cancel")||action==="open_url")return null;
 if(action==="spudzware_account_login"){fixture.account=connected;return connected;}
 if(action==="spudzware_account_disconnect"){fixture.account=disconnected;return disconnected;}
 if(action==="spudzware_account_reset_start"){if(!fixture.recovery)throw new Error("Password recovery is temporarily unavailable on the service. Try again later.");return policy;}
 if(action==="spudzware_account_reset_verify"){if(payload.code!=="123456")throw new Error("The recovery code is invalid. Check the code and retry.");return {...policy,message:"Choose a new SPUDZWARE password."};}
 if(action==="spudzware_account_reset_password")return {...policy,message:"Your password was updated. Sign in with your new password."};
 if(action==="mod_upload_dependency_plans")return [{instance_id:"fixture-instance",root_project:"fabric-api",root_version:"api-v1",items:[{name:"Fabric API",dependency:true,kind:"mod",version:{id:"api-v1",project_id:"fabric-api",version_number:"0.99.0",files:[{primary:true,size:1024}],game_versions:["1.20.1"],loaders:["fabric"]}}],warnings:[],bytes:1024}];
 if(action==="versions")return {latest:{release:"1.20.1"},versions:[{id:"1.20.1",type:"release"},{id:"1.21.1",type:"release"}]};
 if(action==="loaders"||action==="server_loaders")return [{loader:"vanilla",supported:true,versions:[]},{loader:"fabric",supported:true,versions:[{version:"0.16.14",stable:true}]},{loader:"forge",supported:true,versions:[{version:"47.4.26",stable:true}]},{loader:"neoforge",supported:false,versions:[],reason:"No official release for this Minecraft version"},{loader:"quilt",supported:true,versions:[{version:"0.29.2",stable:true}]}];
 throw new Error(`Unexpected fixture action: ${action}`);
}}});
const generic:PackPreview={name:"Fixture pack",version:"1.0",minecraft:null,loader:null,loader_version:null,files:4,mods:1,bytes:2048,notice:"The upload is inspected before creating an instance. Worlds are preserved.",format:"Generic ZIP",sha256:"a".repeat(64),warnings:["Compatibility requires your Minecraft and loader choices."],errors:[],missing:[],needs_minecraft_choice:true,needs_loader_choice:true};
function Fixture(){
 const[mounted,setMounted]=useState(true),[review,setReview]=useState<string|null>(null);
 const context={settings:defaultSettings,reload:async()=>{},notify:(message:string)=>fixture.notifications.push(message),confirm:async()=>true,run:async(_label:string,work:()=>Promise<unknown>)=>work()} as any;
 const preview=review==="missing"?{...generic,minecraft:"1.20.1",loader:"forge" as const,loader_version:"47.4.26",missing:["CurseForge projectID 42 / fileID 77"]}:review==="update"?{...generic,minecraft:"1.20.1",loader:"forge" as const,loader_version:"47.4.26"}:generic;
 const mod:ModUploadPreview={filename:"fixture.jar",size:512,sha256:"b".repeat(64),descriptors:[{id:"fixture",version:"1.0",loader:"fabric",minecraft:[],client_only:false}],minecraft:"1.20.1",loader:"fabric",warnings:review==="wrongmod"?["This mod targets a different Minecraft version."]:["Minecraft compatibility is unknown."],errors:review==="collision"?["A different file with this filename is already installed."]:[],uncertain:review!=="dependencies",suggested_profile:review==="wrongmod"?{minecraft:"1.21.1",loader:"fabric",name:"fixture"}:null,dependencies:review==="dependencies"?[{id:"fabric-api",requirement:"*",project:"fabric-api"}]:[]};
 return <AppContext.Provider value={context}><main style={{padding:32}}><p>INTERFACE FIXTURE — no live account or file operations</p><button onClick={()=>setMounted(v=>!v)}>Toggle account component</button>{mounted&&<SpudzwareAccount/>}<div className="button-row">{["generic","missing","update","server","mod","wrongmod","collision","dependencies"].map(value=><button key={value} onClick={()=>setReview(value)}>Review {value}</button>)}</div></main>
 {review&&(review==="mod"||review==="wrongmod"||review==="collision"||review==="dependencies"?<ModUploadReview preview={mod} path={review==="dependencies"?"/fixture.jar":undefined} targetId={review==="dependencies"?"fixture-instance":undefined} onCreateProfile={()=>fixture.imports.push({createProfile:true})} onClose={()=>setReview(null)} onInstall={(confirmed,plans)=>{fixture.imports.push({mod:true,confirmed,plans});setReview(null);}}/>:<PackReview preview={preview} server={review==="server"} updating={review==="update"} changes={review==="update"?{removed:["mods/old.jar"],configuration_changes:["config/settings.toml"],notice:"A backup is created before updating. Modified files are retained."}:undefined} onClose={()=>setReview(null)} onImport={(name,choices)=>{fixture.imports.push({name,choices});setReview(null);}}/>)}</AppContext.Provider>;
}
const fixtureRoot=createRoot(document.getElementById("root")!);
fixtureRoot.render(<Fixture/>);
export function closeFixture(){fixtureRoot.unmount();}
