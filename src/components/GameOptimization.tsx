import { useEffect, useRef, useState } from "react";
import { Gauge } from "lucide-react";
import { api, errorMessage } from "../lib/api";
import { useApp } from "../lib/context";
import type { Settings } from "../lib/types";
import { Button, Note, Toggle } from "./ui";
interface MemoryPlan {
  enabled: boolean; automatic_memory: boolean; configured_limit_mb: number;
  initial_heap_mb: number; maximum_heap_mb: number; recommendation_mb: number;
  available_system_mb: number | null; graphics_preserved: boolean; detail: string; warnings: string[];
}
export function GameOptimization({ draft, patch }: { draft: Settings; patch: (value: Partial<Settings>) => void }) {
  const app = useApp();
  const [preview, setPreview] = useState<MemoryPlan | null>(null), [busy,setBusy] = useState(false), [error,setError] = useState("");
  const request = useRef(0);
  const enabled = draft.experimental_game_optimization ?? false;
  const automatic = draft.automatic_game_memory ?? false;
  useEffect(() => {
    request.current++;setPreview(null);setError("");setBusy(false);
    return () => { request.current++; };
  }, [app.selected?.id,enabled,automatic,app.selected?.ram_mb]);
  async function inspect() {
    if (!app.selected) return;
    const current = ++request.current;
    setBusy(true);setError("");
    try {
      const value = await api<MemoryPlan>("game_performance_preview",{id:app.selected.id,enabled,automatic_memory:automatic});
      if (current === request.current) setPreview(value);
    }
    catch (e) { if (current === request.current) setError(errorMessage(e)); }
    finally { if (current === request.current) setBusy(false); }
  }
  return <section className="game-optimization" aria-label="Experimental game optimization">
    <div className="game-optimization-heading"><Gauge size={21}/><h3>Experimental game optimization</h3><span>EXPERIMENTAL</span></div>
    <Toggle label="Enable experimental game optimization"
      description="Reduce launcher background work while you play and let Java start with a smaller heap. Your graphics, shaders, mods and saved RAM limit stay as selected."
      value={enabled} onChange={value=>patch({experimental_game_optimization:value})}/>
    {enabled&&<>
      <Toggle label="Automatic memory target"
        description="Optional. Use a starting RAM target based on Java and enabled mods, within your saved limit. Large modpacks may need more memory."
        value={automatic} onChange={value=>patch({automatic_game_memory:value})}/>
      <Note>Save settings to enable this mode. Memory changes apply on the next Minecraft launch. Turn it off to restore normal launch behavior; existing game files and graphics options are preserved.</Note>
    </>}
    <Button disabled={!app.selected} busy={busy} onClick={()=>void inspect()}>Preview memory for {app.selected?.name??"selected instance"}</Button>
    {error&&<Note warning>{error}</Note>}
    {preview&&<div className="game-memory-preview" role="status">
      <dl><div><dt>Initial Java heap</dt><dd>{preview.initial_heap_mb.toLocaleString()} MB</dd></div><div><dt>Maximum Java heap</dt><dd>{preview.maximum_heap_mb.toLocaleString()} MB</dd></div></dl>
      <p>{preview.detail}</p><small>This is the Java heap budget, not total game memory or an FPS measurement.</small>
      {preview.warnings.map(message=><Note key={message} warning>{message}</Note>)}
    </div>}
  </section>;
}
