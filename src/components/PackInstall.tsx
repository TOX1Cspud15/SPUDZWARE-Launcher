import {latestInstall,installStatus,friendlyStage} from "../lib/installation-state";
import {ContentImage} from "./ContentImage";
import {useCallback,useEffect,useState,useRef} from 'react';
import {api,bytes} from '../lib/api';
import {useApp} from '../lib/context';
import type {Instance,Check} from '../lib/types';
import {Button,Modal,Note} from './ui';
import {packIssue} from '../lib/pack-attention';
export interface PackJob {instance_id:string;state:string;preview:{name:string;version:string};checks:Check[];error:string|null;resolutions:{path:string;mod_id:string;reason:string;timestamp:number}[]}
interface DependencyFact {mod_id:string;dependency:string;kind:string;status:string}
interface Proposal {recommended:boolean;removals:{path:string;mod_id:string;version:string;reason:string}[];remaining:number;notice:string;token:string;facts?:DependencyFact[]}
const packActions=new Set(['pack_import','pack_import_options','pack_resume','pack_resolve_preview']);
export function PackInstall({instance,compact=false}:{instance:Instance;compact?:boolean}){
 const app=useApp(),[job,setJob]=useState<PackJob|null>(null),[proposal,setProposal]=useState<Proposal|null>(null),[details,setDetails]=useState(false),[working,setWorking]=useState(false);
 const task=latestInstall((app.data?.tasks??[]).filter(t=>packActions.has(t.action)),instance.id);
 const active=!!task&&['running','cancelling'].includes(task.status);
 const requestSequence=useRef(0);const reload=useCallback(()=>{const request=++requestSequence.current;return api<PackJob>('pack_job',{id:instance.id}).then(value=>{if(request===requestSequence.current)setJob(value);}).catch(()=>{});},[instance.id]);
 useEffect(()=>{void reload();const timer=setInterval(()=>void reload(),1500);return()=>{clearInterval(timer);requestSequence.current++;};},[reload]);
 if(!job)return null;
 const phase=active?(task.action==='pack_resolve_preview'?'resolving':installStatus(task).toLowerCase()):job.state;
 const control=async(action:'pause'|'cancel'|'remove')=>{setWorking(true);try{await api('pack_job_control',{id:instance.id,control:action});await reload();await app.reload();}catch(e){app.notify(packIssue(String(e)),'error');}finally{setWorking(false);}};
 const resume=()=>{void app.run(`Continuing ${instance.name}`,()=>api('pack_resume',{id:instance.id}),'Modpack installation complete').then(()=>reload());};
 const resolve=()=>{setWorking(true);void api<Proposal>('pack_resolve_preview',{id:instance.id}).then(setProposal).catch(e=>app.notify(packIssue(String(e)),'error')).finally(()=>setWorking(false));};
 return <article className="operation-card" aria-label={`Installation for ${instance.name}`}><header>{(instance.profile_image||instance.pack_image)&&<span style={{width:48,height:48,display:"inline-flex"}}><ContentImage path={instance.profile_image??instance.pack_image} name={instance.name}/></span>}<strong>{instance.name}</strong><span className="badge">{phase.replaceAll('_',' ').toUpperCase()}</span></header>
 <p>{task?friendlyStage(task):phase.replaceAll("_"," ")}</p>
 <p>Minecraft {instance.minecraft} · {instance.loader} {instance.loader_version}</p>
 {task?.installation&&<><p>Overall installation · {task.installation.components.filter(c=>c.status==='COMPLETE').length} / {task.installation.components.length} components</p><progress max={task.installation.components.length} value={task.installation.components.filter(c=>c.status==='COMPLETE').length}/></>}
 {task?.download_summary&&<p>Downloads · {bytes(task.download_summary.received)} over network · {task.download_summary.reused_files} cached files reused · {task.download_summary.files_complete} / {task.download_summary.files_total} files</p>}
 {phase==='needs_attention'&&<><strong>Modpack needs attention</strong><p>{job.checks.filter(c=>c.level==='error').length} conflicts found.</p>{job.checks.filter(c=>c.level==='error').slice(0,8).map((c,n)=><Note warning key={n}>{packIssue(c.detail)}</Note>)}</>}
 {!active&&job.error&&!['needs_attention','cancelled','paused','interrupted'].includes(phase)&&<Note warning>{packIssue(job.error)}</Note>}
 <div className="button-row">
 {phase==='ready'?<Button onClick={()=>app.navigate('instance',instance.id)}>Open</Button>:active?<><Button disabled={working||!task.cancellable||task.status==='cancelling'} onClick={()=>void control('pause')}>Pause</Button><Button disabled={working||!task.cancellable||task.status==='cancelling'} onClick={()=>void control('cancel')}>Cancel</Button></>:<>
 {phase==='needs_attention'?<Button variant="primary" disabled={working} onClick={resolve}>Resolve</Button>:<Button variant="primary" disabled={working} onClick={resume}>{phase==='failed'?'Retry':'Resume'}</Button>}
 {(phase==='needs_attention'||phase==='failed')&&<Button onClick={()=>setDetails(true)}>Review</Button>}
 <Button disabled={working} onClick={()=>void control('cancel')}>Cancel</Button>
 {['failed','cancelled','interrupted'].includes(phase)&&<Button disabled={working} onClick={()=>void app.confirm('Remove incomplete instance?','Remove its staged installation. Completed worlds and shared verified cache remain intact.').then(yes=>{if(yes)return control('remove');})}>Remove incomplete instance</Button>}
 </>}
 {!compact&&<Button onClick={()=>setDetails(true)}>Details</Button>}
 </div>
 {proposal&&<Modal title={proposal.recommended?'Resolution ready':'Automatic resolution not recommended'} onClose={()=>setProposal(null)} footer={<><Button onClick={()=>setProposal(null)}>Back</Button><Button variant="primary" disabled={!proposal.recommended||working} onClick={()=>{setWorking(true);void api('pack_resolve_apply',{id:instance.id,token:proposal.token}).then(async()=>{setProposal(null);await reload();resume();}).catch(e=>app.notify(packIssue(String(e)),'error')).finally(()=>setWorking(false));}}>Apply resolution</Button></>}>
 <Note warning={!proposal.recommended}>{proposal.notice}</Note>{proposal.facts&&<><p>Dependency check: {proposal.facts.filter(f=>f.kind==='REQUIRED').length} required · {proposal.facts.filter(f=>f.kind==='OPTIONAL').length} optional · {new Set(proposal.facts.filter(f=>f.kind==='PROVIDED'&&f.status==='PROVIDED AS NESTED').map(f=>f.mod_id)).size} embedded modules provided by this pack.</p>{proposal.facts.filter(f=>['MISSING','CONFLICTING','WRONG MINECRAFT VERSION'].includes(f.status)).slice(0,8).map((f,n)=><p key={n}>{f.mod_id} · {f.dependency} · {f.status.toLowerCase()}</p>)}</>}<h3>Remove</h3>{proposal.removals.slice(0,8).map(r=><div key={r.path}><strong>{r.mod_id}</strong><p>{r.reason}</p></div>)}<p>Keep: {proposal.remaining} other compatible mod files.</p><p>Your original pack archive and completed worlds remain untouched.</p></Modal>}
 {details&&<Modal title="Modpack review" onClose={()=>setDetails(false)}><p>{job.preview.name} · {job.preview.version}</p>{job.checks.slice(0,8).map((c,n)=><Note warning={c.level==='error'} key={n}>{packIssue(c.detail)}</Note>)}{job.resolutions.length>0&&<><h3>Applied resolutions</h3>{job.resolutions.slice(-12).map((r,n)=><p key={n}>{r.mod_id} · {r.reason}</p>)}</>}<details><summary>View technical details</summary><pre>{JSON.stringify(job,null,2)}</pre></details></Modal>}
 </article>;
}
