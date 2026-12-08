import { configureBackgroundOptimization, startPanelPolling } from "./lib/background-work";
import { installNewModpack } from "./lib/pack-install";
import { installLocalMod } from "./lib/local-mod-import";
import {microsoftConnected} from "./lib/account-state";
import { taskEvent, taskSnapshot } from "./lib/task-state";
import {AccountAvatar} from "./components/AccountAvatar";
import { PackReview } from "./components/PackReview";
import { StartupUpdateNotice } from "./components/LauncherUpdates";
import { ModUploadReview,type ModUploadPreview } from "./components/ModUploadReview";
import { useCallback, useEffect, useRef, useState } from "react";
import { listen } from "@tauri-apps/api/event";
import { getCurrentWindow } from "@tauri-apps/api/window";
import {
  Bell,
  Box,
  Camera,
  CheckCircle2,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Command,
  Compass,
  Download,
  Globe2,
  Headset,
  Home as HomeIcon,
  Layers,
  LoaderCircle,
  Maximize2,
  Map,
  Menu,
  Minus,
  Package,
  Play,
  Plus,
  Search,
  Settings as SettingsIcon,
  Shirt,
  TriangleAlert,
  UserRound,
  X,
} from "lucide-react";
import { api, bytes, errorMessage, native, pick, readPreference, activeDownload } from "./lib/api";
import { AppContext } from "./lib/context";
import {
  defaultSettings,
  type Bootstrap,
  type Instance,
  type Job,
  type PackPreview,
  type Page,
} from "./lib/types";
import { Button, Empty, Field, Loading, Modal, Note } from "./components/ui";
import { ErrorBoundary, Recovery } from "./components/Recovery";
import { LauncherLogs } from "./components/LauncherLogs";
import { CreateWizard } from "./components/CreateWizard";
import { SignIn } from "./components/SignIn";
import { Home } from "./pages/Home";
import { Library } from "./pages/Library";
import { Worlds } from "./pages/Worlds";
import { Discover } from "./pages/Discover";
import { InstancePage } from "./pages/InstancePage";
import { VR } from "./pages/VR";
import { Skins } from "./pages/Skins";
import { Servers } from "./pages/Servers";
import { Downloads, groupedOperations } from "./pages/Downloads";
import { Screenshots } from "./pages/Screenshots";
import { Settings } from "./pages/Settings";
import { LocalHosting } from "./components/LocalHosting";
import { PageHeader } from "./components/ui";
import { LaunchPreparation } from "./components/LaunchPreparation";
import logo from "./assets/branding/spudzware-logo.svg";

const navigation = [
  { page: "home", label: "Home", icon: HomeIcon },
  { page: "library", label: "Instances", icon: Box },
  { page: "worlds", label: "Worlds", icon: Map },
  { page: "discover", label: "Discover", icon: Compass },
  { page: "mods", label: "Mods", icon: Layers },
  { page: "modpacks", label: "Modpacks", icon: Package },
  { page: "vr", label: "VR", icon: Headset },
  { page: "servers", label: "Servers", icon: Globe2 },
  { page: "hosting", label: "Local Hosting", icon: Layers },
  { page: "downloads", label: "Downloads", icon: Download },
  { page: "screenshots", label: "Screenshots", icon: Camera },
  { page: "account", label: "Account", icon: UserRound },
  { page: "skins", label: "Skins", icon: Shirt },
  { page: "settings", label: "Settings", icon: SettingsIcon },
] as const;
interface Toast {
  id: string;
  message: string;
  kind: "success" | "error" | "info";
  target?:Page;
}
interface Confirmation {
  title: string;
  message: string;
  destructive: boolean;
  resolve: (yes: boolean) => void;
}
export function App() {
  const [launchTarget, setLaunchTarget] = useState<{id:string; name:string; failed:boolean; started?:boolean; excludedTaskIds:string[]} | null>(null);
  const [data, setData] = useState<Bootstrap | null>(null),
    [booting, setBooting] = useState(native()),
    [bootError, setBootError] = useState(""),
    [offline, setOffline] = useState(!navigator.onLine),
    [serviceWarning, setServiceWarning] = useState(""),
    [closeBlocked, setCloseBlocked] = useState(false),
    [closeWaiting, setCloseWaiting] = useState(false),
    [launcherLogs, setLauncherLogs] = useState(false),
    [page, setPage] = useState<Page>("home"),
    [settingsCategory, setSettingsCategory] = useState("General"),
    [selectedId, setSelectedId] = useState(""),
    [collapsed, setCollapsed] = useState(
      readPreference("spudzware-sidebar") === "collapsed",
    ),
    [wizard, setWizard] = useState(false),
    [signIn, setSignIn] = useState(false),
    [jobs, setJobs] = useState<Job[]>([]),
    [toasts, setToasts] = useState<Toast[]>([]),
    [confirmation, setConfirmation] = useState<Confirmation | null>(null),
    [palette, setPalette] = useState(false),
    [paletteQuery, setPaletteQuery] = useState(""),
    [accountMenu, setAccountMenu] = useState(false),
    [notifications, setNotifications] = useState(false),
    [history, setHistory] = useState<Toast[]>([]),
    [pack, setPack] = useState<{ path: string; preview: PackPreview; updateId?:string; changes?:{removed:string[];configuration_changes:string[];notice:string} } | null>(
      null,
    ),
    [modUpload,setModUpload]=useState<{path:string;id:string;preview:ModUploadPreview}|null>(null);
  const inFlight = useRef(new Set<string>());
  const dataRef = useRef(data);
  dataRef.current = data;
  const selected =
    data?.instances.find((i) => i.id === selectedId) ??
    data?.instances.find((i) => i.id === data.settings.selected_instance) ??
    data?.instances[0] ??
    null;
  const settings = data?.settings ?? defaultSettings;
  const notify = useCallback(
    (message: string, kind: Toast["kind"] = "success") => {
      const toast:Toast = { id: crypto.randomUUID(), message, kind, target:kind==="error"?"downloads":undefined };
      setHistory((h) => [toast, ...h].slice(0, 30));
      if (kind !== "error" && dataRef.current?.settings.notifications === false)
        return;
      setToasts((t) => [...t.slice(-3), toast]);
      setTimeout(
        () => setToasts((t) => t.filter((x) => x.id !== toast.id)),
        kind === "error" ? 12000 : 6000,
      );
    },
    [],
  );
  const reload = useCallback(async () => {
    if (!native()) return;
    const before = dataRef.current?.tasks ?? [];
    try {
      const value = await api<Bootstrap>("bootstrap");
      setData(current => ({...value,tasks:taskSnapshot(current?.tasks ?? [],value.tasks,before)}));
      setBootError("");
      setSelectedId((id) =>
        value.instances.some((i) => i.id === id)
          ? id
          : (value.settings.selected_instance ?? value.instances[0]?.id ?? ""),
      );
    } catch (e) {
      setBootError(errorMessage(e));
    } finally {
      setBooting(false);
    }
  }, []);
  const run = useCallback(
    async <T,>(
      label: string,
      work: () => Promise<T>,
      success?: string,
    ): Promise<T | null> => {
      if(inFlight.current.has(label))return null;
      inFlight.current.add(label);
      const id = crypto.randomUUID();
      setJobs((j) => [...j, { id, label, started: Date.now() }]);
      try {
        const result = await work();
        await reload();
        if (success) notify(success);
        return result;
      } catch (e) {
        notify(errorMessage(e), "error");
        return null;
      } finally {
        inFlight.current.delete(label);
        setJobs((j) => j.filter((x) => x.id !== id));
      }
    },
    [notify, reload],
  );
  const [instanceSection,setInstanceSection]=useState("overview");
  const navigate = useCallback((next: Page, id?: string, section?: string) => {
    if(next==="instance")setInstanceSection(section??"overview");
    if (next === "settings") {
      setSettingsCategory(id ?? "General");
    } else if (id) {
      setSelectedId(id);
      if(["home","instance","mods"].includes(next)&&dataRef.current?.settings.selected_instance!==id)void api("select_instance",{id}).catch(e=>{setSelectedId(dataRef.current?.settings.selected_instance??"");notify(errorMessage(e),"error");});
    }
    setPage(next);
    setPalette(false);
    setAccountMenu(false);
    document.querySelector(".main-scroll")?.scrollTo({ top: 0 });
  }, [notify]);
  const select = useCallback(
    (id: string) => {
      setSelectedId(id);
      const value = dataRef.current;
      if (value && !value.settings_damaged)
        void api("select_instance", { id }).catch((e) => {
          setSelectedId(value.settings.selected_instance ?? value.instances[0]?.id ?? "");
          notify(errorMessage(e), "error");
        });
    },
    [notify],
  );
  const confirm = useCallback(
    (title: string, message: string, destructive = false) =>
      new Promise<boolean>((resolve) => {
        setConfirmation({ title, message, destructive, resolve });
      }),
    [],
  );
  const create = useCallback(() => setWizard(true), []);
  const signin = useCallback(() => {
    setSignIn(true);
    setAccountMenu(false);
  }, []);
  const play = useCallback(
    async (instance: Instance, vr = false, server?: string, world?: string) => {
      const value = dataRef.current;
      const account =
        value?.accounts.find((a) => a.id === value.settings.selected_account) ??
        value?.accounts[0];
      if (!account) {
        notify(
          "Sign into a Minecraft Java Edition account before playing.",
          "info",
        );
        setSignIn(true);
        return;
      }
      if(account.java_owned===false){notify("Minecraft: Java Edition ownership is required to play. Check ownership again after purchasing.","info");navigate("account");return;}
      setSelectedId(instance.id);
      setLaunchTarget({id:instance.id, name:instance.name, failed:false, excludedTaskIds:value?.tasks.map(t=>t.id) ?? []});
      const result = await run(
        vr ? `Launching ${instance.name} in VR` : `Launching ${instance.name}`,
        () =>
          api<{ minimize: boolean }>("launch", {
            id: instance.id,
            account_id: account.id,
            vr,
            server,
            world,
          }),
        "Minecraft process started",
      );
      setLaunchTarget(value => value?.id === instance.id ? {...value, started:!!result, failed:!result} : value);
      if (result?.minimize && native()) await getCurrentWindow().minimize();
    },
    [notify, run, navigate],
  );
  const importPack = useCallback(
    async (path?: string,updateId?:string,inspected?:PackPreview) => {
      try {
        const picked = path ?? (await pick("pack"));
        if (!picked) return;
        if(updateId){const result=await run("Reviewing pack update",()=>api<{preview:PackPreview;removed:string[];configuration_changes:string[];notice:string}>("pack_update_preview",{id:updateId,path:picked}));if(result)setPack({path:picked,preview:result.preview,updateId,changes:result});}
        else{const preview=inspected??await run("Inspecting modpack",()=>api<PackPreview>("pack_preview",{path:picked}));if(preview)setPack({path:picked,preview});}
      } catch (e) {
        notify(errorMessage(e), "error");
      }
    },
    [run, notify],
  );
  useEffect(()=>{
    if(!native()||pack)return;
    let ended=false,opening=false,stop:(()=>void)|undefined;
    const open=async()=>{if(ended||opening)return;opening=true;try{const path=await api<string|null>("pending_pack_open");if(path&&!ended)await importPack(path);}catch(e){if(!ended)notify(errorMessage(e),"error");}finally{opening=false;}};
    void listen("spudzware-pack-open",()=>void open()).then(unlisten=>{if(ended){unlisten();return;}stop=unlisten;void open();}).catch(e=>{if(!ended)notify(errorMessage(e),"error");});
    return()=>{ended=true;stop?.();};
  },[importPack,pack,notify]);
  const upload=useCallback(async(path?:string)=>{try{const picked=path??await pick("upload");if(!picked)return;if(/\.(spw|zip|mrpack)$/i.test(picked)){await importPack(picked);return;}if(!/\.jar$/i.test(picked)){notify("Choose a mod JAR or a SPUDZWARE .spw, ZIP or .mrpack.","error");return;}if(!selected){notify("Select or create an instance before uploading a mod.","info");return;}const preview=await run("Inspecting uploaded mod",()=>api<ModUploadPreview>("mod_upload_preview",{id:selected.id,path:picked}));if(preview)setModUpload({path:picked,id:selected.id,preview});}catch(e){notify(errorMessage(e),"error");}},[selected?.id,importPack,run,notify]);
  useEffect(() => {
    void reload();
  }, [reload]);
  useEffect(()=>configureBackgroundOptimization(data?.settings.experimental_game_optimization??false),[data?.settings.experimental_game_optimization]);
  const updateChecked=useRef(false);
  useEffect(()=>{
    if(native()&&data&&!data.safe_start&&!updateChecked.current){
      updateChecked.current=true;
      void api("launcher_update_check").catch(()=>{});
    }
  },[data]);
  useEffect(() => {
    if (!native()) return;
    let unlisten: (() => void) | undefined;
    let refresh: ReturnType<typeof setTimeout>;
    let ended = false;
    void listen<{ topic: string; data: unknown }>("launcher-event", (event) => {
      const { topic, data: payload } = event.payload;
      if(topic === "task"){
        const task=payload as Bootstrap["tasks"][number];
        setData(v=>v?{...v,tasks:taskEvent(v.tasks,task)}:v);
      } else if(topic === "service-warning"){setServiceWarning((payload as {message:string}).message);
      } else if (topic === "download") {
        const task = payload as Bootstrap["downloads"][number];
        setData((v) =>
          v
            ? {
                ...v,
                downloads: [
                  task,
                  ...v.downloads.filter((t) => t.id !== task.id),
                ],
              }
            : v,
        );
      } else if (topic === "notice") {
        notify((payload as { message: string }).message, "info");
      } else if (topic === "exit") {
        const exit = payload as { instance_id: string; code: number | null };
        if (exit.code !== 0) {
          notify(
            `Minecraft ended with ${exit.code === null ? "an unknown exit result" : `exit code ${exit.code}`}. Open the instance’s Logs and Crash Doctor.`,
            "error",
          );
        }
        clearTimeout(refresh);
        refresh = setTimeout(() => void reload(), 100);
      } else if (topic === "changed" || topic === "local-host") {
        clearTimeout(refresh);
        refresh = setTimeout(() => void reload(), 150);
      }
    }).then((stop) => {
      if (ended) stop();
      else unlisten = stop;
    }).catch(e=>notify(errorMessage(e),"error"));
    return () => {
      ended = true;
      unlisten?.();
      clearTimeout(refresh);
    };
  }, [reload, notify]);
  // Reconcile lost event notifications without blocking UI on a complete bootstrap.
  useEffect(() => {
    if (!native()) return;
    let closed=false, inFlight=false;
    const poll=async()=>{if(inFlight||document.visibilityState==='hidden')return;inFlight=true;const before=dataRef.current?.tasks??[];
      try{const tasks=await api<Bootstrap['tasks']>('operation_tasks');if(!closed)setData(v=>v?{...v,tasks:taskSnapshot(v.tasks,tasks,before)}:v);}catch{/* A later event/poll can recover; don't alter known worker state. */}finally{inFlight=false;}};
    const stop=startPanelPolling(poll,1500);
    return()=>{closed=true;stop();};
  }, []);
  useEffect(() => {
    const key = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setPalette((p) => !p);
        setPaletteQuery("");
      }
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "n") {
        event.preventDefault();
        setWizard(true);
      }
    };
    document.addEventListener("keydown", key);
    return () => document.removeEventListener("keydown", key);
  }, []);
  useEffect(() => {
    if (!native()) return;
    let cleanup: (() => void) | undefined;
    let ended = false;
    void getCurrentWindow()
      .onDragDropEvent((event) => {
        if (event.payload.type !== "drop") return;
        const path=event.payload.paths[0];if(path)void upload(path);

      })
      .then((stop) => {
        if (ended) stop();
        else cleanup = stop;
      });
    return () => {
      ended = true;
      cleanup?.();
    };
  }, [upload]);
  useEffect(()=>{const online=()=>{setOffline(!navigator.onLine);if(navigator.onLine)setServiceWarning("");};const home=()=>navigate("home");window.addEventListener("online",online);window.addEventListener("offline",online);window.addEventListener("spudzware-return-home",home);return()=>{window.removeEventListener("online",online);window.removeEventListener("offline",online);window.removeEventListener("spudzware-return-home",home);};},[navigate]);
  useEffect(()=>{if(!native())return;let stop:(()=>void)|undefined;let ended=false;void listen("close-blocked",()=>{setCloseBlocked(true);void reload();}).then(v=>{if(ended)v();else stop=v;}).catch(e=>notify(errorMessage(e),"error"));return()=>{ended=true;stop?.();};},[notify]);
  useEffect(()=>{if(!closeWaiting||!native())return;const timer=setInterval(()=>{if(inFlight.current.size===0&&!dataRef.current?.hosting_active&&!dataRef.current?.running.length&&!(dataRef.current?.tasks.some(t=>["running","cancelling"].includes(t.status))))void getCurrentWindow().close().catch(e=>notify(errorMessage(e),"error"));},300);return()=>clearInterval(timer);},[closeWaiting,notify]);
  async function windowAction(action: "minimize" | "maximize" | "close") {
    if (!native()) {
      notify("Window controls are active in the desktop application.", "info");
      return;
    }
    const window = getCurrentWindow();
    try {
      if (action === "minimize") await window.minimize();
      else if (action === "maximize") await window.toggleMaximize();
      else await window.close();
    } catch (e) {
      notify(errorMessage(e), "error");
    }
  }
  function collapse() {
    const value = !collapsed;
    setCollapsed(value);
    try{localStorage.setItem("spudzware-sidebar", value ? "collapsed" : "expanded");}catch{/* Optional interface preference can stay in memory. */}
  }
  const account =
    data?.accounts.find((a) => a.id === settings.selected_account) ??
    data?.accounts[0];
  const activeTransfers =
    groupedOperations(data?.tasks??[]).filter(t=>["running","cancelling"].includes(t.status)).length;
  const commands = [
    {
      name: "Create instance",
      detail: "A fresh Minecraft setup",
      action: create,
    },
    {
      name: "Open Library",
      detail: "Your Minecraft collection",
      action: () => navigate("library"),
    },
    {
      name: "Discover mods",
      detail: "Compatible Modrinth projects",
      action: () => navigate("discover"),
    },
    {
      name: "Set up Minecraft VR",
      detail: "A dedicated PCVR instance",
      action: () => navigate("vr"),
    },
    {
      name: "Downloads",
      detail: "Current background work",
      action: () => navigate("downloads"),
    },
    {
      name: "Settings",
      detail: "Accounts, Java, backups, and more",
      action: () => navigate("settings"),
    },
    ...(data?.instances.map((i) => ({
      name: i.name,
      detail: `Minecraft ${i.minecraft} · ${i.loader}`,
      action: () => navigate("instance", i.id),
    })) ?? []),
    ...(data?.servers.map((s) => ({
      name: s.name,
      detail: `Server · ${s.address}`,
      action: () => navigate("servers"),
    })) ?? []),
  ].filter((c) =>
    `${c.name} ${c.detail}`.toLowerCase().includes(paletteQuery.toLowerCase()),
  );
  return (
    <AppContext.Provider
      value={{
        data,
        page,
        selected,
        settings,
        jobs,
        navigate,
        instanceSection,
        select,
        reload,
        notify,
        run,
        confirm,
        create,
        signin,
        play,
        importPack,
        upload,
      }}
    >
      <div className={`app-shell ${collapsed ? "sidebar-collapsed" : ""}`}>
        <StartupUpdateNotice/>
        <aside className="sidebar">
          <button
            className="brand"
            onClick={() => navigate("home")}
            aria-label="SPUDZWARE Home"
          >
            <img src={logo} alt="" />
            <span>
              SPUDZWARE<small>LAUNCHER</small>
            </span>
          </button>
          <button
            className="sidebar-collapse"
            aria-label={collapsed ? "Expand navigation" : "Collapse navigation"}
            onClick={collapse}
          >
            {collapsed ? <ChevronRight size={16} /> : <ChevronLeft size={16} />}
          </button>
          <nav className="main-nav" aria-label="Main navigation">
            {navigation.map(({ page: target, label, icon: Icon }) => (
              <button
                aria-label={label}
                title={label}
                aria-current={page === target ? "page" : undefined}
                className={
                  page === target ||
                  (page === "instance" && target === "library")
                    ? "active"
                    : ""
                }
                key={target}
                onClick={() => navigate(target)}
              >
                <Icon size={19} />
                <span>{label}</span>
                {target === "downloads" && activeTransfers > 0 && (
                  <b>{activeTransfers}</b>
                )}
                {target === "vr" && <i className="nav-vr-dot" />}
              </button>
            ))}
          </nav>
          <div className="sidebar-bottom">
            <button
              className="new-instance-nav"
              onClick={create}
              aria-label="Create instance"
            >
              <Plus size={18} />
              <span>Create instance</span>
              <kbd>⌃N</kbd>
            </button>
            <button
              className="account-nav"
              onClick={() => setAccountMenu(!accountMenu)}
              aria-label={account ? "Open account menu" : "Sign into Minecraft"}
            >
              <span className="avatar">
                {account ? (
                  <AccountAvatar account={account}/>
                ) : (
                  <UserRound size={18} />
                )}
              </span>
              <span>
                <strong>{account?.username ?? "Your Minecraft account"}</strong>
                <small>{account ? !microsoftConnected(account)?"Sign-in required":account.java_owned===false?"Microsoft connected · Java not owned":"Java Edition" : "Sign in to play"}</small>
              </span>
              <ChevronDown size={14} />
            </button>
            <div className="sidebar-status">
              <span className={`status-dot ${data ? "online" : "unknown"}`} />
              <span>{data ? "Local service ready" : "Interface preview"}</span>
              <small>v{data?.version??"0.4.0"}</small>
            </div>
          </div>
        </aside>
        <div className="workspace">
          <header className="titlebar" data-tauri-drag-region>
            <span className="top-breadcrumb" data-tauri-drag-region>
              SPUDZWARE<span>/</span>
              {page === "instance"
                ? selected?.name
                : navigation.find((n) => n.page === page)?.label}
            </span>
            <div className="top-actions">
              <button
                className="global-search"
                onClick={() => {
                  setPalette(true);
                  setPaletteQuery("");
                }}
                aria-label="Open global search"
              >
                <Search size={16} />
                <span>Find something…</span>
                <kbd>Ctrl K</kbd>
              </button>
              <button
                className="icon-button"
                title="Notifications"
                aria-label="Open notifications"
                onClick={() => setNotifications(true)}
              >
                <Bell size={18} />
                {history.some((t) => t.kind === "error") && <i />}
              </button>
              <button
                className={`icon-button ${activeTransfers ? "active" : ""}`}
                title="Downloads"
                aria-label="Open Downloads"
                onClick={() => navigate("downloads")}
              >
                <Download size={18} />
                {activeTransfers > 0 && <i />}
              </button>
              <button className="icon-button" title="Settings" aria-label="Open Settings" onClick={()=>navigate("settings")}><SettingsIcon size={18}/></button>
              <span className="top-divider" />
              <button
                className="icon-button window-control"
                aria-label="Minimize window"
                onClick={() => void windowAction("minimize")}
              >
                <Minus size={16} />
              </button>
              <button
                className="icon-button window-control"
                aria-label="Maximize window"
                onClick={() => void windowAction("maximize")}
              >
                <Maximize2 size={13} />
              </button>
              <button
                className="icon-button window-control close-window"
                aria-label="Close window"
                onClick={() => void windowAction("close")}
              >
                <X size={17} />
              </button>
            </div>
          </header>
          {!native() && (
            <div className="preview-strip">
              <span />
              Interface development view · Open the desktop app to install, sign
              in, and play.
            </div>
          )}
          <main className="main-scroll">
            <div className={`page-content ${page==="home"?"home-page":""}`}>
              {(offline||serviceWarning)&&<div className="status-banner" role="status"><Globe2 size={16}/><span>{offline?"Offline — your installed collection is available. Downloads and sign-in need a connection.":serviceWarning}</span><Button variant="ghost" onClick={()=>{setServiceWarning("");void reload();}}>Retry</Button></div>}
              {data?.safe_start&&<div className="status-banner"><Headset size={16}/><span>Launcher safe mode · Optional scans are skipped for this session.</span></div>}
              {!!data?.issues.length&&<div className="status-banner warning"><TriangleAlert size={16}/><span>{data.issues.length} local record{data.issues.length===1?"":"s"} need attention. Original data was preserved.</span><Button variant="ghost" onClick={()=>navigate("library")}>Review recovery</Button><Button variant="ghost" onClick={()=>setLauncherLogs(true)}>Open Logs</Button></div>}
              <ErrorBoundary resetKey={page} onHome={()=>navigate("home")}>
              {booting ? (
                <Loading label="Opening your Minecraft collection…" />
              ) : bootError ? (
                <Recovery error={bootError} onRetry={()=>void reload()} onHome={()=>{setBootError("");navigate("home");}}/>
              ) : page === "home" ? (
                <Home />
              ) : page === "library" ? (
                <Library />
              ) : page === "worlds" ? (
                <Worlds />
              ) : page === "discover" ? (
                <Discover />
              ) : page === "mods" ? (
                selected ? (
                  <>
                    <div className="selected-instance-bar">
                      <span>MANAGING</span>
                      <select
                        aria-label="Active mod instance"
                        value={selected.id}
                        onChange={(e) => select(e.target.value)}
                      >
                        {data?.instances.map((i) => (
                          <option key={i.id} value={i.id}>
                            {i.name} · {i.minecraft} / {i.loader}
                          </option>
                        ))}
                      </select>
                    </div>
                    <InstanceMods instance={selected} />
                  </>
                ) : (
                  <Empty
                    title="Give your mods a home"
                    detail="Create an instance before installing or managing mods."
                    action={
                      <Button variant="primary" onClick={create}>
                        Create instance
                      </Button>
                    }
                  />
                )
              ) : page === "modpacks" ? (
                <Discover initialKind="modpack" />
              ) : page === "instance" ? (
                <InstancePage />
              ) : page === "vr" ? (
                <VR />
              ) : page === "servers" ? (
                <Servers />
              ) : page === "hosting" ? (
                <><PageHeader kicker="LOCAL HOSTING" title="Your server. Your hardware." description="Manage your worlds and share a SPUDZWARE address."/><LocalHosting/></>
              ) : page === "skins" ? (
                <Skins key={account?.id} account={account} reload={reload} />
              ) : page === "account" ? (
                <Settings initialCategory="Accounts" accountPage />
              ) : page === "downloads" ? (
                <Downloads />
              ) : page === "screenshots" ? (
                <Screenshots />
              ) : (
                <Settings initialCategory={settingsCategory} />
              )}
              </ErrorBoundary>
              <footer className="page-footer">
                <img src={logo} alt="" />
                <span>MAKE IT YOUR WORLD.</span>
                <small>SPUDZWARE LAUNCHER</small>
              </footer>
            </div>
          </main>
          {jobs.length > 0 && (
            <button
              className="background-job"
              onClick={() => navigate("downloads")}
            >
              <LoaderCircle size={15} className="spin" />
              <span>{jobs[0].label}</span>
              <small>
                {jobs.length > 1 ? `+${jobs.length - 1}` : "View progress"}
              </small>
              <ChevronRight size={15} />
            </button>
          )}
        </div>
      </div>
      {launcherLogs&&<LauncherLogs onClose={()=>setLauncherLogs(false)}/>}
      {launchTarget&&<LaunchPreparation instanceId={launchTarget.id} name={launchTarget.name} failed={launchTarget.failed} started={launchTarget.started} excludedTaskIds={launchTarget.excludedTaskIds} onClose={()=>setLaunchTarget(null)}/>}
      {closeBlocked&&<Modal title={data?.hosting_active?"A local Minecraft server is currently running.":"There’s work in progress."} onClose={()=>{setCloseBlocked(false);setCloseWaiting(false);}} footer={<>
        <Button onClick={()=>{setCloseBlocked(false);setCloseWaiting(false);}}>Cancel</Button>
        {data?.hosting_active?<Button onClick={()=>void api("minimize_to_tray").then(()=>{setCloseBlocked(false);setCloseWaiting(false);}).catch(e=>notify(errorMessage(e),"error"))}>Minimize to Tray</Button>:<Button onClick={()=>void getCurrentWindow().minimize().catch(e=>notify(errorMessage(e),"error"))}>Minimize</Button>}
        {data?.hosting_active?<Button busy={closeWaiting} disabled={!!data?.running.length} onClick={()=>{setCloseWaiting(true);void api("stop_hosting_and_close").then(()=>{notify("Hosted worlds saved. Waiting for remaining work to stop safely.","info");void reload();}).catch(e=>{setCloseWaiting(false);notify(errorMessage(e),"error");});}}>Stop Hosting &amp; Exit</Button>:
        <Button busy={closeWaiting} disabled={!!data?.running.length} onClick={()=>void api("cancel_and_close").then(()=>{setCloseWaiting(true);notify("Waiting for work to reach a safe stopping point.","info");}).catch(e=>notify(errorMessage(e),"error"))}>Cancel Tasks and Exit</Button>}
      </>}><p>{data?.running.length?"Close Minecraft before exiting. You can minimize the launcher while playing.":data?.hosting_active?"Hosting continues while you navigate or minimize the launcher. Stop Hosting & Exit saves your worlds before closing.":"Active work will finish its current atomic file operation before the launcher exits."}</p><div className="operation-list">{data?.tasks.filter(t=>["running","cancelling"].includes(t.status)).map(t=><div key={t.id}><strong>{t.label}</strong><small>{t.step}</small></div>)}</div></Modal>}
      <div className="toast-stack" aria-live="polite">
        {toasts.map((t) => (
          <div className={`toast ${t.kind}`} key={t.id} onClick={()=>t.target&&navigate(t.target)} role={t.target?"button":undefined} tabIndex={t.target?0:undefined} onKeyDown={e=>{if(t.target&&(e.key==="Enter"||e.key===" "))navigate(t.target);}}>
            {t.kind === "error" ? (
              <TriangleAlert size={18} />
            ) : t.kind === "success" ? (
              <CheckCircle2 size={18} />
            ) : (
              <Bell size={18} />
            )}
            <span>{t.message}</span>
            <button
              aria-label="Dismiss notification"
              onClick={() => setToasts((v) => v.filter((x) => x.id !== t.id))}
            >
              <X size={16} />
            </button>
          </div>
        ))}
      </div>
      {accountMenu && (
        <div className="account-popover">
          <div>
            <strong>Your Minecraft accounts</strong>
            <button
              className="icon-button"
              onClick={() => setAccountMenu(false)}
              aria-label="Close account menu"
            >
              <X size={16} />
            </button>
          </div>
          {data?.accounts.map((a) => (
            <button
              key={a.id}
              onClick={() => {
                void run("Switching account", () =>
                  api("save_settings", { ...settings, selected_account: a.id }),
                );
                setAccountMenu(false);
              }}
            >
              <span className="avatar">
                <AccountAvatar account={a}/>
              </span>
              <span>
                {a.username}
                <small>Java Edition profile</small>
              </span>
              {a.id === account?.id && <CheckCircle2 size={16} />}
            </button>
          ))}
          <button
            type="button"
            onClick={() => navigate("skins")}
          >
            <Shirt size={18} />
            <span>
              Skins
              <small>Manage your Minecraft outfits</small>
            </span>
          </button>
          <Button variant="primary" onClick={signin}>
            <Plus size={16} />
            Add account
          </Button>
        </div>
      )}
      {wizard && <CreateWizard onClose={() => setWizard(false)} />}{" "}
      {signIn && <SignIn onClose={() => setSignIn(false)} />}{" "}
      {confirmation && (
        <Modal
          title={confirmation.title}
          kicker={confirmation.destructive ? "PLEASE REVIEW" : "YOUR CHOICE"}
          onClose={() => {
            confirmation.resolve(false);
            setConfirmation(null);
          }}
          footer={
            <>
              <Button
                onClick={() => {
                  confirmation.resolve(false);
                  setConfirmation(null);
                }}
              >
                Cancel
              </Button>
              <Button
                variant={confirmation.destructive ? "danger" : "primary"}
                onClick={() => {
                  confirmation.resolve(true);
                  setConfirmation(null);
                }}
              >
                Continue
              </Button>
            </>
          }
        >
          <p className="dialog-intro">{confirmation.message}</p>
        </Modal>
      )}
      {palette && (
        <Modal
          title="What’s next?"
          kicker="SPUDZWARE SEARCH"
          onClose={() => setPalette(false)}
        >
          <div className="palette-search">
            <Search size={19} />
            <input
              data-autofocus
              placeholder="Find an instance, server, or action…"
              value={paletteQuery}
              onChange={(e) => setPaletteQuery(e.target.value)}
            />
            <kbd>ESC</kbd>
          </div>
          <div className="command-list">
            {commands.length ? (
              commands.slice(0, 20).map((c, n) => (
                <button
                  key={n}
                  onClick={() => {
                    setPalette(false);
                    c.action();
                  }}
                >
                  <Command size={17} />
                  <span>
                    <strong>{c.name}</strong>
                    <small>{c.detail}</small>
                  </span>
                  <ChevronRight size={16} />
                </button>
              ))
            ) : (
              <p className="subtle">No matching commands.</p>
            )}
          </div>
        </Modal>
      )}
      {notifications && (
        <Modal
          title="The little things, kept in view."
          kicker="NOTIFICATIONS"
          onClose={() => setNotifications(false)}
          footer={
            <Button
              onClick={() => {
                setHistory([]);
                setNotifications(false);
              }}
            >
              Clear notifications
            </Button>
          }
        >
          <div className="notification-list">
            {history.length ? (
              history.map((t) => (
                <div key={t.id}>
                  {t.kind === "error" ? (
                    <TriangleAlert size={18} />
                  ) : (
                    <CheckCircle2 size={18} />
                  )}
                  <p>{t.message}</p>
                </div>
              ))
            ) : (
              <p className="subtle">No notifications yet.</p>
            )}
          </div>
        </Modal>
      )}
      {pack&&<PackReview preview={pack.preview} updating={!!pack.updateId} changes={pack.changes} onClose={()=>setPack(null)} onImport={(name,choices)=>{const chosen=pack;setPack(null);void (async()=>{if(chosen.updateId){navigate("downloads");const i=await run("Updating imported pack",()=>api<Instance>("pack_update",{id:chosen.updateId,path:chosen.path,name,...choices}),"Modpack updated");if(i)navigate("instance",i.id);return;}await installNewModpack({run,navigate},chosen.path,name,choices);})();}}/>}
      {modUpload&&<ModUploadReview key={modUpload.id+modUpload.preview.sha256} preview={modUpload.preview} path={modUpload.path} targetId={modUpload.id} instances={data?.instances} onClose={()=>setModUpload(null)}
        onTargetChange={id=>{const chosen=modUpload;setModUpload(null);void (async()=>{const preview=await run("Inspecting uploaded mod",()=>api<ModUploadPreview>("mod_upload_preview",{id,path:chosen.path}));if(preview)setModUpload({...chosen,id,preview});})();}}
        onCreateProfile={()=>{const chosen=modUpload,profile=chosen.preview.suggested_profile;if(!profile)return;setModUpload(null);navigate("downloads");void (async()=>{const instance=await run("Preparing compatible mod instance",()=>api<Instance>("create_instance",{name:`${profile.name} ${profile.minecraft}`.slice(0,64),minecraft:profile.minecraft,loader:profile.loader,loader_version:null,ram_mb:data?.settings.default_ram_mb??2048,vr:false}));if(!instance)return;const preview=await run("Inspecting uploaded mod",()=>api<ModUploadPreview>("mod_upload_preview",{id:instance.id,path:chosen.path}));if(preview)setModUpload({...chosen,id:instance.id,preview});})();}}
        onInstall={(confirmed,plans)=>{const chosen=modUpload;setModUpload(null);navigate("downloads");void run("Installing uploaded mod",()=>installLocalMod(chosen,confirmed,plans,api),"Mod installed").then(installed=>{if(installed)navigate("instance",chosen.id,"mods");});}}/>}
    </AppContext.Provider>
  );
}
import { ModManager } from "./components/ModManager";
function InstanceMods({ instance }: { instance: Instance }) {
  return <ModManager instance={instance} />;
}
