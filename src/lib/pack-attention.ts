/** Keep resolver objects available in details, with a bounded normal review. */
export function packIssue(raw:string){
 let value=raw.trim();
 if(/^[\[{]/.test(value)){
  try{
   const parsed=JSON.parse(value),row=Array.isArray(parsed)?parsed[0]:parsed;
   value=[row?.title??row?.name,row?.detail??row?.message].filter(v=>typeof v==="string").join(": ")||"Compatibility information needs review. View technical details.";
  }catch{value="Compatibility information needs review. View technical details.";}
 }
 return value.length>280?value.slice(0,240)+"… View technical details.":value;
}
