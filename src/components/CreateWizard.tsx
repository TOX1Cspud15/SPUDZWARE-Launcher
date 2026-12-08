import { useEffect, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  Box,
  Check,
  Download,
  Layers,
  Leaf,
  Plus,
  ShieldCheck,
} from "lucide-react";
import { api } from "../lib/api";
import { useApp } from "../lib/context";
import { minecraftVersionChannels } from "../lib/types";
import type { Instance, Loader, LoaderOption, Manifest, MinecraftVersionChannel } from "../lib/types";
import { Button, Field, Loading, Modal, Note } from "./ui";
export function CreateWizard({ onClose }: { onClose: () => void }) {
  const app = useApp();
  const [step, setStep] = useState(0),
    [manifest, setManifest] = useState<Manifest | null>(null),
    [error, setError] = useState(""),
    [mc, setMc] = useState(""),
    [channel, setChannel] = useState<MinecraftVersionChannel>("release"),
    [options, setOptions] = useState<LoaderOption[]>([]),
    [loader, setLoader] = useState<Loader>("vanilla"),
    [loaderVersion, setLoaderVersion] = useState(""),
    [name, setName] = useState("My Minecraft"),
    [ram, setRam] = useState(app.settings.default_ram_mb),
    [loading, setLoading] = useState(true);
  const max = Math.max(
    512,
    Math.min(65536, (app.data?.system.ram_mb ?? 8192) - 1536),
  );
  useEffect(() => {
    let alive = true;
    api<Manifest>("versions")
      .then((v) => {
        if (alive) {
          setManifest(v);
          setMc(v.latest.release);
        }
      })
      .catch((e) => alive && setError(String(e)))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, []);
  useEffect(() => {
    if (!mc) return;
    let alive = true;
    setLoading(true);
    setOptions([]);
    setLoader("vanilla");
    setLoaderVersion("");
    api<LoaderOption[]>("loaders", { minecraft: mc })
      .then((v) => alive && setOptions(v))
      .catch((e) => alive && setError(String(e)))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, [mc]);
  const create = () => {
    const payload = {
      name,
      minecraft: mc,
      loader,
      loader_version: loader === "vanilla" ? null : loaderVersion || null,
      ram_mb: ram,
      vr: false,
    };
    onClose();
    app.navigate("home");
    void app
      .run(
        `Creating ${name}`,
        () => api<Instance>("create_instance_draft", payload),
        "Instance created. Review Install to prepare its runtime.",
      )
      .then((i) => {
        if (i) {
          app.select(i.id);
          app.navigate("home", i.id);
        }
      });
  };
  const choices =
    manifest?.versions.filter((v) => v.type === channel) ?? [];
  return (
    <Modal
      title={
        ["Choose your Minecraft", "Make it yours", "Ready for your next world"][
          step
        ]
      }
      kicker="NEW INSTANCE"
      onClose={onClose}
      footer={
        <>
          <Button onClick={step ? () => setStep(step - 1) : onClose}>
            {step ? (
              <>
                <ArrowLeft size={16} />
                Back
              </>
            ) : (
              "Cancel"
            )}
          </Button>
          <Button
            variant="primary"
            disabled={
              !!error ||
              loading ||
              !mc ||
              !name.trim() ||
              ram < 512 ||
              ram > max
            }
            onClick={step < 2 ? () => setStep(step + 1) : create}
          >
            {step < 2 ? (
              <>
                Continue
                <ArrowRight size={16} />
              </>
            ) : (
              <>
                <Download size={17} />
                Create instance
              </>
            )}
          </Button>
        </>
      }
    >
      <div className="wizard-steps">
        {["Minecraft", "Configuration", "Review"].map((s, n) => (
          <span
            key={s}
            className={n === step ? "current" : n < step ? "done" : ""}
          >
            {n < step ? <Check size={13} /> : n + 1}
            <small>{s}</small>
          </span>
        ))}
      </div>
      {error ? (
        <Note warning>{error}</Note>
      ) : step === 0 ? (
        <>
          <div className="segment" role="group" aria-label="Minecraft version channel">
            {minecraftVersionChannels.map(({ id, label }) => (
              <button
                key={id}
                className={channel === id ? "active" : ""}
                aria-pressed={channel === id}
                disabled={!manifest?.versions.some((v) => v.type === id)}
                onClick={() => {
                  const first = manifest?.versions.find((v) => v.type === id);
                  if (!first) return;
                  setChannel(id);
                  setError("");
                  setMc(id === "release" ? manifest?.latest.release ?? first.id : first.id);
                }}
              >
                {label}
              </button>
            ))}
          </div>
          {loading && !manifest ? (
            <Loading label="Fetching official Minecraft versions…" />
          ) : (
            <Field label="Minecraft version">
              <select value={mc} onChange={(e) => setMc(e.target.value)}>
                {choices.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.id}
                    {v.id === manifest?.latest.release
                      ? " · Latest release"
                      : ""}
                  </option>
                ))}
              </select>
            </Field>
          )}
          <div className="field">
            <span>Mod loader</span>
            {loading ? (
              <Loading label="Checking available loaders…" />
            ) : (
              <div className="loader-options">
                {options.map((o) => (
                  <button
                    className={loader === o.loader ? "selected" : ""}
                    key={o.loader}
                    disabled={!o.supported}
                    title={o.reason}
                    onClick={() => {
                      setLoader(o.loader);
                      setLoaderVersion(
                        o.versions.find((v) => v.stable)?.version ??
                          o.versions[0]?.version ??
                          "",
                      );
                    }}
                  >
                    {o.loader === "vanilla" ? (
                      <Box size={22} />
                    ) : o.loader === "fabric" ? (
                      <Layers size={22} />
                    ) : (
                      <Leaf size={22} />
                    )}
                    <strong>{o.loader}</strong>
                    <small>
                      {o.loader === "vanilla"
                        ? "Pure Minecraft"
                        : o.supported ? "Ready for mods" : "Unavailable for this version"}
                    </small>
                    {loader === o.loader && <Check size={14} />}
                  </button>
                ))}
              </div>
            )}
          </div>
          {loader !== "vanilla" && (
            <Field label="Loader release">
              <select
                value={loaderVersion}
                onChange={(e) => setLoaderVersion(e.target.value)}
              >
                {options
                  .find((o) => o.loader === loader)
                  ?.versions.map((v) => (
                    <option key={v.version}>{v.version}</option>
                  ))}
              </select>
            </Field>
          )}
          <Note>
            Loader availability is checked against official releases for this Minecraft version.
          </Note>
        </>
      ) : step === 1 ? (
        <>
          <Field label="Instance name">
            <input
              data-autofocus
              value={name}
              maxLength={64}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>
          <Field
            label={`Memory · ${(ram / 1024).toFixed(1)} GB`}
            hint={
              app.data
                ? `${(app.data.system.ram_mb / 1024).toFixed(1)} GB system memory. Leave room for Windows and other applications.`
                : "System memory is detected in the desktop application."
            }
          >
            <input
              type="range"
              min={512}
              max={max}
              step={256}
              value={Math.min(ram, max)}
              onChange={(e) => setRam(Number(e.target.value))}
            />
            <div className="range-labels">
              <span>512 MB</span>
              <span>{(max / 1024).toFixed(1)} GB maximum</span>
            </div>
          </Field>
          <Note>
            Instances have separate mods, worlds, settings, and screenshots.
            Minecraft files are verified and shared through the download cache.
          </Note>
        </>
      ) : (
        <>
          <div className="review-instance">
            <div className="review-icon">
              <Box size={32} />
            </div>
            <div>
              <h3>{name}</h3>
              <p>
                Minecraft {mc} · <span className="loader-label">{loader}</span>
                {loaderVersion && ` ${loaderVersion}`}
              </p>
            </div>
          </div>
          <div className="review-list">
            <div>
              <span>Memory</span>
              <strong>{ram} MB</strong>
            </div>
            <div>
              <span>Installation</span>
              <strong>Official Minecraft files</strong>
            </div>
            <div>
              <span>Game directory</span>
              <strong>New isolated instance</strong>
            </div>
            <div>
              <span>Java</span>
              <strong>Required version detected from metadata</strong>
            </div>
          </div>
          <Note>
            <ShieldCheck size={16} /> Download progress is shown in Downloads.
            You can browse the launcher while installation continues.
          </Note>
        </>
      )}
    </Modal>
  );
}
