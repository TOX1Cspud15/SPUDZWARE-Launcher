import assert from 'node:assert/strict';
import {hostingState,hostingActionError} from '../src/lib/hosting-state.ts';
const state=(serverStatus,tunnelStatus,serverRunning)=>({serverStatus,tunnelStatus,telemetry:{serverRunning}});
for(const [s,r,p,label] of [['installing','reconnecting',false,'SETTING UP'],['starting','connected',true,'STARTING'],['online','connecting',true,'CONNECTING YOUR SPUDZWARE ADDRESS'],['online','connected',true,'ONLINE'],['online','unauthorized',true,'CONNECTION ERROR'],['online','reconnecting',true,'CONNECTION ERROR'],['online','error',true,'CONNECTION ERROR'],['online','connected',false,'OFFLINE'],['stopping','connected',true,'STOPPING'],['error','disconnected',false,'REPAIR REQUIRED'],['offline','disconnected',false,'OFFLINE']])assert.equal(hostingState(state(s,r,p)).label,label);
assert.equal(hostingState(state('online','unauthorized',true)).accountRequired,true);
assert.equal(hostingState(state('online','error',true)).running,true);
assert(hostingActionError('SPUDZWARE (HTTP 401): Please log in first.').startsWith('SPUDZWARE SIGN-IN REQUIRED.'));
assert(hostingActionError('SPUDZWARE (HTTP 403): Only the owner can manage this route.').startsWith('SPUDZWARE ACCESS DENIED.'));
console.log('15 production hosting-state checks PASS; no physical-device/public-relay claim.');
