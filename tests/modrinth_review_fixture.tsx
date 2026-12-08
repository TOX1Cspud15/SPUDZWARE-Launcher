// Exercise the production review with an isolated loader bridge.
import React,{act} from "react";
import {createRoot} from "react-dom/client";
import {PackReview} from "../src/components/PackReview";
import type {PackPreview} from "../src/lib/types";
const state={imports:[] as any[]};
Object.assign(window,{__PACK_REVIEW__:state,__TAURI_INTERNALS__:{async invoke(_command:string,args:any){
 if(args.request.action==="loaders")return [{loader:"fabric",supported:true,versions:[{version:"0.19.3",stable:true}]}];
 throw new Error("Unexpected test request: "+args.request.action);
}}});
let root:any;
export async function review(warnings:string[]=[],errors:string[]=[],missing:string[]=[]) {
 if(root)await act(async()=>root.unmount());state.imports=[];document.body.innerHTML='<div id="root"></div>';
 root=createRoot(document.getElementById("root")!);
 const preview:PackPreview={name:"Fixture pack",version:"6.5.0",minecraft:"1.21.1",loader:"fabric",loader_version:"0.19.3",files:50,mods:50,bytes:1000,notice:"Creates a dedicated instance.",format:"Modrinth",sha256:"a".repeat(64),warnings,errors,missing,needs_minecraft_choice:false,needs_loader_choice:false};
 await act(async()=>{root.render(<PackReview preview={preview} onClose={()=>{}} onImport={(name,choices)=>state.imports.push({name,choices})}/>);await new Promise(r=>setTimeout(r,0));});
}
export async function click(text:string){const button=[...document.querySelectorAll("button")].find(b=>b.textContent?.trim()===text);if(!button)throw new Error("Missing button: "+text);await act(async()=>{button.click();await new Promise(r=>setTimeout(r,0));});}
export async function close(){if(root)await act(async()=>root.unmount());}
