import { useState } from "react";
import { Tags } from "lucide-react";
import { api } from "../lib/api";
import { collectionGroups, desktopPreferences } from "../lib/desktop-library";
import { useApp } from "../lib/context";
import type { Instance } from "../lib/types";
import { Button, Field, Modal, Note } from "./ui";

export function OrganizeInstance({ instance }: { instance: Instance }) {
  const app = useApp();
  const [open, setOpen] = useState(false), [group, setGroup] = useState(""), [tags, setTags] = useState(""), [busy, setBusy] = useState(false);
  const error = app.data?.desktop?.error;
  function show() {
    const labels = desktopPreferences(app.data).instances[instance.id];
    setGroup(labels?.group ?? ""); setTags(labels?.tags.join(", ") ?? ""); setOpen(true);
  }
  async function save() {
    setBusy(true);
    const result = await app.run("Organizing instance", () => api("desktop_organize", { id: instance.id, group, tags: tags.split(",").map(s => s.trim()).filter(Boolean) }), "Instance organised");
    setBusy(false); if (result !== null) setOpen(false);
  }
  return <>
    <button className="organize-instance icon-button" aria-label={`Organize ${instance.name}`} title="Group and tags" onClick={show}><Tags size={16}/></button>
    {open && <Modal title={`Organize ${instance.name}`} kicker="YOUR COLLECTION" busy={busy} onClose={() => setOpen(false)} footer={<><Button disabled={busy} onClick={() => setOpen(false)}>Cancel</Button><Button variant="primary" disabled={!!error} busy={busy} onClick={() => void save()}>Save organisation</Button></>}>
      <p>Give this instance a group and tags. Its files and Minecraft settings stay together.</p>
      {error && <Note warning>{error}</Note>}
      <Field label="Group" hint="Choose an existing group or type a new one. Leave blank for Ungrouped."><input aria-label="Instance group" list="instance-group-suggestions" value={group} maxLength={32} onChange={e => setGroup(e.target.value)} placeholder="Survival, Creative, Modded…"/><datalist id="instance-group-suggestions">{[...new Set([...collectionGroups(app.data), "Survival", "Creative", "Modded"])].map(g => <option key={g} value={g}/>)}</datalist></Field>
      <Field label="Tags" hint="Separate tags with commas. Up to 12 tags, 24 characters each."><input aria-label="Instance tags" value={tags} maxLength={310} onChange={e => setTags(e.target.value)} placeholder="Friends, Building, Vanilla+…"/></Field>
    </Modal>}
  </>;
}
