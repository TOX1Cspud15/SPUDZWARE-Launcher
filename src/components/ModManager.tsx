import {ContentImage} from "./ContentImage";
import { useEffect, useState, useRef } from "react";
import {
  ArrowUpRight,
  Check,
  Download,
  FolderOpen,
  Package,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
  Trash2,
} from "lucide-react";
import { api, pick } from "../lib/api";
import { useApp } from "../lib/context";
import type {
  Check as HealthCheck,
  Instance,
  InstalledMod,
  ModPlan,
} from "../lib/types";
import { Button, Checks, Empty, Loading, Modal, Note } from "./ui";
import { ModReview } from "./ModReview";
interface Update {
  project_id: string;
  name: string;
  from: string;
  to: string;
  version_id: string;
}
export function ModManager({ instance: i }: { instance: Instance }) {
  const app = useApp();
  const artworkRequests=useRef(new Set<string>());
  useEffect(()=>{const key=i.id+":"+i.mods.map(m=>m.filename+":"+JSON.stringify(m.hashes)).join("|");if(!i.mods.some(m=>!m.image_path)||artworkRequests.current.has(key))return;artworkRequests.current.add(key);void api("content_artwork_refresh",{id:i.id}).then(()=>app.reload()).catch(()=>{});},[i.id,i.mods]);
  const [query, setQuery] = useState(""),
    [kind, setKind] = useState("mod"),
    [checks, setChecks] = useState<HealthCheck[] | null>(null),
    [updates, setUpdates] = useState<Update[] | null>(null),
    [checking, setChecking] = useState(false),
    [plan, setPlan] = useState<ModPlan | null>(null),
    [selected, setSelected] = useState<string[]>([]);
  const mods = i.mods.filter(
    (m) =>
      (kind === "all" || m.kind === kind) &&
      (m.name.toLowerCase().includes(query.toLowerCase()) ||
        m.filename.toLowerCase().includes(query.toLowerCase())),
  );
  useEffect(() => {
    let active = true;
    api<HealthCheck[]>("mod_check", { id: i.id })
      .then((c) => active && setChecks(c))
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [i.id, JSON.stringify(i.mods)]);
  async function action(m: InstalledMod, value: string) {
    if (
      value === "remove" &&
      !(await app.confirm(
        `Remove ${m.name}?`,
        "A configuration snapshot is created before the file is removed.",
        true,
      ))
    )
      return;
    await app.run(
      `${value} ${m.name}`,
      () =>
        api("mod_action", {
          id: i.id,
          project_id: m.project_id,
          action: value,
        }),
      value === "remove"
        ? "File removed"
        : value === "enable"
          ? "File enabled"
          : "File disabled",
    );
  }
  async function bulk(value: string) {
    if (!selected.length) return;
    if (
      value === "remove" &&
      !(await app.confirm(
        `Remove ${selected.length} selected files?`,
        "A snapshot is created before each change. Close Minecraft first.",
        true,
      ))
    )
      return;
    await app.run(
      `${value} ${selected.length} files`,
      async () => {
        for (const project of selected) {
          await api("mod_action", {
            id: i.id,
            project_id: project,
            action: value,
          });
        }
        return true;
      },
      "Selected files updated",
    );
    setSelected([]);
  }
  async function importLocal() {
    try {
      const type =
        kind === "resourcepack"
          ? "resourcepack"
          : kind === "shader"
            ? "shader"
            : "mod";
      if(type==="mod"){await app.upload?.();return;}
      const path = await pick(type);
      if (path)
        await app.run(
          "Importing local file",
          () => api("import_file", { id: i.id, path, kind: type }),
          "File imported",
        );
    } catch (e) {
      app.notify(String(e), "error");
    }
  }
  async function checkUpdates() {
    setChecking(true);
    const result = await app.run("Checking compatible updates", () =>
      api<Update[]>("mod_updates", { id: i.id }),
    );
    setChecking(false);
    if (result) setUpdates(result);
  }
  return (
    <>
      <div className="section-heading">
        <div>
          <h2>Make this instance yours.</h2>
          <p>
            Verified releases, clear dependencies, and snapshots before changes.
          </p>
        </div>
        <div className="heading-actions">
          <Button busy={checking} onClick={() => void checkUpdates()}>
            <RefreshCw size={15} />
            Check updates
          </Button>
          <Button onClick={() => app.navigate("instance", i.id, "overview")}><ShieldCheck size={15}/>Restore snapshot</Button>
          <Button onClick={() => void importLocal()}>
            <Plus size={15} />
            Import file
          </Button>
          <Button
            variant="primary"
            onClick={() => {
              app.select(i.id);
              app.navigate("discover");
            }}
          >
            <Package size={16} />
            Discover mods
          </Button>
        </div>
      </div>
      <div className="toolbar">
        <div className="segment">
          {[
            ["mod", "Mods"],
            ["resourcepack", "Resources"],
            ["shader", "Shaders"],
            ["all", "All files"],
          ].map(([v, label]) => (
            <button
              className={kind === v ? "active" : ""}
              key={v}
              onClick={() => {
                setKind(v);
                setSelected([]);
              }}
            >
              {label}
            </button>
          ))}
        </div>
        <div className="search-field">
          <Search size={16} />
          <input
            aria-label="Search installed files"
            placeholder="Search installed files…"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
      </div>
      {checks?.some((c) => c.level === "error") && (
        <Checks items={checks.filter((c) => c.level === "error")} />
      )}
      <div className="mod-selection">
        <label>
          <input
            type="checkbox"
            checked={
              mods.length > 0 &&
              mods.every((m) => selected.includes(m.project_id))
            }
            onChange={(e) =>
              setSelected(e.target.checked ? mods.map((m) => m.project_id) : [])
            }
          />
          Select all
        </label>
        {selected.length > 0 && (
          <>
            <span>{selected.length} selected</span>
            <Button variant="ghost" onClick={() => void bulk("enable")}>
              Enable
            </Button>
            <Button variant="ghost" onClick={() => void bulk("disable")}>
              Disable
            </Button>
            <Button variant="danger" onClick={() => void bulk("remove")}>
              Remove
            </Button>
          </>
        )}
        <button
          className="text-button"
          onClick={() =>
            void app.run("Opening config folder", () =>
              api("open_folder", { id: i.id, folder: "config" }),
            )
          }
        >
          <FolderOpen size={14} />
          Configuration folder
        </button>
      </div>
      {mods.length ? (
        <div className="mod-table">
          {mods.map((m) => (
            <div key={m.project_id} className={!m.enabled ? "disabled" : ""}>
              <input
                type="checkbox"
                aria-label={`Select ${m.name}`}
                checked={selected.includes(m.project_id)}
                onChange={(e) =>
                  setSelected(
                    e.target.checked
                      ? [...selected, m.project_id]
                      : selected.filter((p) => p !== m.project_id),
                  )
                }
              />
              <span className="mod-file-icon">
                <ContentImage path={m.image_path} name={m.name}/>
              </span>
              <div className="mod-info">
                <strong>{m.name}</strong>
                <small title={m.filename}>
                  {m.version} · {m.filename}
                </small>
              </div>
              <button
                role="switch"
                aria-label={`Enable ${m.name}`}
                aria-checked={m.enabled}
                className={`toggle ${m.enabled ? "on" : ""}`}
                onClick={() => void action(m, m.enabled ? "disable" : "enable")}
              >
                <span />
              </button>
              {!m.project_id.startsWith("local-") &&
                !m.project_id.startsWith("pack-") && (
                  <button
                    className="icon-button"
                    title="Open project website"
                    onClick={() =>
                      void app.run("Opening mod page", () =>
                        api("open_url", {
                          url: `https://modrinth.com/${m.kind}/${m.provider_project_id??m.project_id}`,
                        }),
                      )
                    }
                  >
                    <ArrowUpRight size={17} />
                  </button>
                )}
              <button
                className="icon-button"
                aria-label={`Remove ${m.name}`}
                onClick={() => void action(m, "remove")}
              >
                <Trash2 size={16} />
              </button>
            </div>
          ))}
        </div>
      ) : (
        <Empty
          icon={<Package size={32} />}
          title="A clean slate, full of possibilities"
          detail="Explore compatible projects in Discover, or bring in a local file. Your other instances stay untouched."
          action={
            <Button
              variant="primary"
              onClick={() => {
                app.select(i.id);
                app.navigate("discover");
              }}
            >
              Find your first mod
              <ArrowUpRight size={16} />
            </Button>
          }
        />
      )}
      <Note>
        Disabling makes a file unavailable to Minecraft. Some enabled mods may
        require it; dependency checks run before launch. Local files have no
        provider update history.
      </Note>
      {updates && (
        <Modal
          title={
            updates.length
              ? `${updates.length} compatible update${updates.length === 1 ? "" : "s"} found`
              : "You’re up to date."
          }
          kicker="UPDATE PREVIEW"
          onClose={() => setUpdates(null)}
          footer={<Button onClick={() => setUpdates(null)}>Done</Button>}
        >
          {updates.length ? (
            <>
              <Note>
                Each update gets a dependency review before installation. Only
                releases newer than the installed provider release are
                suggested.
              </Note>
              <div className="update-list">
                {updates.map((u) => (
                  <div key={u.project_id}>
                    <span>
                      <strong>{u.name}</strong>
                      <small>
                        {u.from} → {u.to}
                      </small>
                    </span>
                    <Button
                      onClick={() =>
                        void app
                          .run("Reviewing update", () =>
                            api<ModPlan>("mod_plan", {
                              id: i.id,
                              project_id: u.project_id,
                              version_id: u.version_id,
                            }),
                          )
                          .then((p) => {
                            if (p) {
                              setUpdates(null);
                              setPlan(p);
                            }
                          })
                      }
                    >
                      Review
                      <ArrowUpRight size={15} />
                    </Button>
                  </div>
                ))}
              </div>
            </>
          ) : (
            <Empty
              icon={<ShieldCheck size={30} />}
              title="No newer compatible releases"
              detail="Your provider-managed files have no newer release for this Minecraft version and loader."
            />
          )}
        </Modal>
      )}
      {plan && <ModReview plan={plan} onClose={() => setPlan(null)} />}
    </>
  );
}
