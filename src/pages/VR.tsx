import { useEffect, useState } from "react";
import {
  ArrowUpRight,
  Check,
  Download,
  Headset,
  Monitor,
  Radio,
  ShieldCheck,
  Wifi,
} from "lucide-react";
import { api, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { Instance, VrOption, VrRuntime } from "../lib/types";
import {
  Button,
  Empty,
  Field,
  Loading,
  Modal,
  Note,
  PageHeader,
} from "../components/ui";
import { InstanceCard } from "../components/InstanceCard";
export function VR() {
  const app = useApp();
  const [options, setOptions] = useState<VrOption[]>([]),
    [loading, setLoading] = useState(false),
    [error, setError] = useState(""),
    [setup, setSetup] = useState(false),
    [choice, setChoice] = useState(""),
    [name, setName] = useState("My Minecraft VR"),
    [ram, setRam] = useState(
      Math.min(
        6144,
        app.data?.system.ram_mb
          ? Math.max(2048, app.data.system.ram_mb - 2048)
          : 6144,
      ),
    ),
    [runtime, setRuntime] = useState<VrRuntime | null>(app.data?.vr ?? null);
  const instances = app.data?.instances.filter((i) => i.vr) ?? [];
  useEffect(() => {
    if (!native()) return;
    let active = true;
    setLoading(true);
    api<VrOption[]>("vr_options")
      .then((v) => {
        if (active) {
          setOptions(v);
          setChoice(v[0]?.version_id ?? "");
        }
      })
      .catch((e) => active && setError(String(e)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, []);
  const selected = options.find((o) => o.version_id === choice);
  async function refresh() {
    const result = await app.run("Checking VR runtime processes", () =>
      api<VrRuntime>("vr_runtime"),
    );
    if (result) setRuntime(result);
  }
  function install() {
    if (!selected) return;
    setSetup(false);
    app.navigate("downloads");
    void app
      .run(
        "Setting up Minecraft VR",
        () =>
          api<Instance>("vr_create", {
            name,
            minecraft: selected.minecraft,
            version_id: selected.version_id,
            ram_mb: ram,
          }),
        "Your VR instance is installed",
      )
      .then((i) => {
        if (i) {
          app.select(i.id);
          app.navigate("instance", i.id);
        }
      });
  }
  return (
    <>
      <PageHeader
        kicker="SPUDZWARE VR · PCVR"
        title="Step inside your world."
        description="Same Minecraft. A completely different perspective."
      >
        <Button onClick={() => void refresh()}>
          <Radio size={16} />
          Refresh runtime status
        </Button>
      </PageHeader>
      <section className="vr-hero">
        <div>
          <span className="hero-eyebrow">
            <Headset size={17} />
            BEYOND THE SCREEN
          </span>
          <h2>
            A world you can
            <br />
            actually stand in.
          </h2>
          <p>
            Get a dedicated Minecraft VR instance, built around a compatible
            Vivecraft release. Your everyday worlds stay right where they are.
          </p>
          <Button
            variant="primary"
            className="play-button"
            onClick={() => setSetup(true)}
            disabled={loading || !options.length}
          >
            <Headset size={19} />
            Set up Minecraft VR
          </Button>
          <small>
            Compatible releases are checked live. No universal “latest version”
            promises.
          </small>
        </div>
        <div className="vr-headset">
          <div className="vr-orbit one" />
          <div className="vr-orbit two" />
          <Headset size={220} strokeWidth={0.65} />
          <span>
            YOUR WORLD.
            <br />
            ALL AROUND YOU.
          </span>
        </div>
      </section>
      <div className="runtime-grid">
        <div className="runtime-card">
          <span className="runtime-icon">
            <Monitor size={26} />
          </span>
          <div>
            <small>VR runtime</small>
            <h3>
              {runtime?.steamvr_running
                ? "SteamVR is running"
                : runtime?.steamvr_running===false
                  ? "SteamVR is not running"
                  : "Status not queried"}
            </h3>
            <p>
              {runtime?.meta_runtime_running
                ? "Meta runtime process also detected."
                : runtime?.meta_runtime_running===null ? "Runtime process detection was skipped or is unavailable." : "Start SteamVR before a VR launch."}
            </p>
          </div>
          <span
            className={`status-dot ${runtime?.steamvr_running ? "online" : "unknown"}`}
          />
        </div>
        <div className="runtime-card">
          <span className="runtime-icon">
            <Headset size={27} />
          </span>
          <div>
            <small>Headset & controllers</small>
            <h3>Verify in SteamVR</h3>
            <p>
              Runtime detection does not prove a headset is connected or
              tracking.
            </p>
          </div>
        </div>
      </div>
      <div className="vr-action-row">
        <Button
          onClick={() =>
            void app.run(
              "Starting SteamVR",
              () => api("start_steamvr"),
              "SteamVR launch requested",
            )
          }
        >
          <Monitor size={17} />
          Start SteamVR
        </Button>
        <Button
          variant="ghost"
          onClick={() =>
            void app.run("Opening Vivecraft instructions", () =>
              api("open_url", { url: "https://www.vivecraft.org/" }),
            )
          }
        >
          Vivecraft setup guide
          <ArrowUpRight size={16} />
        </Button>
      </div>
      <div className="section-heading">
        <div>
          <span className="eyebrow">READY FOR A NEW PERSPECTIVE</span>
          <h2>Your VR instances</h2>
        </div>
        {options.length > 0 && (
          <span className="badge purple">
            {options.length} compatible Minecraft releases
          </span>
        )}
      </div>
      {instances.length ? (
        <div className="instance-grid">
          {instances.map((i) => (
            <InstanceCard key={i.id} instance={i} />
          ))}
        </div>
      ) : (
        <Empty
          icon={<Headset size={34} />}
          title="Give Minecraft another dimension"
          detail="Create a separate VR setup with a compatible Fabric and Vivecraft combination."
          action={
            <Button
              onClick={() => setSetup(true)}
              disabled={loading || !options.length}
            >
              Review VR setup
              <ArrowUpRight size={16} />
            </Button>
          }
        />
      )}
      <div className="quest-note">
        <Headset size={25} />
        <div>
          <h3>Playing with a Meta Quest?</h3>
          <p>
            Connect it to your PC with Quest Link, Air Link, Steam Link, or
            another supported PCVR connection, then verify it in SteamVR.
            Standalone Quest Minecraft is a different setup; this desktop
            launcher installs PCVR instances.
          </p>
        </div>
        <span className="badge">PCVR</span>
      </div>
      {loading && (
        <Loading label="Checking Vivecraft’s published compatibility…" />
      )}
      {error && <Note warning>{error}</Note>}
      {!native() && (
        <Note>
          Open the desktop application to query current Vivecraft releases and
          installed runtime processes.
        </Note>
      )}
      {setup && (
        <Modal
          title="A new perspective, made simple."
          kicker="SPUDZWARE VR SETUP"
          onClose={() => setSetup(false)}
          footer={
            <>
              <Button onClick={() => setSetup(false)}>Cancel</Button>
              <Button
                variant="primary"
                disabled={!selected || !name.trim()}
                onClick={install}
              >
                <Download size={17} />
                Install VR instance
              </Button>
            </>
          }
        >
          <Field label="Compatible Vivecraft release">
            <select value={choice} onChange={(e) => setChoice(e.target.value)}>
              {options.map((o, n) => (
                <option key={`${o.version_id}-${n}`} value={o.version_id}>
                  {o.minecraft} · Vivecraft {o.version}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Instance name">
            <input
              value={name}
              maxLength={64}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>
          <Field
            label="Memory (MB)"
            hint="VR memory demand depends on your mods and graphics settings. Keep memory available for Windows and SteamVR."
          >
            <input
              type="number"
              min={512}
              step={256}
              value={ram}
              onChange={(e) => setRam(Number(e.target.value))}
            />
          </Field>
          {selected && (
            <div className="review-list">
              <div>
                <span>Minecraft</span>
                <strong>{selected.minecraft}</strong>
              </div>
              <div>
                <span>Mod loader</span>
                <strong>Fabric · compatible release</strong>
              </div>
              <div>
                <span>VR integration</span>
                <strong>Vivecraft {selected.version}</strong>
              </div>
              <div>
                <span>Required dependencies</span>
                <strong>Resolved from Vivecraft release metadata</strong>
              </div>
            </div>
          )}
          <Note>
            This action installs the selected Vivecraft release and its required
            dependencies in a new instance. Optional performance mods are not
            added automatically. SteamVR and a working PCVR connection are
            required to play.
          </Note>
        </Modal>
      )}
    </>
  );
}
