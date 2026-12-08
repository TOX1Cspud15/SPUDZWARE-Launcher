import {useState} from "react";
import {native,readPreference} from "../lib/api";
import release from "../lib/release-notes.json";
import {Button,Modal} from "./ui";

export const releaseNotesSeenKey="spudzware-release-notes-seen";

export function ReleaseNotes({version,notes}:{version:string;notes?:string}){
  return <section className="release-highlights"><h3>What’s new in version {version}</h3><p className="release-notes">{notes?.trim()||"No release notes were published for this version."}</p></section>;
}

export function ReleaseHighlights({version}:{version?:string}){
  const [seen,setSeen]=useState(()=>readPreference(releaseNotesSeenKey));
  if(!native()||version!==release.version||seen===version)return null;
  function dismiss(){
    setSeen(version!);
    // This stores only a public release version; it never stores account data.
    try{localStorage.setItem(releaseNotesSeenKey,version!);}catch{/* Dismiss for this session even if preference storage is unavailable. */}
  }
  return <Modal title={`What’s new in version ${version}`} kicker="SPUDZWARE LAUNCHER" onClose={dismiss} footer={<Button variant="primary" onClick={dismiss}>Continue</Button>}><p className="subtle">Your launcher is ready. Here’s what changed in this version.</p><p className="release-notes">{release.notes}</p></Modal>;
}
