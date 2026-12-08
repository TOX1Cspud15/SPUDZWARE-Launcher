export interface ServicesAccount { connected:boolean; id:string|null; name:string|null; message:string|null; email?:string|null; deviceName?:string|null }
export interface HostSettings {
  ramMb:number; viewDistance:number; simulationDistance:number; maxPlayers:number;
  preferredLocalPort:number; minecraftVersion:string; software:string; javaArgs:string;
}
export interface HostRecord { id:string; name:string; subdomain:string; hostname:string; settings:HostSettings; status:string; tunnelConnected:boolean; deviceId:string|null }
export interface HostState {
  server:HostRecord; serverStatus:string; tunnelStatus:string; restartRequired:boolean; eulaAccepted:boolean;
  message:string|null; accountId:string;
  telemetry:{localPort:number|null;players:number|null;ramUsedMb:number|null;ramLimitMb:number;serverRunning:boolean}
}
export interface HostingOverview {account:ServicesAccount;servers:HostState[];error:string|null}
export interface HostConnectionCheck {
  checked_at:number; hostname:string; local_port:number; current:boolean;
  local:{ok:boolean;version?:string;players?:number;max_players?:number;error:string|null};
  public:{ok:boolean;version?:string;players?:number;max_players?:number;error:string|null};
  matches_local:boolean|null;
}
export interface LauncherUpdate {
  currentVersion:string; channel:string; keyConfigured:boolean; installSupported:boolean;
  version?:string; notes?:string; available:boolean; error?:string; checked:boolean;
  status?:"idle"|"checking"|"available"|"up_to_date"|"no_release"|"downloading"|"downloaded"|"cancelled"|"failed";
  downloadReady?:boolean; required?:boolean; minimumVersion?:string|null;
}
