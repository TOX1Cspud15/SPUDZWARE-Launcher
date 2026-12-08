import { useEffect, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  ArrowUpRight,
  Compass,
  Check,
  Download,
  Package,
  Search,
} from "lucide-react";
import { api, compact, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { Instance, SearchHit, SearchResults } from "../lib/types";
import { projectInstances } from "../lib/project-install";
import { Button, Empty, Loading, Note, PageHeader } from "../components/ui";
import { ProjectDetail } from "../components/ProjectDetail";
export function Discover({ initialKind = "mod" }: { initialKind?: string }) {
  const app = useApp();
  const [kind, setKind] = useState(initialKind),
    [query, setQuery] = useState(""),
    [search, setSearch] = useState(""),
    [sort, setSort] = useState("downloads"),
    [offset, setOffset] = useState(0),
    [result, setResult] = useState<SearchResults | null>(null),
    [loading, setLoading] = useState(false),
    [error, setError] = useState(""),
    [detail, setDetail] = useState<SearchHit | null>(null),
    [filterId, setFilterId] = useState(""),
    [receipts, setReceipts] = useState<Record<string, Instance>>({}),
    [retry, setRetry] = useState(0);
  const instances = app.data?.instances ?? [];
  const filterInstance = instances.find(instance => instance.id === filterId);
  const visibleInstances = instances.map(instance => receipts[instance.id] ?? instance);
  useEffect(() => { setReceipts({}); }, [app.data?.instances]);
  useEffect(() => {
    if (filterId && app.data && !filterInstance) { setFilterId("");setOffset(0); }
  }, [filterId, filterInstance?.id, app.data]);
  useEffect(() => {
    setKind(initialKind);
    setOffset(0);
  }, [initialKind]);
  useEffect(() => {
    const timer = setTimeout(() => {
      setSearch(query);
      setOffset(0);
    }, 350);
    return () => clearTimeout(timer);
  }, [query]);
  useEffect(() => {
    if (!native()) return;
    let alive = true;
    setLoading(true);
    setError("");
    api<SearchResults>("search", {
      query: search,
      kind,
      sort,
      offset,
      minecraft: filterInstance?.minecraft,
      loader: filterInstance?.loader,
    })
      .then((r) => alive && setResult(r))
      .catch((e) => alive && setError(String(e)))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, [kind, search, sort, offset, filterInstance?.id, filterInstance?.minecraft, filterInstance?.loader, retry]);
  return (
    <>
      <PageHeader
        kicker="DISCOVER ON MODRINTH"
        title={
          kind === "modpack"
            ? "Your next obsession is out there."
            : "A little change. A whole new game."
        }
        description={
          kind === "modpack"
            ? "Find a complete Minecraft experience, then make it your own."
            : "Performance, possibilities, and everything in between. Find what makes Minecraft yours."
        }
      >
        <Button onClick={()=>void app.upload?.()}>Upload Mods/Modpacks</Button>
        <Button
          onClick={() =>
            void app.run("Opening Modrinth", () =>
              api("open_url", { url: "https://modrinth.com" }),
            )
          }
        >
          Visit Modrinth
          <ArrowUpRight size={16} />
        </Button>
      </PageHeader>
      <div className="discovery-feature">
        <span className="eyebrow">EXPLORE YOUR WAY</span>
        <h2>
          Less guesswork.
          <br />
          More good ideas.
        </h2>
        <p>
          Browse everything, or filter for an instance.
          <br />Choose where to install, then review compatible files.
        </p>
        <div className="discovery-art">
          <Package size={96} strokeWidth={0.8} />
          <Compass size={58} strokeWidth={1} />
        </div>
      </div>
      <div className="toolbar discover-toolbar">
        <div className="segment">
          {[
            ["mod", "Mods"],
            ["modpack", "Modpacks"],
            ["resourcepack", "Resources"],
            ["shader", "Shaders"],
          ].map(([value, label]) => (
            <button
              key={value}
              className={kind === value ? "active" : ""}
              onClick={() => {
                setKind(value);
                setOffset(0);
              }}
            >
              {label}
            </button>
          ))}
        </div>
        <select
          aria-label="Sort projects"
          value={sort}
          onChange={(e) => {
            setSort(e.target.value);
            setOffset(0);
          }}
        >
          <option value="downloads">Popular</option>
          <option value="relevance">Relevance</option>
          <option value="updated">Recently updated</option>
          <option value="newest">Newest</option>
          <option value="follows">Most followed</option>
        </select>
      </div>
      <div className="browse-search">
        <Search size={20} />
        <input
          aria-label="Search Modrinth projects"
          placeholder={`Search ${kind === "modpack" ? "modpacks" : kind === "shader" ? "shaders" : kind === "resourcepack" ? "resource packs" : "mods"}…`}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        <label className="browse-instance-filter">
          <span>Filter for instance</span>
          <select
            aria-label="Filter for instance"
            value={filterInstance?.id ?? ""}
            onChange={event => {
              setFilterId(event.target.value);
              setOffset(0);
            }}
          >
            <option value="">All versions · No filter</option>
            {instances.filter(instance => instance.status === "ready").map(instance => (
              <option key={instance.id} value={instance.id}>{instance.name} · {instance.minecraft} / {instance.loader}</option>
            ))}
          </select>
        </label>
      </div>
      {!native() ? (
        <Empty
          icon={<Compass size={32} />}
          title="Discover from the desktop launcher"
          detail="Browsing, compatibility checks, and verified downloads use the Rust service. Start the desktop application to connect to Modrinth."
        />
      ) : loading ? (
        <>
          <Loading label="Finding projects on Modrinth…" />
          <div className="project-grid">
            {Array.from({ length: 6 }, (_, n) => (
              <div key={n} className="project-skeleton skeleton" />
            ))}
          </div>
        </>
      ) : error ? (
        <div className="error-block">
          <Note warning>{error}</Note>
          <Button onClick={() => setRetry(retry + 1)}>Retry search</Button>
        </div>
      ) : result?.hits.length ? (
        <>
          <div className="browse-count">
            {compact(result.total_hits)} projects
            {filterInstance ? ` · Compatible with ${filterInstance.name}` : " · All versions and loaders"}
          </div>
          <div className="project-grid">
            {result.hits.map((hit) => {
              const installed = projectInstances(filterInstance ? visibleInstances.filter(i => i.id === filterInstance.id) : visibleInstances, hit.project_id);
              return (
              <button
                className="project-card"
                key={hit.project_id}
                onClick={() => setDetail(hit)}
              >
                <div className="project-card-head">
                  <div className="project-icon">
                    {hit.icon_url ? (
                      <img src={hit.icon_url} alt="" loading="lazy" />
                    ) : (
                      <Package size={25} />
                    )}
                  </div>
                  {installed.length ? <span className="project-installed-badge" title={`Installed in ${installed.map(i => i.name).join(", ")}`}><Check size={14}/>Installed</span> : <ArrowUpRight size={17} />}
                </div>
                <h3>{hit.title}</h3>
                <small>by {hit.author}</small>
                <p>{hit.description}</p>
                <div className="project-tags">
                  {hit.categories.slice(0, 3).map((c) => (
                    <span key={c}>{c}</span>
                  ))}
                </div>
                <div className="project-card-foot">
                  <span>
                    <Download size={13} />
                    {compact(hit.downloads)}
                  </span>
                  <strong>
                    View project
                    <ArrowRight size={14} />
                  </strong>
                </div>
              </button>
              );
            })}
          </div>
          <div className="pagination">
            <Button
              disabled={!offset}
              onClick={() => setOffset(Math.max(0, offset - 24))}
            >
              <ArrowLeft size={16} />
              Previous
            </Button>
            <span>
              {offset + 1}–{Math.min(offset + 24, result.total_hits)} of{" "}
              {compact(result.total_hits)}
            </span>
            <Button
              disabled={offset + 24 >= result.total_hits}
              onClick={() => setOffset(offset + 24)}
            >
              Next
              <ArrowRight size={16} />
            </Button>
          </div>
        </>
      ) : (
        <Empty
          title="No projects match that search"
          detail="Try a broader search or turn off the instance filter."
        />
      )}
      {detail && <ProjectDetail key={detail.project_id} hit={detail} initialTargetId={filterInstance?.id} onClose={() => setDetail(null)} onInstalled={instance => setReceipts(current => ({...current,[instance.id]:instance}))} />}
    </>
  );
}
