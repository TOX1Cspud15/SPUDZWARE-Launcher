// Isolated public-release UI fixture. No real accounts, settings or services.
import {createRoot} from 'react-dom/client';
import {AppContext} from '../src/lib/context';
import {Settings} from '../src/pages/Settings';
import {defaultSettings} from '../src/lib/types';
let version='1.0.0';
const calls:string[]=[];
(window as any).__PUBLIC_RELEASE_CALLS__=calls;
(window as any).__TAURI_EVENT_PLUGIN_INTERNALS__={unregisterListener:()=>{}};
Object.defineProperty(window,'__TAURI_INTERNALS__',{value:{
  transformCallback:()=>1,
  invoke:async(command:string,args:any)=>{
    if(command==='plugin:event|listen')return 1;
    if(command==='plugin:event|unlisten')return;
    const action=args?.request?.action;calls.push(action);
    if(action==='launcher_update_status')return {status:'up_to_date',available:false,currentVersion:version,channel:'stable',keyConfigured:true,installSupported:true,checked:true};
    throw new Error('Unexpected release-fixture operation '+action);
  },
}});
const root=createRoot(document.getElementById('root')!);
export function renderRelease(value='1.0.0',category='About'){
  version=value;
  const app={settings:{...defaultSettings,developer_mode:true},data:{version,running:[],hosting_active:0},jobs:[],notify:()=>{},run:async(_:string,operation:()=>Promise<any>)=>await operation()} as any;
  root.render(<AppContext.Provider value={app}><Settings key={category+value} initialCategory={category}/></AppContext.Provider>);
}
export function closeFixture(){root.unmount();}
