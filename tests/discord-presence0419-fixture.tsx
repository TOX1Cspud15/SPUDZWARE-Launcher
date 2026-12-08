// Disposable settings bridge: does not read or change real launcher/account data.
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {Settings} from '../src/pages/Settings';
import {defaultSettings} from '../src/lib/types';
const f={saved:null as any,settings:{...defaultSettings,notifications:false,microsoft_client_id:'preserve-public-client',microsoft_authority:'consumers'}};
(window as any).__DISCORD_FIXTURE__=f;
Object.defineProperty(window,'__TAURI_INTERNALS__',{value:{invoke:async(_command:string,args:any)=>{const r=args.request;if(r.action==='save_settings'){f.saved=r.payload;return true;}throw new Error('Unexpected settings operation '+r.action);}}});
const app={settings:f.settings,data:{version:'0.4.19'},jobs:[],run:async(_label:string,action:()=>Promise<any>)=>await action(),notify:()=>{}} as any;
const root=createRoot(document.getElementById('root')!);root.render(<AppContext.Provider value={app}><Settings initialCategory='Privacy'/></AppContext.Provider>);
export function closeFixture(){root.unmount();}
