import { useEffect, useState } from "react";
import { ArrowUpRight, FolderOpen, Map, Play, RefreshCw, Search } from "lucide-react";
import { api, bytes, errorMessage, formatDate, imagePath, native, relative } from "../lib/api";
import { useApp } from "../lib/context";
import { collectionGroups, desktopPreferences, worldKey } from "../lib/desktop-library";
import type { OperationTask, SavedWorld, WorldSize } from "../lib/types";
import { Button, Empty, Loading, Note, PageHeader } from "../components/ui";

export function WorldThumbnail({ world }: { world: SavedWorld }) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [world.thumbnail]);
  return world.thumbnail && !failed ? <img src={imagePath(world.thumbnail)} alt="" loading="lazy" onError={() => setFailed(true)}/> : <Map size={36}/>;
}
export function Worlds() {
  const app = useApp(), config = desktopPreferences(app.data);
  const [worlds, setWorlds] = useState<SavedWorld[]>([]), [warnings, setWarnings] = useState<string[]>([]), [error, setError] = useState("");
  const [loading, setLoading] = useState(native()), [revision, setRevision] = useState(0), [sizes, setSizes] = useState<Record<string, WorldSize>>({});
  const [query, setQuery] = useState(""), [instance, setInstance] = useState("all"), [group, setGroup] = useState("all"), [sort, setSort] = useState("recent"), [page, setPage] = useState(0);
  const collectionKey = app.data?.instances.map(i => `${i.id}:${i.minecraft}`).join("|") ?? "";
  const runningKey = app.data?.running.join("|") ?? "";
  const gameActive = !!app.data?.running.length || app.jobs.some(j => j.label.startsWith("Launching "));
  useEffect(() => {
    if (!native()) { setLoading(false); return; }
    let active = true; setLoading(true); setError(""); setSizes({});
    api<{ worlds: SavedWorld[]; warnings: string[] }>("desktop_worlds").then(value => { if (active) { setWorlds(value.worlds); setWarnings(value.warnings); } }).catch(e => { if (active) setError(errorMessage(e)); }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [revision, collectionKey, runningKey]);
  useEffect(() => setPage(0), [query, instance, group, sort]);
  const items = worlds.filter(w => (instance === "all" || w.instance_id === instance) && (group === "all" || (config.instances[w.instance_id]?.group ?? "").toLocaleLowerCase() === group.slice(6).toLocaleLowerCase()) && [w.name, w.folder, w.instance_name, w.minecraft, ...(config.instances[w.instance_id]?.tags ?? [])].join(" ").toLocaleLowerCase().includes(query.toLocaleLowerCase())).sort((a, b) => sort === "name" ? a.name.localeCompare(b.name) : (b.last_played ?? b.modified) - (a.last_played ?? a.modified));
  const currentPage = Math.min(page, Math.max(0, Math.ceil(items.length / 24) - 1));
  const visible = items.slice(currentPage * 24, currentPage * 24 + 24);
  const sizeTargets = JSON.stringify(visible.map(w => [w.instance_id, w.folder]));
  useEffect(() => {
    if (loading || !native() || gameActive) return;
    const targets = (JSON.parse(sizeTargets) as [string, string][]).filter(([id, folder]) => !sizes[worldKey({ instance_id: id, folder })]);
    if (!targets.length) return;
    let active = true, finished = false;
    const scan = crypto.randomUUID();
    api<WorldSize[]>("desktop_world_sizes", { id: scan, targets }).then(rows => { if (active) setSizes(old => ({ ...old, ...Object.fromEntries(rows.map(row => [worldKey(row), row])) })); }).catch(e => { if (active) setSizes(old => ({ ...old, ...Object.fromEntries(targets.map(([id, folder]) => [worldKey({ instance_id: id, folder }), { instance_id: id, folder, size: null, error: errorMessage(e) }])) })); }).finally(() => { finished = true; });
    return () => {
      active = false;
      if (!finished) void api<OperationTask[]>("operation_tasks").then(tasks => Promise.all(tasks.filter(t => t.action === "desktop_world_sizes" && t.instance_id === scan && t.status === "running").map(t => api("cancel_task", { id: t.id })))).catch(() => {});
    };
  }, [sizeTargets, loading, revision, gameActive]);
  return <>
    <PageHeader kicker="WORLD LIBRARY" title="Your worlds. All together." description="Find a save, see its instance, and pick up where you left off."><Button disabled={loading} onClick={() => setRevision(v => v + 1)}><RefreshCw size={16}/>Refresh worlds</Button></PageHeader>
    <div className="toolbar world-toolbar"><div className="search-field"><Search size={17}/><input aria-label="Search worlds" placeholder="Find a world, instance or tag…" value={query} onChange={e => setQuery(e.target.value)}/></div><select aria-label="World instance" value={instance} onChange={e => setInstance(e.target.value)}><option value="all">All instances</option>{app.data?.instances.map(i => <option key={i.id} value={i.id}>{i.name} · {i.minecraft}</option>)}</select><select aria-label="World group" value={group} onChange={e => setGroup(e.target.value)}><option value="all">All groups</option><option value="group:">Ungrouped</option>{collectionGroups(app.data).map(g => <option key={g} value={`group:${g}`}>{g}</option>)}</select><select aria-label="Sort worlds" value={sort} onChange={e => setSort(e.target.value)}><option value="recent">Last played</option><option value="name">World name</option></select></div>
    {error && <Note warning>{error}</Note>}{warnings.length > 0 && <details className="world-warnings"><summary>{warnings.length} instance folders could not be fully read</summary>{warnings.slice(0, 20).map((warning, n) => <p key={n}>{warning}</p>)}</details>}
    {loading ? <Loading label="Finding saved worlds…"/> : items.length ? <><p className="collection-count">{items.length} world{items.length === 1 ? "" : "s"} · {gameActive ? "Size checks pause while Minecraft starts or runs." : "Sizes load in the background."}</p><div className="world-grid">{visible.map(world => {
      const i = app.data?.instances.find(i => i.id === world.instance_id), running = app.data?.running.includes(world.instance_id), size = sizes[worldKey(world)];
      return <article className="world-card" key={worldKey(world)}><div className="world-card-image"><WorldThumbnail world={world}/><span className="badge">{world.mode}</span></div><div className="world-card-body"><h2 title={world.name}>{world.name}</h2><button className="world-instance-link" onClick={() => app.navigate("instance", world.instance_id, "worlds")}>{world.instance_name}<ArrowUpRight size={13}/></button><p className="metadata">{world.minecraft} · {world.loader}</p><dl className="world-facts"><div><dt>Last played</dt><dd title={world.last_played ? formatDate(world.last_played) : undefined}>{world.last_played ? relative(world.last_played) : "Not recorded"}</dd></div><div><dt>Size</dt><dd title={size?.error ?? undefined}>{size?.size != null ? bytes(size.size) : gameActive ? "Paused" : size?.error ? "Unavailable" : "Measuring…"}</dd></div></dl>{world.warning && <p className="world-warning">{world.warning}</p>}{!world.quick_play && !world.warning && <p className="world-warning">Choose this world from Singleplayer after Minecraft opens.</p>}<div className="world-card-actions"><Button variant="primary" disabled={!i || i.status !== "ready" || running || app.jobs.some(j => j.label.startsWith("Launching "))} onClick={() => i && void app.play(i, false, undefined, world.quick_play ? world.folder : undefined)}><Play size={15}/>{running ? "Minecraft running" : world.quick_play ? "Play world" : "Open Minecraft"}</Button><Button aria-label={`Open folder for ${world.name}`} title="Open world folder" onClick={() => void app.run("Opening world folder", () => api("desktop_world_open", { id: world.instance_id, folder: world.folder }))}><FolderOpen size={16}/></Button></div></div></article>;
    })}</div>{items.length > 24 && <div className="world-pagination"><Button disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}>Previous</Button><span>Page {currentPage + 1} of {Math.ceil(items.length / 24)}</span><Button disabled={(currentPage + 1) * 24 >= items.length} onClick={() => setPage(currentPage + 1)}>Next</Button></div>}</> : <Empty icon={<Map size={34}/>} title={query || instance !== "all" || group !== "all" ? "No matching worlds" : "Your next adventure starts in Minecraft"} detail={query || instance !== "all" || group !== "all" ? "Try another search, group or instance." : "Worlds saved in your SPUDZWARE instances appear here. Your existing save folders stay where they are."} action={<Button onClick={() => app.navigate("home")}>Go to Home</Button>}/>}
  </>;
}
