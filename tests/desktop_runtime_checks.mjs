import assert from 'node:assert/strict';
import {runtimeCheck,readinessAction} from '../src/lib/runtime-checks.ts';
let calls=0,resolve;const check=()=>{calls++;return new Promise(r=>{resolve=r;});};
const first=runtimeCheck('same-profile',check);const second=runtimeCheck('same-profile',check);
assert.equal(first,second);await Promise.resolve();assert.equal(calls,1);resolve({status:'READY'});assert.deepEqual(await first,{status:'READY'});
assert.notEqual(runtimeCheck('same-profile',()=>Promise.resolve('fresh')),first,'Completed checks are not cached');
let fail;const a=runtimeCheck('fail',()=>new Promise((_,reject)=>{fail=reject;}));const b=runtimeCheck('fail',()=>Promise.resolve('wrong'));assert.equal(a,b);await Promise.resolve();fail(new Error('Drive unavailable'));await assert.rejects(a,/Drive unavailable/);assert.equal(await runtimeCheck('fail',()=>Promise.resolve('retry')),'retry');
assert.equal(await runtimeCheck('profile-two',()=>Promise.resolve('independent')),'independent');
console.log('PASS: overlapping readiness requests coalesced; changed profiles, failures and later checks remain fresh.');

assert.equal(readinessAction('JAVA REQUIRED'),'JAVA SETTINGS');
assert.equal(readinessAction('MODS NEED ATTENTION'),'REVIEW MODS');
assert.equal(readinessAction('CHECK TIMED OUT'),'CHECK AGAIN');
assert.equal(readinessAction('READY',true),'CHECK AGAIN');
assert.equal(readinessAction('REPAIR REQUIRED'),null,'Genuine damaged files keep the existing repair flow');

let finishSlow,slowCalls=0;
const slow=runtimeCheck('slow',()=>{slowCalls++;return new Promise(r=>{finishSlow=r;});},10);
await assert.rejects(slow,/Checking took too long/);
assert.equal(runtimeCheck('slow',()=>{slowCalls++;return Promise.resolve('duplicate');}),slow,'Timed-out display must not queue duplicate background disk work');
assert.equal(slowCalls,1);finishSlow('finished');await Promise.resolve();await Promise.resolve();
assert.equal(await runtimeCheck('slow',()=>Promise.resolve('fresh')),'fresh');
console.log('PASS: hung check stops spinning; retry cannot queue another disk worker until the original finishes.');
