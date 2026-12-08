import { useEffect, useRef, useState } from "react";
import { Copy, ExternalLink, Link2, LockKeyhole, Unplug } from "lucide-react";
import { api, errorMessage, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { ServicesAccount } from "../lib/hosting";
import { Button, Field, Modal, Note } from "./ui";
type Screen="choose"|"link"|"login"|"email"|"code"|"password"|"done";
type LinkCode={code:string;verification_url:string;expires_in_seconds:number;interval_seconds:number;device_name:string};
type LinkState={status:string;account:ServicesAccount|null;interval_seconds:number};
type ResetStep={expires_in_seconds:number;min_password_length:number;max_password_length:number;message:string};
export function SpudzwareAccount({onChange,currentAccount}:{onChange?:()=>void;currentAccount?:ServicesAccount}) {
 const app=useApp(); const [account,setAccount]=useState<ServicesAccount|null>(null);
 const [open,setOpen]=useState(false),[screen,setScreen]=useState<Screen>("choose"),[email,setEmail]=useState(""),[password,setPassword]=useState(""),[confirmation,setConfirmation]=useState(""),[code,setCode]=useState("");
 const [busy,setBusy]=useState(false),[error,setError]=useState(""),[link,setLink]=useState<LinkCode|null>(null),[policy,setPolicy]=useState<ResetStep|null>(null),[deadline,setDeadline]=useState(0),[remaining,setRemaining]=useState(0),[message,setMessage]=useState("");
 const attempt=useRef<{id:string;kind:"link"|"reset"}|null>(null), alive=useRef(true), working=useRef(false), committing=useRef(false), sequence=useRef(0);
 async function refresh(){if(native()){const a=await api<ServicesAccount>("spudzware_account_status");if(alive.current)setAccount(a);}}
 function cancel(){const a=attempt.current;attempt.current=null;if(a)void api(`spudzware_account_${a.kind==="link"?"link":"reset"}_cancel`,{attemptId:a.id}).catch(()=>{});}
 function clear(){setPassword("");setConfirmation("");setCode("");setLink(null);setPolicy(null);setDeadline(0);setMessage("");setError("");}
 function change(next:Screen){if(committing.current)return;sequence.current++;cancel();clear();working.current=false;setBusy(false);setScreen(next);}
 function close(){if(committing.current||(working.current&&screen==="login"))return;sequence.current++;cancel();clear();setEmail("");setOpen(false);working.current=false;setBusy(false);void refresh().catch(()=>{});}
 useEffect(()=>{alive.current=true;void refresh().catch(e=>{if(alive.current)setError(errorMessage(e));});return()=>{alive.current=false;cancel();};},[]);
 useEffect(()=>{if(currentAccount)setAccount(currentAccount);},[currentAccount]);
 useEffect(()=>{if(!deadline)return;const tick=()=>setRemaining(Math.max(0,Math.ceil((deadline-Date.now())/1000)));tick();const timer=setInterval(tick,1000);return()=>clearInterval(timer);},[deadline]);
 useEffect(()=>{if(!deadline||remaining>0||committing.current)return;if(screen==="link"||screen==="code"||screen==="password"){cancel();setLink(null);setPassword("");setConfirmation("");setCode("");setDeadline(0);setError("This attempt expired. Request a new code to continue.");}},[remaining,deadline,screen]);
 useEffect(()=>{
  if(!open||screen!=="link"||!link||!attempt.current)return;
  const id=attempt.current.id;let disposed=false,timer:ReturnType<typeof setTimeout>;
  async function poll(){if(disposed||attempt.current?.id!==id)return;try{
   const result=await api<LinkState>("spudzware_account_link_poll",{attemptId:id});
   if(disposed||attempt.current?.id!==id||!alive.current)return;
   if(result.status==="approved"&&result.account?.connected){attempt.current=null;setAccount(result.account);clear();setOpen(false);app.notify("SPUDZWARE account connected");onChange?.();return;}
   if(result.status!=="pending"){cancel();setLink(null);setDeadline(0);setError(result.status==="expired"?"Link code expired. Request a new code.":"Link request was cancelled. Request a new code.");return;}
   timer=setTimeout(poll,Math.min(30,Math.max(5,result.interval_seconds))*1000);
  }catch(e){if(!disposed&&attempt.current?.id===id){cancel();setLink(null);setDeadline(0);setError(errorMessage(e));}}}
  timer=setTimeout(poll,Math.min(30,Math.max(5,link.interval_seconds))*1000);
  return()=>{disposed=true;clearTimeout(timer);};
 },[open,screen,link]);
 async function startLink(){if(working.current)return;change("link");const generation=sequence.current;const id=crypto.randomUUID();attempt.current={id,kind:"link"};working.current=true;setBusy(true);try{
  const value=await api<LinkCode>("spudzware_account_link_start",{attemptId:id});if(attempt.current?.id!==id||!alive.current)return;
  setLink(value);setDeadline(Date.now()+value.expires_in_seconds*1000);setRemaining(value.expires_in_seconds);
 }catch(e){if(attempt.current?.id===id){cancel();setError(errorMessage(e));}}finally{if(alive.current&&sequence.current===generation){working.current=false;setBusy(false);}}}
 async function login(){if(working.current||committing.current)return;const generation=++sequence.current;working.current=true;committing.current=true;setBusy(true);setError("");try{
  const a=await api<ServicesAccount>("spudzware_account_login",{email,password});if(!alive.current)return;setAccount(a);clear();setOpen(false);app.notify("SPUDZWARE account connected");onChange?.();
 }catch(e){if(alive.current){setError(errorMessage(e));setPassword("");}}finally{if(sequence.current===generation){working.current=false;committing.current=false;if(alive.current)setBusy(false);}}}
 async function recover(){if(working.current)return;const generation=++sequence.current;cancel();const id=crypto.randomUUID();attempt.current={id,kind:"reset"};working.current=true;setBusy(true);setError("");try{
  const p=await api<ResetStep>("spudzware_account_reset_start",{attemptId:id,email});if(!alive.current||attempt.current?.id!==id)return;setPolicy(p);setMessage(p.message);setScreen("code");setDeadline(Date.now()+p.expires_in_seconds*1000);setRemaining(p.expires_in_seconds);
 }catch(e){if(attempt.current?.id===id){cancel();setError(errorMessage(e));}}finally{if(alive.current&&sequence.current===generation){working.current=false;setBusy(false);}}}
 async function verify(){const id=attempt.current?.id;if(!id||working.current)return;const generation=sequence.current;working.current=true;setBusy(true);setError("");try{
  const p=await api<ResetStep>("spudzware_account_reset_verify",{attemptId:id,code});if(!alive.current||attempt.current?.id!==id)return;setCode("");setPolicy(p);setMessage(p.message);setScreen("password");setDeadline(Date.now()+p.expires_in_seconds*1000);setRemaining(p.expires_in_seconds);
 }catch(e){if(alive.current&&attempt.current?.id===id){setCode("");setError(errorMessage(e));}}finally{if(sequence.current===generation){working.current=false;if(alive.current)setBusy(false);}}}
 async function reset(){const id=attempt.current?.id;if(!id||working.current)return;const generation=sequence.current;working.current=true;committing.current=true;setBusy(true);setError("");try{
  const p=await api<ResetStep>("spudzware_account_reset_password",{attemptId:id,newPassword:password,confirmation});if(!alive.current||attempt.current?.id!==id)return;attempt.current=null;clear();setMessage(p.message);setScreen("done");
 }catch(e){if(alive.current){cancel();setPassword("");setConfirmation("");setDeadline(0);setError(errorMessage(e));}}finally{if(sequence.current===generation){working.current=false;committing.current=false;if(alive.current)setBusy(false);}}}
 async function disconnect(){if(working.current||!await app.confirm("Disconnect SPUDZWARE services?","Your hosting tunnels will disconnect. Local server processes remain under the launcher's controls until you stop them."))return;working.current=true;setBusy(true);try{await api("spudzware_account_disconnect");await refresh();onChange?.();app.notify("SPUDZWARE account disconnected");}catch(e){setError(errorMessage(e));}finally{working.current=false;setBusy(false);}}
 const validPassword=!!policy&&Array.from(password).length>=policy.min_password_length&&Array.from(password).length<=policy.max_password_length&&password===confirmation;
 return <section className="services-account"><div><strong>SPUDZWARE account</strong><p>{account?.connected?(account.email||account.name):"Connect to manage public addresses and Local Hosting."}</p>{account?.connected&&<small>{account.deviceName||"Gaming PC"}</small>}</div>
 <Button disabled={!native()} busy={!open&&busy} onClick={()=>account?.connected?void disconnect():(clear(),setScreen("choose"),setOpen(true))}>{account?.connected?<Unplug size={16}/>:<Link2 size={16}/>} {account?.connected?"Disconnect SPUDZWARE Account":"Connect SPUDZWARE Account"}</Button>
 {(account?.message||(!open&&error))&&<Note warning>{account?.message||error}</Note>}
 {open&&<Modal title={screen==="done"?"Password updated":["email","code","password"].includes(screen)?"Recover SPUDZWARE password":"Connect SPUDZWARE Account"} onClose={close} busy={busy&&["login","password"].includes(screen)} footer={<><Button disabled={committing.current} onClick={close}>Cancel</Button>
 {screen==="login"&&<Button variant="primary" busy={busy} disabled={!email||!password} onClick={()=>void login()}>Connect account</Button>}
 {screen==="email"&&<Button variant="primary" busy={busy} disabled={!email} onClick={()=>void recover()}>Send recovery code</Button>}
 {screen==="code"&&<Button variant="primary" busy={busy} disabled={!/^\d{6}$/.test(code)||!attempt.current} onClick={()=>void verify()}>Verify code</Button>}
 {screen==="password"&&<Button variant="primary" busy={busy} disabled={!validPassword||!attempt.current} onClick={()=>void reset()}>Update password</Button>}
 {screen==="done"&&<Button variant="primary" onClick={()=>change("login")}>Return to sign-in</Button>}</>}>
 {screen==="choose"&&<><p>Approve this Gaming PC from the SPUDZWARE website.</p><Button variant="primary" onClick={()=>void startLink()}><Link2 size={16}/>Link with code (recommended)</Button><p><Button variant="ghost" onClick={()=>change("login")}>Use email and password</Button></p></>}
 {screen==="link"&&<><p>Sign in at SPUDZWARE, enter this code, and approve <strong>Gaming PC</strong>.</p>{link?<><Field label="Link code"><input readOnly value={link.code} aria-label="Link code"/></Field><p>Expires in {Math.floor(remaining/60)}:{String(remaining%60).padStart(2,"0")}. Waiting for your approval…</p><div className="button-row"><Button onClick={()=>void navigator.clipboard.writeText(link.code).then(()=>app.notify("Link code copied")).catch(()=>setError("Select the link code and copy it."))}><Copy size={16}/>Copy code</Button><Button onClick={()=>void api("open_url",{url:link.verification_url}).catch(e=>setError(errorMessage(e)))}><ExternalLink size={16}/>Open SPUDZWARE link page</Button></div></>:<Button busy={busy} onClick={()=>void startLink()}>Request a new code</Button>}<p><Button variant="ghost" disabled={busy} onClick={()=>change("login")}>Use email and password</Button></p></>}
 {screen==="login"&&<><form onSubmit={e=>{e.preventDefault();void login();}}><Field label="SPUDZWARE email"><input type="email" autoComplete="username" value={email} onChange={e=>setEmail(e.target.value)} disabled={busy}/></Field><Field label="Password"><input type="password" autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)} disabled={busy}/></Field><button type="submit" className="sr-only">Connect account</button></form><Button variant="ghost" disabled={busy} onClick={()=>change("email")}>Forgot password?</Button><Button variant="ghost" disabled={busy} onClick={()=>change("choose")}>Link with code</Button></>}
 {screen==="email"&&<><p>Enter your SPUDZWARE email. Recovery changes your password; your Google login remains available.</p><Field label="SPUDZWARE email"><input type="email" autoComplete="email" value={email} disabled={busy} onChange={e=>setEmail(e.target.value)}/></Field><Button variant="ghost" disabled={busy} onClick={()=>change("login")}>Return to sign-in</Button></>}
 {screen==="code"&&<><p>{message}</p><Field label="Six-digit recovery code"><input inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={code} disabled={busy} onChange={e=>setCode(e.target.value.replace(/\D/g,"").slice(0,6))}/></Field>{deadline>0&&<p>Code expires in {remaining} seconds.</p>}<Button variant="ghost" disabled={busy} onClick={()=>change("email")}>Request a new code</Button></>}
 {screen==="password"&&<><p>{message}</p><Field label={`New password (${policy?.min_password_length}–${policy?.max_password_length} characters)`}><input type="password" autoComplete="new-password" value={password} disabled={busy} onChange={e=>setPassword(e.target.value)}/></Field><Field label="Confirm new password"><input type="password" autoComplete="new-password" value={confirmation} disabled={busy} onChange={e=>setConfirmation(e.target.value)}/></Field>{confirmation&&confirmation!==password&&<Note warning>The passwords do not match.</Note>}{deadline>0&&<p>Reset grant expires in {remaining} seconds.</p>}<Button variant="ghost" disabled={busy} onClick={()=>change("email")}>Request a new code</Button></>}
 {screen==="done"&&<Note>{message}</Note>}{error&&<Note warning>{error}</Note>}
 <Note><LockKeyhole size={15}/> Your service session is saved in the operating system's credential store. Microsoft sign-in for Minecraft is separate.</Note>
 </Modal>}</section>;
}
