import { useState } from "react";
import { Check, ImagePlus, SlidersHorizontal } from "lucide-react";
import { api, imagePath, pick } from "../lib/api";
import { useApp } from "../lib/context";
import { desktopPreferences } from "../lib/desktop-library";
import type { DesktopSnapshot, HomePreferences } from "../lib/types";
import { builtinArtwork } from "../lib/builtin-artwork";
import { Button, Field, Modal, Note, Toggle } from "./ui";

export function HomeCustomizeButton() {
  const app = useApp();
  const [open, setOpen] = useState(false), [busy, setBusy] = useState(false);
  const [draft, setDraft] = useState<HomePreferences>(desktopPreferences(app.data).home);
  const [preview, setPreview] = useState<string | null>(null);
  function show() { setDraft({ ...desktopPreferences(app.data).home }); setPreview(app.data?.desktop?.background_path ?? null); setOpen(true); }
  async function upload() {
    setBusy(true);
    try {
      const path = await pick("image"); if (!path) return;
      const result = await app.run("Importing Home background", () => api<DesktopSnapshot>("desktop_home_background", { path }));
      if (result) { setPreview(result.background_path); setDraft(old => ({ ...old, background: "custom", custom_background: result.preferences.home.custom_background })); }
    } catch (e) { app.notify(String(e), "error"); } finally { setBusy(false); }
  }
  async function save() {
    setBusy(true);
    const result = await app.run("Saving Home appearance", () => api("desktop_home_save", { background: draft.background, compact: draft.compact, pinned: draft.pinned.filter(id => app.data?.instances.some(i => i.id === id)) }), "Home updated");
    setBusy(false); if (result !== null) setOpen(false);
  }
  const error = app.data?.desktop?.error;
  return <>
    <Button onClick={show}><SlidersHorizontal size={16}/>Customise Home</Button>
    {open && <Modal wide title="Make Home yours" kicker="APPEARANCE" busy={busy} onClose={() => setOpen(false)} footer={<><Button disabled={busy} onClick={() => setOpen(false)}>Cancel</Button><Button variant="primary" disabled={!!error} busy={busy} onClick={() => void save()}>Save Home</Button></>}>
      {error && <Note warning>{error}</Note>}
      <Field label="Background"><div className="home-background-choices" role="group" aria-label="Home backgrounds">
        {[{ mode: "instance", label: "Selected instance" }, { mode: "default", label: "Classic landscape" }, ...builtinArtwork.filter(a => ["meadow", "twilight", "mesa", "frost"].includes(a.id)).map(a => ({ mode: `builtin:${a.id}`, label: a.label, image: a.image })), ...(draft.custom_background ? [{ mode: "custom", label: "Your image", image: preview ? imagePath(preview) : undefined }] : [])].map(choice => <button type="button" className={draft.background === choice.mode ? "chosen" : ""} key={choice.mode} aria-pressed={draft.background === choice.mode} onClick={() => setDraft({ ...draft, background: choice.mode })}>{"image" in choice && choice.image ? <img src={choice.image} alt=""/> : <div className="home-choice-placeholder"><ImagePlus size={28}/></div>}<span>{choice.label}{draft.background === choice.mode && <Check size={15}/>}</span></button>)}
      </div></Field>
      <Button disabled={busy || !!error} onClick={() => void upload()}><ImagePlus size={16}/>Upload background</Button><p className="muted">PNG, JPEG or WEBP, up to 8 MB. Your image is copied into the launcher.</p>
      <Toggle label="Compact Home" description="Smaller panels and spacing, with the same Play controls." value={draft.compact} onChange={compact => setDraft({ ...draft, compact })}/>
      <Field label="Pinned instances" hint="Choose up to 24. Existing favourite instances also appear on Home."><div className="home-pin-choices">{app.data?.instances.length ? app.data.instances.map(i => <label key={i.id}><input type="checkbox" checked={draft.pinned.includes(i.id)} disabled={!draft.pinned.includes(i.id) && draft.pinned.length >= 24} onChange={e => setDraft({ ...draft, pinned: e.target.checked ? [...draft.pinned, i.id] : draft.pinned.filter(id => id !== i.id) })}/><span>{i.name}<small>{i.minecraft} · {i.loader}</small></span></label>) : <p>Create an instance to pin it here.</p>}</div></Field>
      <Button disabled={busy} onClick={() => setDraft({ background: "instance", compact: false, pinned: [], custom_background: draft.custom_background })}>Reset Home layout</Button>
    </Modal>}
  </>;
}
