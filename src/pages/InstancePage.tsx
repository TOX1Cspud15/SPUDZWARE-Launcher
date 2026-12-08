import {instanceArtwork} from "../components/ContentImage";
import {defaultArtwork} from "../lib/builtin-artwork";
import { useEffect, useState } from "react";
import {
  ArrowLeft,
  ArrowUpRight,
  Box,
  CheckCircle2,
  Clock,
  Copy,
  Download,
  FolderOpen,
  Headset,
  Layers,
  Play,
  RefreshCw,
  ShieldCheck,
  Star,
  Stethoscope,
} from "lucide-react";
import {
  api,
  bytes,
  duration,
  formatDate,
  imagePath,
  saveFile,
} from "../lib/api";
import { useApp } from "../lib/context";
import type { Backup, Check, Instance } from "../lib/types";
import {
  Button,
  Checks,
  Field,
  Empty,
  Loading,
  Modal,
  Note,
  Toggle,
} from "../components/ui";
import { ModManager } from "../components/ModManager";
import { FileManager } from "../components/FileManager";
import { LogViewer } from "../components/LogViewer";
import { PackInstall } from "../components/PackInstall";
import { InstanceSettings } from "../components/InstanceSettings";
const tabs = [
  ["overview", "Overview"],
  ["mods", "Mods"],
  ["worlds", "Worlds"],
  ["resourcepack", "Resource packs"],
  ["shader", "Shaders"],
  ["screenshots", "Screenshots"],
  ["settings", "Settings"],
  ["logs", "Logs"],
] as const;
export function InstancePage() {
  const app = useApp();
  const [sharedFile,setSharedFile]=useState("");
  const [exportOpen,setExportOpen]=useState(false),[exportMode,setExportMode]=useState("spw"),[redistribution,setRedistribution]=useState(false);

  const [duplicateOpen, setDuplicateOpen] = useState(false),
    [includeWorlds, setIncludeWorlds] = useState(false);
  const i = app.selected;
  const [tab, setTab] = useState("overview"),
    [checks, setChecks] = useState<Check[] | null>(null),
    [backups, setBackups] = useState<Backup[]>([]),
    [checking, setChecking] = useState(false);
  useEffect(() => {
    setTab(app.instanceSection ?? "overview");
    setChecks(null);
  }, [i?.id, app.instanceSection]);
  useEffect(() => {
    if (!i) return;
    let active = true;
    api<Backup[]>("backups", { id: i.id })
      .then((b) => active && setBackups(b))
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [i?.id, app.jobs.length]);
  if (!i)
    return (
      <Empty
        title="Choose an instance first"
        detail="Open your Library and pick the world you want to work on."
        action={
          <Button onClick={() => app.navigate("library")}>Open Library</Button>
        }
      />
    );
  const running = app.data?.running.includes(i.id);
  const background = instanceArtwork(i, app.data?.data_dir);
  async function troubleshoot() {
    setChecking(true);
    const result = await app.run("Checking instance health", () =>
      api<Check[]>("troubleshoot", { id: i!.id }),
    );
    setChecking(false);
    if (result) setChecks(result);
  }
  function duplicate() {
    setIncludeWorlds(false);
    setDuplicateOpen(true);
  }
  async function copyInstance() {
    setDuplicateOpen(false);
    const copy = await app.run(
      "Duplicating instance",
      () =>
        api<Instance>("duplicate_instance", {
          id: i!.id,
          worlds: includeWorlds,
        }),
      "Instance duplicated",
    );
    if (copy) app.navigate("instance", copy.id);
  }
  async function exportPack() {setExportMode("spw");setRedistribution(false);setExportOpen(true);}
  async function performExport(){const ext=exportMode==="spw"?"spw":exportMode==="mrpack"?"mrpack":"zip";const path=await saveFile(`${i!.name}.${ext}`,ext);if(!path)return;setExportOpen(false);const result=await app.run("Exporting modpack",()=>api<{excluded_private_files:string[];missing_files:string[];bundled_files:number}>("pack_export_options",{id:i!.id,path,include_files:(exportMode==="bundled"||exportMode==="spw")&&redistribution}),"Modpack exported");if(result)setSharedFile(path);if(result?.excluded_private_files.length)app.notify(`${result.excluded_private_files.length} private or unreadable configuration files were excluded.`,"info");if(result?.missing_files.length)app.notify(`This references-only ZIP lists ${result.missing_files.length} unavailable local files. It requires those files before it can be imported.`,"info");}
  async function restore(backup: Backup) {
    if (
      !(await app.confirm(
        `Restore ${backup.kind === "snapshot" ? "this configuration" : "these worlds"}?`,
        backup.kind === "snapshot"
          ? "Mods, configuration, resource packs, and shaders will be replaced with the snapshot. Worlds stay in place."
          : "World folders present in the backup will replace matching folders. Existing worlds are backed up first.",
      ))
    )
      return;
    await app.run(
      "Restoring backup",
      () => api("restore", { id: i!.id, name: backup.name }),
      "Backup restored",
    );
  }
  return (
    <>
      {sharedFile&&<Modal title="Your shared setup is ready" onClose={()=>setSharedFile("")} footer={<Button onClick={()=>setSharedFile("")}>Done</Button>}><p>Send this file to your friend:</p><pre>{sharedFile}</pre><p>They can open Library → Import modpack, select the file, review and install it, then sign in with their own Minecraft account.</p><Button onClick={()=>void navigator.clipboard.writeText(sharedFile).then(()=>app.notify("File path copied"))}>Copy file path</Button></Modal>}
      {exportOpen&&<Modal title="Share this setup with a friend" onClose={()=>setExportOpen(false)} footer={<><Button onClick={()=>setExportOpen(false)}>Cancel</Button><Button variant="primary" disabled={exportMode==="bundled"&&!redistribution} onClick={()=>void performExport()}>Export pack</Button></>}><Field label="Export format"><select value={exportMode} onChange={e=>{setExportMode(e.target.value);setRedistribution(false);}}><option value="spw">SPUDZWARE .spw · recommended for friends</option><option value="mrpack">Modrinth .mrpack · verified download references</option><option value="zip">ZIP · references and missing-file list</option><option value="bundled">ZIP · include permitted local files</option></select></Field><div className="review-list"><div><span>Minecraft</span><strong>{i.minecraft}</strong></div><div><span>Loader</span><strong>{i.loader} {i.loader_version}</strong></div><div><span>Managed content</span><strong>{i.mods.length} files</strong></div></div><ol className="share-steps"><li>Export the recommended .spw file.</li><li>Send that file to your friend.</li><li>On their PC, double-click the .spw file or open Library → Import modpack and select it.</li><li>Review the files, install, then sign in with their own Minecraft account.</li></ol><Note>Configuration and options are filtered for likely private information. Review them before sharing. Accounts, passwords and worlds are excluded. Local files may need separate permission and a bundled export. The .spw file shows the SPUDZWARE logo on Windows after this launcher update is installed.</Note>{(exportMode==="bundled"||exportMode==="spw")&&<label className="checkbox"><input type="checkbox" checked={redistribution} onChange={e=>setRedistribution(e.target.checked)}/> Include local files: I have permission to redistribute these mods, resource packs, and shaders.</label>}</Modal>}
      {duplicateOpen && (
        <Modal
          title="Give your next idea its own space."
          kicker="DUPLICATE INSTANCE"
          onClose={() => setDuplicateOpen(false)}
          footer={
            <>
              <Button onClick={() => setDuplicateOpen(false)}>Cancel</Button>
              <Button variant="primary" onClick={() => void copyInstance()}>
                Create copy
              </Button>
            </>
          }
        >
          <p>
            Copy mods, configuration, resource packs, shaders, and screenshots
            into a separate instance.
          </p>
          <Toggle
            label="Include worlds"
            description="Copy save files too. Your original worlds remain in their instance."
            value={includeWorlds}
            onChange={setIncludeWorlds}
          />
        </Modal>
      )}
      <button className="back-link" onClick={() => app.navigate("library")}>
        <ArrowLeft size={15} />
        Your library
      </button>
      <div
        className="instance-banner"
        style={{
          backgroundImage: `linear-gradient(90deg,rgba(12,12,18,.94),rgba(12,12,18,.35)),url("${background}"),url("${defaultArtwork}")`,
        }}
      >
        <div className="instance-banner-icon">
          {i.vr ? <Headset size={35} /> : <Box size={35} />}
        </div>
        <div className="instance-banner-copy">
          <span className="eyebrow">
            {i.vr ? "YOUR PCVR INSTANCE" : "YOUR MINECRAFT INSTANCE"}
          </span>
          <h1>{i.name}</h1>
          <div className="metadata">
            <span>Minecraft {i.minecraft}</span>
            <span className="loader-label">
              {i.loader} {i.loader_version}
            </span>
            <span>
              {i.mods.filter((m) => m.kind === "mod" && m.enabled).length} mods
            </span>
          </div>
        </div>
        <div className="instance-banner-actions">
          <Button
            variant="primary"
            className="play-button"
            disabled={running || i.status !== "ready"}
            onClick={() => void app.play(i)}
          >
            <Play size={18} fill="currentColor" />
            {running ? "RUNNING" : "PLAY"}
          </Button>
          {i.vr && (
            <Button
              disabled={running || i.status !== "ready"}
              onClick={() => void app.play(i, true)}
            >
              <Headset size={18} />
              Play VR
            </Button>
          )}
          <Button
            title="Open Minecraft folder"
            onClick={() =>
              void app.run("Opening instance folder", () =>
                api("open_folder", { id: i.id }),
              )
            }
          >
            <FolderOpen size={18} />
          </Button>
        </div>
      </div>
      <div className="tabs instance-tabs">
        {tabs.map(([value, label]) => (
          <button
            className={tab === value ? "active" : ""}
            key={value}
            onClick={() => setTab(value)}
          >
            {label}
          </button>
        ))}
      </div>
      {tab === "overview" ? (
        <>
          <div className="instance-stats">
            <div>
              <Layers size={21} />
              <span>
                <small>Memory</small>
                <strong>{(i.ram_mb / 1024).toFixed(1)} GB</strong>
              </span>
            </div>
            <div>
              <Box size={21} />
              <span>
                <small>Required runtime</small>
                <strong>Java {i.java_major}</strong>
              </span>
            </div>
            <div>
              <Clock size={21} />
              <span>
                <small>Playtime</small>
                <strong>
                  {i.playtime_seconds
                    ? duration(i.playtime_seconds)
                    : "Not played yet"}
                </strong>
              </span>
            </div>
            <div>
              <Play size={21} />
              <span>
                <small>Sessions</small>
                <strong>{i.sessions}</strong>
              </span>
            </div>
          </div>
          <PackInstall instance={i}/>
          {i.status !== "ready" && (
            <Note warning>
              {i.status === "installing"
                ? "Installation is running. Follow real file progress in Downloads."
                : "This instance is not ready. Use its installation controls to review or resume."}
            </Note>
          )}
          <div className="overview-columns">
            <div className="settings-panel">
              <span className="eyebrow">MAKE ROOM FOR POSSIBILITY</span>
              <h2>Build it. Try it. Keep what works.</h2>
              <p>
                This instance has its own worlds, mods, configuration, and
                screenshots. Snapshots preserve your setup before mod changes.
              </p>
              <div className="overview-actions">
                <Button onClick={() => setTab("mods")}>
                  <Layers size={16} />
                  Manage mods
                </Button>
                <Button busy={checking} onClick={() => void troubleshoot()}>
                  <Stethoscope size={16} />
                  System check
                </Button>
                <Button onClick={() => void duplicate()}>
                  <Copy size={16} />
                  Duplicate
                </Button>
                <Button onClick={() => void exportPack()}>
                  <Download size={16} />
                  Share setup
                </Button>
            <Button disabled={running} onClick={()=>void app.importPack(undefined,i.id)}>Update imported pack</Button>
                <Button
                  onClick={() =>
                    void app.run(
                      "Repairing installation",
                      () => api("instance_install", { id: i.id }),
                      "Minecraft files verified",
                    )
                  }
                >
                  <RefreshCw size={16} />
                  Repair
                </Button>
              </div>
              {checks && <Checks items={checks} />}
            </div>
            <div className="settings-panel backup-panel">
              <div>
                <ShieldCheck size={25} />
                <h3>A little peace of mind.</h3>
                <p>
                  World backups and configuration snapshots, kept with this
                  instance.
                </p>
              </div>
              <Button
                onClick={() =>
                  void app.run("Creating world backup", () =>
                    api("backup", { id: i.id }),
                  )
                }
              >
                Back up worlds
              </Button>
              <Button
                onClick={() =>
                  void app.run(
                    "Creating configuration snapshot",
                    () => api("snapshot", { id: i.id }),
                    "Snapshot saved",
                  )
                }
              >
                Save snapshot
              </Button>
            </div>
          </div>
          <div className="section-heading">
            <div>
              <h2>Recovery points</h2>
              <p>
                Configuration snapshots exclude worlds. World backups include
                save files.
              </p>
            </div>
            <Button
              onClick={() =>
                void app.run("Opening backups", () =>
                  api("open_folder", { folder: "backups" }),
                )
              }
            >
              <FolderOpen size={16} />
              Open backups
            </Button>
          </div>
          {backups.length ? (
            <div className="backup-list">
              {backups.map((b) => (
                <div key={b.name}>
                  <ShieldCheck size={21} />
                  <span>
                    <strong>{b.label}</strong>
                    <small>
                      {formatDate(b.created_at)} · {bytes(b.size)}
                    </small>
                  </span>
                  <span className="badge">
                    {b.kind === "snapshot" ? "Configuration" : "Worlds"}
                  </span>
                  <Button onClick={() => void restore(b)}>Restore</Button>
                </div>
              ))}
            </div>
          ) : (
            <div className="quiet-empty">
              <ShieldCheck size={21} />
              <span>
                No recovery points yet. Save a snapshot before experimenting.
              </span>
            </div>
          )}
        </>
      ) : tab === "mods" ? (
        <ModManager instance={i} />
      ) : tab === "logs" ? (
        <LogViewer instance={i} />
      ) : tab === "settings" ? (
        <InstanceSettings key={i.id} instance={i} />
      ) : (
        <FileManager
          instance={i}
          kind={tab as "worlds" | "screenshots" | "resourcepack" | "shader"}
        />
      )}
    </>
  );
}
