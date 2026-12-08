import { useEffect, useState } from "react";
import { ArrowUpRight, Play } from "lucide-react";
import { api, errorMessage, native, relative } from "../lib/api";
import { useApp } from "../lib/context";
import type { SavedWorld } from "../lib/types";
import { WorldThumbnail } from "../pages/Worlds";
import { Button } from "./ui";

export function ResumeWorld() {
  const app = useApp();
  const [world, setWorld] = useState<SavedWorld | null>(null), [loading, setLoading] = useState(native()), [error, setError] = useState("");
  const instancesKey = app.data?.instances.map(i => `${i.id}:${i.minecraft}`).join("|") ?? "";
  const runningKey = app.data?.running.join("|") ?? "";
  useEffect(() => {
    if (!native() || !instancesKey) { setWorld(null); setLoading(false); return; }
    let active = true; setLoading(true); setError("");
    api<SavedWorld | null>("desktop_recent_world").then(value => { if (active) setWorld(value); }).catch(e => { if (active) setError(errorMessage(e)); }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [instancesKey, runningKey]);
  const instance = app.data?.instances.find(i => i.id === world?.instance_id);
  const running = instance && app.data?.running.includes(instance.id);
  return <section className="resume-world" aria-label="Resume last world">
    <div className="resume-world-art">{world ? <WorldThumbnail world={world}/> : <Play size={28}/>}</div>
    <div className="resume-world-info"><span className="eyebrow">PICK UP WHERE YOU LEFT OFF</span><h2>{loading ? "Finding your last world…" : world?.name ?? "Your worlds, one click away"}</h2><p>{world ? `${world.instance_name} · ${world.minecraft} · ${relative(world.last_played)}` : error ? "Your recent world could not be read. Open Worlds to retry." : "Your most recently played save appears here."}</p>{world?.warning && <small>{world.warning}</small>}</div>
    <div className="resume-world-actions">{world && instance && <Button variant="primary" disabled={loading || running || instance.status !== "ready" || app.jobs.some(j => j.label.startsWith("Launching "))} onClick={() => void app.play(instance, false, undefined, world.quick_play ? world.folder : undefined)}><Play size={16}/>{running ? "Minecraft running" : world.quick_play ? "Resume world" : "Open Minecraft"}</Button>}<Button onClick={() => app.navigate("worlds")}>Browse worlds<ArrowUpRight size={15}/></Button></div>
  </section>;
}
