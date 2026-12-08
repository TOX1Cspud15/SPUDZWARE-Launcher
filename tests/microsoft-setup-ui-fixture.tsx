// UI-only native bridge fixture. No real Microsoft, keyring, account or launcher process.
import { useState } from "react";
import { createRoot } from "react-dom/client";
import { AppContext } from "../src/lib/context";
import { defaultSettings } from "../src/lib/types";
import type { Settings as Config, MicrosoftDiagnostics } from "../src/lib/types";
import { Settings } from "../src/pages/Settings";
import { SignIn } from "../src/components/SignIn";
import "../src/styles.css";
const publisherId = "12345678-1234-4123-8123-123456789abc";
const fixture = {
  calls: [] as {action:string; payload:any}[],
  settings: {...defaultSettings}, publisherConfigured: true,
  pending: new Map<string,{resolve:(value:unknown)=>void; reject:(error:Error)=>void}>(),
  refresh: async () => {},
};
function diagnostics(settings: Config = fixture.settings): MicrosoftDiagnostics {
  const configured = settings.microsoft_development_override_enabled || fixture.publisherConfigured;
  return { configured, developmentBuild:false,
    source:settings.microsoft_development_override_enabled ? "developmentOverride" : configured ? "publisher" : null,
    clientId:settings.microsoft_development_override_enabled ? settings.microsoft_client_id : configured ? publisherId : null,
    authority:settings.microsoft_development_override_enabled ? settings.microsoft_authority : "consumers",
    accountAudience:"Personal Microsoft Accounts", windowsRedirect:"http://localhost",
    browserPkce:configured ? "Ready locally; registration requires live sign-in" : "Not Ready", deviceCode:configured ? "Ready locally; requires public client flow" : "Not Ready",
    publicClientFlow:"Required", androidRedirect:null, androidBrowser:"Native Android adapter pending", questLogin:"Device Code primary; native Quest adapter pending",
    publisherClientId:fixture.publisherConfigured ? "Configured" : "Not Configured", secureTokenStorage:"Native adapter; not tested",
    xboxAuthentication:"Needs live sign-in test", minecraftServices:"Needs live ownership verification", configurationError:null,
    notice:"Fixture metadata only; no live authentication",
  };
}
Object.assign(window, {__MICROSOFT_SETUP_FIXTURE__:fixture, __TAURI_INTERNALS__: {
  async invoke(command:string, args:any) {
    if(command !== "dispatch") throw new Error("Unexpected fixture command");
    const {action,payload} = args.request; fixture.calls.push({action,payload});
    if(action === "spudzware_account_status") return {connected:false};
    if(action === "microsoft_auth_diagnostics") return diagnostics();
    if(action === "microsoft_save_development_config") {
      fixture.settings = {...fixture.settings, microsoft_client_id:payload.clientId, microsoft_authority:payload.authority, microsoft_development_override_enabled:payload.enabled};
      return diagnostics();
    }
    if(action === "save_settings") { fixture.settings = {...payload}; return payload; }
    if(action === "microsoft_test_configuration") return new Promise((resolve,reject)=>fixture.pending.set(payload.attemptId,{resolve,reject}));
    if(action === "auth_cancel") { fixture.pending.get(payload.attemptId)?.reject(new Error("Microsoft configuration test cancelled")); fixture.pending.delete(payload.attemptId); return null; }
    throw new Error("Unexpected fixture action");
  }
}});
function Fixture() {
  const [settings,setSettings] = useState(fixture.settings), [,refresh] = useState(0), [signin,setSignin] = useState(false);
  fixture.refresh = async () => { setSettings({...fixture.settings}); refresh(n=>n+1); };
  const data = {accounts:[{id:"12345678123441238123123456789abc",username:"FixturePlayer",authentication_method:"browser",reauthentication_required:true}],settings,microsoft_auth:diagnostics(settings),microsoft_publisher:{configured:fixture.publisherConfigured,clientId:fixture.publisherConfigured ? publisherId : null}};
  const context = {settings,data,jobs:[],notify:()=>{},reload:fixture.refresh,signin:()=>setSignin(true),navigate:()=>{},confirm:async()=>false,run:async(_label:string, work:()=>Promise<unknown>)=>{const result=await work();await fixture.refresh();return result;}} as any;
  return <AppContext.Provider value={context}><p style={{padding:16}}>MICROSOFT SETUP UI FIXTURE — no real registration or account</p><Settings initialCategory="Advanced"/>{signin && <SignIn onClose={()=>setSignin(false)}/>}</AppContext.Provider>;
}
createRoot(document.getElementById("root")!).render(<Fixture/>);
