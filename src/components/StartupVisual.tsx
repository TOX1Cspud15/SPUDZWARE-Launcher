import {useEffect,useState} from "react";
import logo from "../assets/branding/spudzware-logo.svg";

export function StartupVisual(){
  const [failed,setFailed]=useState(false);
  const [reduced,setReduced]=useState(()=>matchMedia("(prefers-reduced-motion: reduce)").matches);
  useEffect(()=>{const media=matchMedia("(prefers-reduced-motion: reduce)");const changed=()=>setReduced(media.matches);media.addEventListener("change",changed);return()=>media.removeEventListener("change",changed);},[]);
  // Visual only: startup never waits for the animation or its decoder.
  return <div className="startup-logo startup-visual" aria-label="SPUDZWARE">
    {failed||reduced?<img src={logo} alt="SPUDZWARE"/>:<video autoPlay muted playsInline loop preload="auto" aria-hidden="true" onError={()=>setFailed(true)}><source src="/spudzware-boot.mp4" type="video/mp4"/></video>}
  </div>;
}
