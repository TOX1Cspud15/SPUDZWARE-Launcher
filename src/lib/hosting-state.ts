import type {HostState, HostConnectionCheck} from "./hosting";
export function hostingJoinCheck(server:HostState, check?:HostConnectionCheck, now=Date.now()/1000){
  if(!check)return {state:"pending",label:"Not checked",detail:"Check the public address before inviting players."};
  if(!check.current||!server.telemetry.serverRunning||server.serverStatus!=="online"||server.tunnelStatus!=="connected"||check.hostname!==server.server.hostname||check.local_port!==server.telemetry.localPort||now-check.checked_at>60)return {state:"pending",label:"Check again",detail:"The last check is no longer current."};
  if(!check.local.ok)return {state:"error",label:"Local server not responding",detail:check.local.error??"Minecraft did not answer its local status check."};
  if(!check.public.ok)return {state:"error",label:"Public address not responding",detail:check.public.error??"The public Minecraft port did not answer."};
  if(check.matches_local!==true)return {state:"error",label:"Different server response",detail:"The public address responded, but its status did not match this Minecraft server."};
  return {state:"success",label:"Server responding",detail:"The public response matches this server. Players still need the matching version and player access."};
}
export function hostingState(server:HostState){
  const running=server.serverStatus==="online"&&server.telemetry.serverRunning;
  const online=running&&server.tunnelStatus==="connected";
  const connectionError=running&&["error","unauthorized","reconnecting","disconnected"].includes(server.tunnelStatus);
  const accountRequired=running&&server.tunnelStatus==="unauthorized";
  const label=online?"ONLINE":running?connectionError?"CONNECTION ERROR":"CONNECTING YOUR SPUDZWARE ADDRESS":server.serverStatus==="installing"?"SETTING UP":server.serverStatus==="starting"?"STARTING":server.serverStatus==="stopping"?"STOPPING":["error","orphaned","needs recovery"].includes(server.serverStatus)?"REPAIR REQUIRED":"OFFLINE";
  return {running,online,connectionError,accountRequired,label};
}

/** The caller supplies errorMessage(error), which redacts credentials before display. */
export function hostingActionError(detail:string,action:"start"|"stop"|"restart"|"connection"="start"){
  const summary=/not enough.*(?:ram|memory)|not enough available ram|free memory/i.test(detail)
    ?"NOT ENOUGH FREE MEMORY."
    :/SPUDZWARE SIGN.IN REQUIRED|\b401\b/i.test(detail)?"SPUDZWARE SIGN-IN REQUIRED."
    :/\b403\b/.test(detail)?"SPUDZWARE ACCESS DENIED."
    :action==="connection"?"SPUDZWARE CONNECTION FAILED."
    :action==="stop"?"SERVER STOP FAILED."
    :"SERVER SETUP OR START FAILED.";
  return `${summary} ${detail}`.trim();
}
