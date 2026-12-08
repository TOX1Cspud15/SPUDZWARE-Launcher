import {createRoot} from 'react-dom/client';
import {useState} from 'react';
import {StartupVisual} from '../src/components/StartupVisual';
import logo from '../src/assets/branding/spudzware-logo.svg';
function Fixture(){const [ready,setReady]=useState(false);return <div className="startup-screen"><div className="startup-card">{ready?<h1>Launcher ready</h1>:<><StartupVisual/><span className="eyebrow">MINECRAFT. MODS. MODPACKS. VR.</span><h1>Loading your launcher.</h1><p>Preparing your local collection…</p><button onClick={()=>setReady(true)}>Complete startup</button></>}<img className="startup-logo baseline-logo" src={logo} alt="" style={{position:'absolute',left:-10000,top:0}}/></div></div>;}
createRoot(document.getElementById('root')!).render(<Fixture/>);
