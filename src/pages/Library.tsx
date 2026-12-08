import { useState } from "react";
import { Box, Download, Plus, Search } from "lucide-react";
import { api } from "../lib/api";
import { useApp } from "../lib/context";
import { Button, Empty, PageHeader } from "../components/ui";
import { InstanceCard } from "../components/InstanceCard";
import { collectionGroups, collectionTags, desktopPreferences } from "../lib/desktop-library";
export function Library() {
  const app = useApp();
  const [query, setQuery] = useState(""),
    [filter, setFilter] = useState("all"),
    [group, setGroup] = useState("all"),
    [tag, setTag] = useState("all"),
    [sort, setSort] = useState("recent");
  const config = desktopPreferences(app.data);
  const items = (app.data?.instances ?? [])
    .filter(
      (i) =>
        [i.name, i.minecraft, i.loader, config.instances[i.id]?.group ?? "", ...(config.instances[i.id]?.tags ?? [])].join(" ").toLocaleLowerCase().includes(query.toLocaleLowerCase()) &&
        (group === "all" || (config.instances[i.id]?.group ?? "").toLocaleLowerCase() === group.slice(6).toLocaleLowerCase()) &&
        (tag === "all" || config.instances[i.id]?.tags.some(t => t.toLocaleLowerCase() === tag.slice(4).toLocaleLowerCase())) &&
        (filter === "all" ||
          (filter === "favorites" && i.favorite) ||
          (filter === "vr" && i.vr)),
    )
    .sort((a, b) =>
      sort === "name"
        ? a.name.localeCompare(b.name)
        : (b.last_played ?? b.created_at) - (a.last_played ?? a.created_at),
    );
  return (
    <>
      <PageHeader
        kicker="YOUR COLLECTION"
        title="Every adventure. Its own home."
        description="Your worlds, mods, and settings stay together in isolated instances."
      >
        <Button onClick={() => void app.importPack()}>
          <Download size={16} />
          Import modpack
        </Button>
        <Button variant="primary" onClick={app.create}>
          <Plus size={16} />
          Create instance
        </Button>
      </PageHeader>
      {app.data?.issues.filter(i=>i.kind!=="settings").map(issue=><div className="damaged-record" key={`${issue.kind}:${issue.id}`}><span className="eyebrow">RECOVERY</span><h3>{issue.title}</h3><p>{issue.detail}</p><div className="heading-actions"><Button onClick={()=>void app.run("Opening recovery folder",()=>api("recovery_record",{id:issue.id}))}>Open Folder</Button><Button onClick={()=>app.notify(issue.detail,"error")}>View Error</Button>{app.data?.instances.some(i=>i.id===issue.id)?<Button busy={app.jobs.some(j=>j.label==="Repairing instance")} onClick={()=>void app.run("Repairing instance",()=>api("repair_instance",{id:issue.id}),"Installation repaired")}>Repair</Button>:issue.kind==="instances"?<Button onClick={()=>void app.confirm("Recover this instance record?","A readable instance.json copy will be used. The damaged database row will be backed up first.").then(ok=>ok&&app.run("Recovering instance record",()=>api("recover_instance",{id:issue.id}),"Record recovered. Use Repair to verify the installation."))}>Recover Record</Button>:null}</div><details><summary>View Details</summary><p>{issue.path}</p><p>{issue.id}</p></details></div>)}
      <div className="toolbar">
        <div className="segment">
          {[
            ["all", "All instances"],
            ["favorites", "Favorites"],
            ["vr", "VR instances"],
          ].map(([value, label]) => (
            <button
              key={value}
              className={filter === value ? "active" : ""}
              onClick={() => setFilter(value)}
            >
              {label}
            </button>
          ))}
        </div>
        <div className="search-field">
          <Search size={17} />
          <input
            placeholder="Find an instance…"
            aria-label="Search instances"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
        <select
          aria-label="Sort instances"
          value={sort}
          onChange={(e) => setSort(e.target.value)}
        >
          <option value="recent">Recently played</option>
          <option value="name">Name</option>
        </select>
      </div>
      <div className="collection-filters"><label>Group<select aria-label="Filter instance group" value={group} onChange={e => setGroup(e.target.value)}><option value="all">All groups</option><option value="group:">Ungrouped</option>{collectionGroups(app.data).map(g => <option key={g} value={`group:${g}`}>{g}</option>)}</select></label><label>Tag<select aria-label="Filter instance tag" value={tag} onChange={e => setTag(e.target.value)}><option value="all">All tags</option>{collectionTags(app.data).map(t => <option key={t} value={`tag:${t}`}>{t}</option>)}</select></label><span>{items.length} instance{items.length === 1 ? "" : "s"}</span>{(group !== "all" || tag !== "all" || query || filter !== "all") && <Button variant="ghost" onClick={() => { setGroup("all"); setTag("all"); setQuery(""); setFilter("all"); }}>Clear filters</Button>}</div>
      {items.length ? (
        <div className="instance-grid library-grid">
          {items.map((i) => (
            <InstanceCard key={i.id} instance={i} />
          ))}
        </div>
      ) : (
        <Empty
          icon={<Box size={32} />}
          title={
            query || filter !== "all"
              ? "No matching instances"
              : "Your library is waiting"
          }
          detail={
            query || filter !== "all"
              ? "Try another search or filter."
              : "Create a Minecraft instance or bring in a Modrinth modpack. Each one gets a space of its own."
          }
          action={
            <Button variant="primary" onClick={app.create}>
              <Plus size={16} />
              Create your first instance
            </Button>
          }
        />
      )}
    </>
  );
}
