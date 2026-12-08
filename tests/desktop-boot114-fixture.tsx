import {createRoot} from 'react-dom/client';
import {useState} from 'react';
import {StartupVisual} from '../src/components/StartupVisual';
function Fixture(){const [ready,setReady]=useState(false);return <main style={{padding:32,textAlign:'center'}}>{ready?<h1>Launcher ready</h1>:<><StartupVisual/><h1>Loading your launcher.</h1><p>Preparing your local collection…</p><button onClick={()=>setReady(true)}>Complete startup</button></>}</main>;}
createRoot(document.getElementById('root')!).render(<Fixture/>);
