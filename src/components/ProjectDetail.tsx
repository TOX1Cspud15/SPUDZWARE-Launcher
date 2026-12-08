import { useEffect, useRef, useState } from "react";
import { ArrowUpRight, Check, Download, Package, ShieldCheck } from "lucide-react";
import { api, bytes, compact } from "../lib/api";
import { useApp } from "../lib/context";
import type {
  ModPlan,
  Instance,
  ModVersion,
  PackPreview,
  Project,
  SearchHit,
} from "../lib/types";
import { Button, Field, Loading, Modal, Note } from "./ui";
import { ModReview } from "./ModReview";
import { installedProject, projectInstances } from "../lib/project-install";
import { packReleases, recommendedPack } from "../lib/pack-install";
export function ProjectDetail({
  hit,
  onClose,
  initialTargetId,
  onInstalled,
}: {
  hit: SearchHit;
  onClose: () => void;
  initialTargetId?: string;
  onInstalled?: (instance: Instance) => void;
}) {
  const app = useApp();
  const [project, setProject] = useState<Project | null>(null),
    [versions, setVersions] = useState<ModVersion[]>([]),
    [version, setVersion] = useState(""),
    [target, setTarget] = useState(initialTargetId ?? ""),
    [tab, setTab] = useState("about"),
    [error, setError] = useState(""),
    [loading, setLoading] = useState(true),
    [busy, setBusy] = useState(false),
    [plan, setPlan] = useState<ModPlan | null>(null),
    [choosingTarget, setChoosingTarget] = useState(false),
    [receipt, setReceipt] = useState<Instance | null>(null);
  const preparing = useRef(false);
  const instances = (app.data?.instances ?? []).map(instance => receipt?.id === instance.id ? receipt : instance);
  const instance = instances.find((i) => i.id === target);
  const pack = hit.project_type === "modpack";
  const installed = !pack && instance ? installedProject(instance,hit.project_id) : undefined;
  const installedInto = pack ? [] : projectInstances(instances,hit.project_id);
  useEffect(() => { setReceipt(null); }, [app.data?.instances]);
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    setVersions([]);setVersion("");
    Promise.all([
      api<Project>("project", { id: hit.project_id }),
      api<ModVersion[]>("project_versions", {
        id: hit.project_id,
        minecraft: !pack ? instance?.minecraft : undefined,
        loader:
          !pack && hit.project_type === "mod" ? instance?.loader : undefined,
      }),
    ])
      .then(([p, v]) => {
        if (active) {
          setProject(p);
          const releases = pack ? packReleases(v) : v;
          setVersions(releases);
          setVersion(
            (pack ? recommendedPack(releases) : v.find((x) => x.version_type === "release") ?? v[0])?.id ?? "",
          );
        }
      })
      .catch((e) => active && setError(String(e)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [hit.project_id, target, instance?.minecraft, instance?.loader, pack, hit.project_type]);
  const chosen = versions.find((v) => v.id === version);
  const alreadyInstalled = !!installed && (!chosen || installed.version_id === chosen.id || installed.provider_version_id === chosen.id);
  function changeTarget(id: string) {
    if (target === id) return;
    setTarget(id);setVersions([]);setVersion("");setLoading(true);setError("");
  }
  async function install() {
    if (!pack && !instance) {
      setChoosingTarget(true);
      return;
    }
    if (!chosen || loading || preparing.current || alreadyInstalled) return;
    preparing.current = true;setBusy(true);
    try {
    if (pack) {
      const result = await app.run("Preparing modpack", () =>
        api<{ path: string; preview: PackPreview }>("pack_download", {
          project_id: hit.project_id,
          version_id: chosen!.id,
        }),
      );
      if (result) {
        onClose();
        void app.importPack(result.path, undefined, result.preview);
      }
    } else {
      const p = await app.run("Checking dependencies", () =>
        api<ModPlan>("mod_plan", {
          id: target,
          project_id: hit.project_id,
          version_id: chosen!.id,
        }),
      );
      if (p) { setChoosingTarget(false);setPlan(p); }
    }
    } finally { preparing.current = false;setBusy(false); }
  }
  if (plan)
    return (
      <ModReview
        plan={plan}
        onClose={() => setPlan(null)}
        onInstalled={value => {
          setReceipt(value);setPlan(null);setChoosingTarget(false);
          onInstalled?.(value);
        }}
      />
    );
  if (choosingTarget) return (
    <Modal title="Choose an instance" kicker={hit.title} onClose={() => setChoosingTarget(false)} busy={busy}
      footer={<>
        <Button disabled={busy} onClick={() => setChoosingTarget(false)}>Cancel</Button>
        <Button variant="primary" busy={busy} disabled={!instance || loading || !!error || !chosen || alreadyInstalled} onClick={() => void install()}>
          {alreadyInstalled ? <><Check size={16}/>Installed</> : installed ? "Review version change" : "Review installation"}
        </Button>
      </>}>
      <p>Where would you like to install {hit.title}? Compatible releases and dependencies will be checked for this instance.</p>
      <Field label="Install into instance"><select value={target} disabled={busy} onChange={event => changeTarget(event.target.value)}>
        <option value="">Choose an instance</option>
        {instances.filter(i => i.status === "ready").map(i => <option key={i.id} value={i.id}>{i.name} · {i.minecraft} / {i.loader}</option>)}
      </select></Field>
      {!instances.some(i => i.status === "ready") && <Note>Create and install an instance before adding content.<div className="button-row"><Button onClick={() => {onClose();app.create();}}>Create instance</Button></div></Note>}
      {instance && (loading ? <Loading label="Finding compatible releases…"/> : error ? <Note warning>{error}</Note> : alreadyInstalled ? <Note>Installed in {instance.name}{installed?.enabled ? "." : " (currently disabled)."}</Note> : !chosen ? <Note warning>No compatible release is available for Minecraft {instance.minecraft} / {instance.loader}. Choose another instance.</Note> : <>
        {installed && <Note>Currently installed: {installed.version}. Review the selected release before changing it.</Note>}
        <Field label="Compatible release"><select value={version} disabled={busy} onChange={event => setVersion(event.target.value)}>{versions.map(v => <option key={v.id} value={v.id}>{v.version_number} · {v.version_type}</option>)}</select></Field>
      </>)}
    </Modal>
  );
  return (
    <Modal
      title={project?.title ?? hit.title}
      kicker={
        pack
          ? "MODRINTH MODPACK"
          : hit.project_type === "shader"
            ? "SHADER PACK"
            : hit.project_type === "resourcepack"
              ? "RESOURCE PACK"
              : "MODRINTH PROJECT"
      }
      onClose={onClose}
      wide
      busy={busy}
      footer={
        <>
          <Button
            onClick={() =>
              void app.run("Opening project page", () =>
                api("open_url", {
                  url: `https://modrinth.com/${hit.project_type}/${hit.slug}`,
                }),
              )
            }
          >
            <ArrowUpRight size={16} />
            Project website
          </Button>
          <Button
            variant="primary"
            busy={busy}
            disabled={loading || !!error || !chosen || alreadyInstalled}
            onClick={() => void install()}
          >
            {alreadyInstalled ? <Check size={16}/> : <Download size={16} />}
            {alreadyInstalled ? "Installed" : pack ? "Install modpack" : !instance ? installedInto.length ? "Install to another instance…" : "Install…" : installed ? "Review version change" : "Review installation"}
          </Button>
          {installed && <Button variant="primary" onClick={onClose}>Done</Button>}
        </>
      }
    >
      {loading ? (
        <Loading label="Loading project and compatible releases…" />
      ) : error ? (
        <Note warning>{error}</Note>
      ) : (
        project && (
          <>
            <div className="project-profile">
              <div className="project-icon">
                {project.icon_url ? (
                  <img src={project.icon_url} alt="" />
                ) : (
                  <Package size={33} />
                )}
              </div>
              <div>
                <p>{project.description}</p>
                <div className="project-stats">
                  <span>
                    <Download size={14} />
                    {compact(project.downloads)} downloads
                  </span>
                  <span>{project.license?.name ?? "See project license"}</span>
                  <span>
                    Updated {new Date(project.updated).toLocaleDateString()}
                  </span>
                </div>
              </div>
            </div>
            {!pack && installedInto.length > 0 && <div className="project-install-success" role="status"><Check size={19}/><div><strong>Installed</strong><p>{instance && installed ? `Installed in ${instance.name}${installed.enabled ? "." : " (currently disabled)."}` : `Installed in ${installedInto.map(i => i.name).join(", ")}.`}</p></div></div>}
            <div className="project-install-options">
              {pack && <Note>A new instance is created for this pack. Its Minecraft version and loader are selected automatically from the pack, with the latest stable pack release selected below.</Note>}
              {!pack && (
                <Field label="Install into">
                  <select
                    aria-label="Install into"
                    disabled={busy}
                    value={target}
                    onChange={(e) => changeTarget(e.target.value)}
                  >
                    <option value="">Choose an instance</option>
                    {app.data?.instances
                      .filter((i) => i.status === "ready")
                      .map((i) => (
                        <option key={i.id} value={i.id}>
                          {i.name} · {i.minecraft} / {i.loader}
                        </option>
                      ))}
                  </select>
                </Field>
              )}
              <Field label={!pack && instance ? "Compatible release" : "Release"}>
                <select
                  aria-label={!pack && instance ? "Compatible release" : "Release"}
                  disabled={busy}
                  value={version}
                  onChange={(e) => setVersion(e.target.value)}
                >
                  {versions.length === 0 && (
                    <option>No compatible releases</option>
                  )}
                  {versions.map((v) => (
                    <option key={v.id} value={v.id}>
                      {v.version_number} · {v.version_type}
                      {pack
                        ? ` · ${v.game_versions.slice(0, 2).join(", ")} / ${v.loaders.join(", ")}`
                        : ""}
                    </option>
                  ))}
                </select>
              </Field>
            </div>
            {chosen && (
              <div className="compatible-strip">
                <ShieldCheck size={17} />
                <span>
                  {!pack && instance
                    ? `Filtered for Minecraft ${instance.minecraft} / ${instance.loader}`
                    : "Compatibility is verified before installation"}
                </span>
                <strong>
                  {bytes(
                    chosen.files.find((f) => f.primary)?.size ??
                      chosen.files[0]?.size ??
                      0,
                  )}
                </strong>
              </div>
            )}
            <div className="tabs">
              {["about", "gallery", "versions"].map((t) => (
                <button
                  className={tab === t ? "active" : ""}
                  key={t}
                  onClick={() => setTab(t)}
                >
                  {t}
                </button>
              ))}
            </div>
            {tab === "about" ? (
              <div className="project-description">
                {project.body || project.description}
              </div>
            ) : tab === "gallery" ? (
              project.gallery.length ? (
                <div className="project-gallery">
                  {project.gallery.map((g, n) => (
                    <figure key={n}>
                      <img
                        src={g.url}
                        alt={g.title ?? `Project image ${n + 1}`}
                      />
                      {g.title && <figcaption>{g.title}</figcaption>}
                    </figure>
                  ))}
                </div>
              ) : (
                <p className="subtle">This project has no gallery images.</p>
              )
            ) : (
              <div className="version-list">
                {versions.slice(0, 50).map((v) => (
                  <button
                    key={v.id}
                    className={version === v.id ? "selected" : ""}
                    onClick={() => setVersion(v.id)}
                  >
                    <strong>{v.name}</strong>
                    <span>{v.version_type}</span>
                    <small>
                      {new Date(v.date_published).toLocaleDateString()}
                    </small>
                  </button>
                ))}
              </div>
            )}
          </>
        )
      )}
    </Modal>
  );
}
