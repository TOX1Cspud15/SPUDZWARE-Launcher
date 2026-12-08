import { GameOptimization } from "../components/GameOptimization";
import { MinecraftAccount } from "../components/MinecraftAccount";
import { accountReady, displayUuid, minecraftProfileId, microsoftConnected } from "../lib/account-state";
import { AccountAvatar } from "../components/AccountAvatar";
import { launcherVersion } from "../lib/version";
import { lazy, Suspense, useEffect, useRef, useState } from "react";
import {
  ArrowUpRight,
  Check,
  Download,
  FolderOpen,
  HardDrive,
  Info,
  LockKeyhole,
  Save,
  ShieldCheck,
  Trash2,
  UserRound,
} from "lucide-react";
import { api, bytes, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { Settings as Config } from "../lib/types";
import {
  Button,
  Empty,
  Field,
  Loading,
  Note,
  PageHeader,
  Toggle,
} from "../components/ui";
import logo from "../assets/branding/spudzware-logo.svg";
import { LauncherLogs } from "../components/LauncherLogs";
import { SpudzwareAccount } from "../components/SpudzwareAccount";
import { LauncherUpdates } from "../components/LauncherUpdates";
import { HomeCustomizeButton } from "../components/HomeAppearance";
// Production bundles cannot expose publisher setup through a saved user preference.
const MicrosoftSetup = import.meta.env.DEV
  ? lazy(() => import("../components/MicrosoftSetup").then(module => ({ default: module.MicrosoftSetup })))
  : null;
const categories = [
  "General",
  "Minecraft",
  "Java",
  "Downloads",
  "Storage",
  "VR",
  "Appearance",
  "Accounts",
  "Privacy",
  "Advanced",
  "About",
];
export function Settings({ initialCategory = "General", accountPage = false }: { initialCategory?: string; accountPage?: boolean }) {
  const app = useApp();
  const dirty = useRef(false);
  const [showLogs,setShowLogs]=useState(false);
  const [category, setCategory] = useState(
    categories.includes(initialCategory) ? initialCategory : "General"
  ),
    [draft, setDraft] = useState<Config>(app.settings),
    [usage, setUsage] = useState<{ name: string; bytes: number }[] | null>(
      null,
    ),
    [loading, setLoading] = useState(false),
    [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!dirty.current) setDraft(app.settings);
  }, [app.settings]);
  useEffect(() => {
    if (category !== "Storage" || !native()) return;
    let active = true;
    setLoading(true);
    api<{ name: string; bytes: number }[]>("storage")
      .then((u) => active && setUsage(u))
      .catch((e) => active && app.notify(String(e), "error"))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [category, app.jobs.length]);
  const patch = (value: Partial<Config>) => {
    dirty.current = true;
    setDraft((previous) => ({ ...previous, ...value }));
  };
  async function save() {
    setBusy(true);
    const saved = await app.run(
      "Saving launcher settings",
      async () => {
        await api("save_settings", {
          ...draft,
          microsoft_client_id: app.settings.microsoft_client_id,
          microsoft_authority: app.settings.microsoft_authority,
          microsoft_development_override_enabled: app.settings.microsoft_development_override_enabled,
        });
        return true;
      },
      "Settings saved",
    );
    if (saved) dirty.current = false;
    setBusy(false);
  }
  async function cache() {
    if (
      await app.confirm(
        "Clear the download cache?",
        "Verified copies in installed instances and shared Minecraft files remain available. Future downloads may need to be fetched again.",
      )
    )
      await app.run(
        "Clearing cache",
        () => api("clear_cache"),
        "Download cache cleared",
      );
  }
  return (
    <>
      {showLogs&&<LauncherLogs onClose={()=>setShowLogs(false)}/>}
      {app.data?.settings_damaged&&<Note><p>Session defaults are in use. The original damaged preferences are preserved. Restore settings makes a local backup before saving defaults.</p><Button onClick={()=>void app.confirm("Restore launcher settings?","Your original settings record will be backed up, then replaced with defaults. Instances and worlds are kept.").then(ok=>ok&&app.run("Restoring settings",()=>api("restore_settings"),"Settings restored; original record backed up"))}>Restore Settings</Button></Note>}
      <PageHeader
        kicker={accountPage ? "PLAY & CONNECT" : "MAKE YOURSELF AT HOME"}
        title={accountPage ? "Your accounts." : "A launcher that works your way."}
        description={accountPage ? "Minecraft for play. SPUDZWARE for your server services." : "The defaults keep things simple. The details are here when you need them."}
      />
      <div className={`settings-layout ${accountPage ? "account-page" : ""}`}>
        {!accountPage && <nav className="settings-nav" aria-label="Settings categories">
          {categories.map((c) => (
            <button
              className={category === c ? "active" : ""}
              key={c}
              onClick={() => setCategory(c)}
            >
              {c}
              <span>{category === c ? "•" : ""}</span>
            </button>
          ))}
        </nav>}
        <div className="settings-content">
          <div className="settings-panel">
            <span className="eyebrow">{category.toUpperCase()}</span>
            <h2>
              {category === "General"
                ? "A few thoughtful defaults."
                : category === "Java"
                  ? "The right runtime, ready to go."
                  : category === "Accounts"
                    ? "Your Minecraft identity."
                    : category === "Storage"
                      ? "A place for everything."
                      : category === "Privacy"
                        ? "Your game. Your information."
                        : category === "About"
                          ? "Minecraft, without the busywork."
                          : `${category}, your way.`}
            </h2>
            {category === "General" ? (
              <>
                <Toggle
                  label="Show notifications"
                  description="Small updates after installations, backups, and other work."
                  value={draft.notifications}
                  onChange={(v) => patch({ notifications: v })}
                />
                <Toggle
                  label="Minimize while playing"
                  description="Keep process tracking, logs, and playtime active in the background."
                  value={draft.minimize_on_launch}
                  onChange={(v) => patch({ minimize_on_launch: v })}
                />
                <Toggle
                  label="Back up worlds before launch"
                  description="Save worlds while Minecraft is closed, before a session starts."
                  value={draft.backup_on_launch}
                  onChange={(v) => patch({ backup_on_launch: v })}
                />
                <Toggle
                  label="Back up worlds after shutdown"
                  description="Save worlds after the game process has exited."
                  value={draft.backup_on_shutdown}
                  onChange={(v) => patch({ backup_on_shutdown: v })}
                />
                <Field label="Keep this many backups per category">
                  <input
                    type="number"
                    min={1}
                    max={100}
                    value={draft.backup_retention}
                    onChange={(e) =>
                      patch({ backup_retention: Number(e.target.value) })
                    }
                  />
                </Field>
                <Note>
                  The launcher stays open while Minecraft runs so logs, backups,
                  and playtime can finish reliably. Minimize it whenever you
                  like.
                </Note>
              </>
            ) : category === "Minecraft" ? (
              <>
                <GameOptimization draft={draft} patch={patch}/>
                <Field
                  label="Default memory for new instances (MB)"
                  hint={
                    app.data
                      ? `${(app.data.system.ram_mb / 1024).toFixed(1)} GB total system memory. Leave at least 1.5 GB for the operating system.`
                      : "System memory is read in the desktop application."
                  }
                >
                  <input
                    type="number"
                    min={512}
                    step={256}
                    value={draft.default_ram_mb}
                    onChange={(e) =>
                      patch({ default_ram_mb: Number(e.target.value) })
                    }
                  />
                </Field>
                <Note>
                  Minecraft’s required Java version comes from official
                  metadata. Each instance can override its Java path, RAM, and
                  JVM arguments.
                </Note>
                <Button
                  onClick={() =>
                    void app.run("Opening instance directory", () =>
                      api("open_folder"),
                    )
                  }
                >
                  <FolderOpen size={16} />
                  Open data folder
                </Button>
              </>
            ) : category === "Java" ? (
              <>
                <p>
                  Installed runtimes are inspected locally. A managed Temurin
                  runtime stays private to SPUDZWARE and is checksum-verified
                  before extraction.
                </p>
                <div className="java-list">
                  {app.data?.java.length ? (
                    app.data.java.map((j) => (
                      <div key={j.path}>
                        <span className="java-major">{j.major}</span>
                        <div>
                          <strong>
                            Java {j.major}
                            {j.managed ? " · SPUDZWARE managed" : ""}
                          </strong>
                          <small title={j.path}>{j.path}</small>
                          <p>{j.vendor}</p>
                        </div>
                        <Check size={17} />
                      </div>
                    ))
                  ) : (
                    <p className="subtle">
                      No Java runtimes have been detected.
                    </p>
                  )}
                </div>
                <Button busy={app.jobs.some(j=>j.label==="Detecting Java runtimes")} onClick={()=>void app.run("Detecting Java runtimes",()=>api("detect_java"),"Java detection complete")}>Detect Java Again</Button>
                <h3>Install a managed runtime</h3>
                <div className="java-install">
                  {Array.from(
                    new Set([
                      8,
                      17,
                      21,
                      25,
                      ...(app.data?.instances.map((i) => i.java_major) ?? []),
                    ]),
                  )
                    .sort((a, b) => a - b)
                    .map((major) => (
                      <Button
                        key={major}
                        disabled={app.jobs.some(
                          (j) => j.label === `Installing Java ${major}`,
                        )}
                        onClick={() =>
                          void app.run(
                            `Installing Java ${major}`,
                            () => api("install_java", { major }),
                            `Java ${major} installed`,
                          )
                        }
                      >
                        <Download size={15} />
                        Java {major}
                      </Button>
                    ))}
                </div>
                <Note>
                  Downloading a runtime installs the official Eclipse Temurin
                  JRE for this platform. Newer Minecraft versions may require a
                  different major version.
                </Note>
              </>
            ) : category === "Downloads" ? (
              <>
                <Field
                  label="Concurrent downloads"
                  hint="1–12 transfers. This limit applies after restarting the launcher."
                >
                  <input
                    type="number"
                    min={1}
                    max={12}
                    value={draft.concurrent_downloads}
                    onChange={(e) =>
                      patch({ concurrent_downloads: Number(e.target.value) })
                    }
                  />
                </Field>
                <Note>
                  Downloaded files are verified using available provider hashes.
                  Verified cache entries are reused across instances. Cancel a
                  transfer in Downloads; restart the original installation to
                  retry.
                </Note>
                <Button onClick={() => app.navigate("downloads")}>
                  Open Downloads
                  <ArrowUpRight size={16} />
                </Button>
              </>
            ) : category === "Storage" ? (
              <>
                {loading ? (
                  <Loading label="Measuring local files…" />
                ) : usage ? (
                  <>
                    <div className="storage-total">
                      <HardDrive size={26} />
                      <span>
                        <strong>
                          {bytes(usage.reduce((sum, u) => sum + u.bytes, 0))}
                        </strong>
                        <small>Total launcher data</small>
                      </span>
                    </div>
                    <div className="storage-list">
                      {usage.map((u) => (
                        <div key={u.name}>
                          <span>{u.name}</span>
                          <strong>{bytes(u.bytes)}</strong>
                        </div>
                      ))}
                    </div>
                  </>
                ) : (
                  <p className="subtle">
                    Storage usage is available in the desktop application.
                  </p>
                )}
                <Field label="Data location">
                  <input
                    value={
                      app.data?.data_dir ?? "Assigned by the operating system"
                    }
                    readOnly
                  />
                </Field>
                <div className="heading-actions">
                  <Button
                    onClick={() =>
                      void app.run("Opening data directory", () =>
                        api("open_folder"),
                      )
                    }
                  >
                    <FolderOpen size={16} />
                    Data folder
                  </Button>
                  <Button
                    onClick={() =>
                      void app.run("Opening recovery files", () =>
                        api("open_folder", { folder: "backups" }),
                      )
                    }
                  >
                    <ShieldCheck size={16} />
                    Backups & recovery
                  </Button>
                  <Button onClick={() => void cache()}>
                    <Trash2 size={16} />
                    Clear cache
                  </Button>
                </div>
                <Note>
                  Instances include mods, packs, worlds, and screenshots.
                  Deleted instances and screenshots remain in dated recovery
                  folders. Review those folders manually before permanent
                  deletion.
                </Note>
              </>
            ) : category === "VR" ? (
              <>
                <p>
                  Compatible Vivecraft releases are queried from Modrinth.
                  SPUDZWARE builds separate Fabric VR instances and uses SteamVR
                  for the PCVR path.
                </p>
                <Note>
                  Headset and controller status are not inferred from runtime
                  processes. Verify tracking inside SteamVR. Standalone Quest
                  software is a separate workflow.
                </Note>
                <Button onClick={() => app.navigate("vr")}>
                  <ArrowUpRight size={16} />
                  Open VR setup
                </Button>
              </>
            ) : category === "Appearance" ? (
              <>
                <h3>Your Home screen</h3><p>Choose a background, pin instances and switch to a compact layout.</p><HomeCustomizeButton/>
                <div className="theme-preview">
                  <span className="theme-sidebar" />
                  <span className="theme-window">
                    <i />
                    <i />
                    <i />
                  </span>
                  <Check size={20} />
                </div>
                <h3>SPUDZWARE Dark</h3>
                <p>
                  Charcoal surfaces. A little violet light. Focus where it
                  belongs.
                </p>
                <Note>
                  The interface follows your system’s reduced-motion setting. It
                  uses local system fonts, with no remote font requests.
                </Note>
              </>
            ) : category === "Accounts" ? (
              <>
                <SpudzwareAccount/>
                <h3>Microsoft / Minecraft</h3>
                <p>Your Microsoft account and Minecraft Java ownership are verified together.</p>
                <MinecraftAccount account={app.data?.accounts.find(a => a.id === app.settings.selected_account) ?? app.data?.accounts[0]} onConnect={app.signin}/>
                <div className="account-list">
                  {app.data?.accounts.map((a) => (
                    <div key={a.id}>
                      <span className="avatar">
                        <AccountAvatar account={a}/>
                      </span>
                      <span>
                        <strong>{a.username}</strong>
                        <small>{accountReady(a) ? "Minecraft Java verified" : microsoftConnected(a) ? "Microsoft connected · Java not verified" : "Session expired — sign in again"}</small>
                        {minecraftProfileId(a) && <small>UUID: {displayUuid(minecraftProfileId(a)!)}</small>}
                        <small>Authentication Method: {a.authentication_method === "browser" ? "Browser" : a.authentication_method === "device_code" ? "Device Code" : "Previous login; recorded on next sign-in"}</small>
                      </span>
                      {a.reauthentication_required && <Button variant="primary" onClick={app.signin}>Reauthenticate</Button>}
                      <Button
                        onClick={() => {
                          patch({ selected_account: a.id });
                        }}
                      >
                        Select
                      </Button>
                      <Button
                        variant="ghost"
                        title="Sign out"
                        onClick={() =>
                          void app
                            .confirm(
                              `Sign out ${a.username}?`,
                              "Its tokens will be removed from the operating-system credential store.",
                            )
                            .then(
                              (ok) =>
                                ok &&
                                app.run(
                                  "Signing out",
                                  () => api("logout", { id: a.id }),
                                  "Account signed out",
                                ),
                            )
                        }
                      >
                        Sign out
                      </Button>
                    </div>
                  ))}
                </div>
                {import.meta.env.DEV && app.settings.developer_mode && <Button variant="ghost" onClick={() => accountPage ? app.navigate("settings", "Advanced") : setCategory("Advanced")}>Microsoft Authentication Setup</Button>}
                <Button variant="primary" onClick={app.signin}>
                  <UserRound size={16} />
                  Sign in with Microsoft
                </Button>
                <Note>
                  Microsoft handles passwords. SPUDZWARE checks Java Edition
                  entitlement and stores refresh tokens only in the OS
                  credential store.
                </Note>
              </>
            ) : category === "Privacy" ? (
              <>
                <Toggle
                  label="Show SPUDZWARE on Discord"
                  description="Show Playing SPUDZWARE PC while Discord desktop is running. Turning this off clears the launcher activity. Account names, worlds and server addresses stay private."
                  value={draft.discord_presence}
                  onChange={(v) => patch({ discord_presence: v })}
                />
                <div className="privacy-item">
                  <LockKeyhole size={22} />
                  <div>
                    <h3>No telemetry</h3>
                    <p>This build has no analytics or advertising SDK.</p>
                  </div>
                </div>
                <div className="privacy-item">
                  <ShieldCheck size={22} />
                  <div>
                    <h3>Your logs stay local</h3>
                    <p>
                      Logs are redacted before display and export. Nothing
                      uploads them automatically.
                    </p>
                  </div>
                </div>
                <div className="privacy-item">
                  <Info size={22} />
                  <div>
                    <h3>Network requests have a purpose</h3>
                    <p>
                      The launcher contacts Microsoft, Minecraft, loader
                      metadata services, Modrinth, Eclipse Adoptium, and their
                      allowed download hosts when their features are used.
                    </p>
                  </div>
                </div>
              </>
            ) : category === "Advanced" ? (
              <>
                {MicrosoftSetup && draft.developer_mode && <Suspense fallback={null}><MicrosoftSetup/></Suspense>}
                <Button onClick={()=>setShowLogs(true)}>View Launcher Logs</Button>
                <Toggle
                  label="Detailed launcher logs"
                  description="Write Minecraft argument details to launcher logs with authentication secrets redacted."
                  value={draft.developer_mode}
                  onChange={(v) => patch({ developer_mode: v, ...(!v?{microsoft_development_override_enabled:false}:{}) })}
                />
                <Button
                  onClick={() =>
                    void app.run("Opening launcher logs", () =>
                      api("open_folder", { folder: "logs" }),
                    )
                  }
                >
                  <FolderOpen size={16} />
                  Open launcher logs
                </Button>
                <Note>
                  Java and JVM overrides are set per instance. Arbitrary startup
                  scripts and unsigned updates are not offered. SPUDZWARE service
                  sign-in uses its own account connection.
                </Note>
              </>
            ) : (
              <>
                <div className="about-brand">
                  <img src={logo} alt="SPUDZWARE" />
                  <div>
                    <h3>SPUDZWARE Launcher</h3>
                    <p>
                      Version {app.data?.version ?? launcherVersion} · {import.meta.env.DEV
                        ? "Development release"
                        : (app.data?.version ?? launcherVersion).includes("-") ? "Beta release" : "Stable release"}
                    </p>
                  </div>
                </div>
                <p>Minecraft. Mods. Modpacks. VR. One launcher.</p>
                <div className="about-stack">
                  <span>Tauri 2</span>
                  <span>Rust</span>
                  <span>React</span>
                  <span>Modrinth</span>
                </div>
                <LauncherUpdates/>
                <p className="subtle">
                  Minecraft is a trademark of Mojang Studios. SPUDZWARE is an
                  independent application.
                </p>
              </>
            )}
            {[
              "General",
              "Minecraft",
              "Downloads",
              "Accounts",
              "Privacy",
              "Advanced",
            ].includes(category) && (
              <div className="settings-save">
                <Button
                  variant="primary"
                  busy={busy}
                  onClick={() => void save()}
                >
                  <Save size={16} />
                  Save settings
                </Button>
              </div>
            )}
          </div>
        </div>
      </div>
    </>
  );
}
