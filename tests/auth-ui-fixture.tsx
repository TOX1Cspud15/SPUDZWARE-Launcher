// Isolated UI fixture only. It does not call Microsoft, keyring or Minecraft services.
import { useState } from "react";
import { createRoot } from "react-dom/client";
import { AppContext } from "../src/lib/context";
import { defaultSettings } from "../src/lib/types";
import { SignIn } from "../src/components/SignIn";
import "../src/styles.css";
import "../src/quality.css";
const fixture = { calls: [] as {action: string; payload: {attemptId?: string}}[], pending: new Map<string, {resolve: (value:unknown)=>void; reject:(value:unknown)=>void}>(), callbacks: new Map<number,(value:unknown)=>void>(), failNext: false, verificationUri:"https://microsoft.com/devicelogin", pollError:"", expiresIn:600, interval:1, deviceSuccess:false };
let callback = 0;
Object.assign(window, { __AUTH_FIXTURE__: fixture, __TAURI_EVENT_PLUGIN_INTERNALS__: {
  unregisterListener(_event: string, id: number) { fixture.callbacks.delete(id); }
}, __TAURI_INTERNALS__: {
  transformCallback(fn: (value:unknown)=>void) { const id=++callback;fixture.callbacks.set(id,fn);return id; },
  unregisterCallback(id: number) { fixture.callbacks.delete(id); },
  async invoke(command: string, args: any) {
    if (command === "plugin:event|listen") return args.handler;
    if (command === "plugin:event|unlisten") { fixture.callbacks.delete(args.eventId); return null; }
    if (command !== "dispatch") throw new Error("Unexpected fixture command");
    const {action,payload}=args.request;fixture.calls.push({action,payload});
    if(action === "auth_browser_login") {
      if(fixture.failNext){fixture.failNext=false;throw new Error('{"identityToken":"XBL3.0 x=user;fixture-secret-xsts"} code_verifier=fixture-secret-verifier');}
      queueMicrotask(()=>{for(const fn of fixture.callbacks.values())fn({event:"launcher-event",id:0,payload:{topic:"task",data:{action,step:"Waiting for Microsoft sign-in in your browser"}}});});
      return new Promise((resolve,reject)=>fixture.pending.set(payload.attemptId,{resolve,reject}));
    }
    if(action === "auth_cancel") { fixture.pending.get(payload.attemptId)?.reject(new Error("Microsoft sign-in cancelled"));fixture.pending.delete(payload.attemptId);return null; }
    if(action === "auth_begin") return {user_code:"UI-FIXTURE",verification_uri:fixture.verificationUri,interval:fixture.interval,expires_at:Date.now()/1000+fixture.expiresIn,expires_in:fixture.expiresIn};
    if(action === "auth_poll") {
      if(fixture.pollError) throw new Error(fixture.pollError);
      if(fixture.deviceSuccess) return {account:{id:"12345678123441238123123456789abc",username:"FixturePlayer",expires_at:Math.floor(Date.now()/1000)+3600,authentication_method:"device_code"}};
      return {pending:true,interval:1};
    }
    if(action === "open_url") return null;
    throw new Error("Unexpected fixture action");
  }
}});
function Fixture(){
  const [visible,setVisible]=useState(true);
  const context={settings:{...defaultSettings,microsoft_client_id:"12345678-1234-4123-8123-123456789abc",microsoft_development_override_enabled:true},reload:async()=>{},notify:()=>{},run:async(_label:string,work:()=>Promise<unknown>)=>work()} as any;
  return <AppContext.Provider value={context}><p style={{padding:24}}>AUTHENTICATION INTERFACE TEST — no live account</p><button onClick={()=>setVisible(true)}>Reopen sign-in</button>{visible&&<SignIn onClose={()=>setVisible(false)}/>}</AppContext.Provider>;
}
createRoot(document.getElementById("root")!).render(<Fixture/>);
