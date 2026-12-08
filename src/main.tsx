import { createRoot } from "react-dom/client";
import { useEffect, useState } from "react";
import { App } from "./App";
import { ErrorBoundary, Recovery, StartupGate, reportFrontend } from "./components/Recovery";
import "./styles.css";
function RenderFault(){throw new Error("Development-only React render fault");return null;}
function Root(){
 const [error,setError]=useState(""),[renderFault,setRenderFault]=useState(false);
 useEffect(()=>{if(!import.meta.env.DEV)return;const target=window as Window&{__SPUDZWARE_FAULTS__?:(mode:string)=>void};target.__SPUDZWARE_FAULTS__=(mode)=>{if(mode==="render")setRenderFault(true);else if(mode==="rejection")void Promise.reject(new Error("Development-only rejected promise"));else if(mode==="window")setTimeout(()=>{throw new Error("Development-only window error");},0);};const reset=()=>setRenderFault(false);window.addEventListener("spudzware-return-home",reset);return()=>{delete target.__SPUDZWARE_FAULTS__;window.removeEventListener("spudzware-return-home",reset);};},[]);
 useEffect(()=>{document.getElementById("boot-fallback")?.remove();const failed=(event:ErrorEvent)=>{if(event.error)setError(reportFrontend(event.error,"Window error"));};const rejected=(event:PromiseRejectionEvent)=>{event.preventDefault();setError(reportFrontend(event.reason,"Unhandled promise rejection"));};window.addEventListener("error",failed);window.addEventListener("unhandledrejection",rejected);return()=>{window.removeEventListener("error",failed);window.removeEventListener("unhandledrejection",rejected);};},[]);
 return <ErrorBoundary full onHome={()=>window.dispatchEvent(new Event("spudzware-return-home"))}>{error?<Recovery full error={error} onHome={()=>{setError("");window.dispatchEvent(new Event("spudzware-return-home"));}}/>:<StartupGate>{import.meta.env.DEV&&renderFault?<RenderFault/>:<App/>}</StartupGate>}</ErrorBoundary>;
}
const root=document.getElementById("root");if(root)createRoot(root).render(<Root/>);else reportFrontend("The root element is missing","Boot");

import "./quality.css";
import "./desktop-library.css";
