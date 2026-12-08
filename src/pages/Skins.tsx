import { useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../lib/api";
import type { Account } from "../lib/types";
import { Button, PageHeader } from "../components/ui";
import "./skins.css";

type Model = "classic" | "slim";
interface Skin { name: string; png: string; model: Model }
const libraryKey = "spudzware-skin-library-v1";

function readLibrary(): Skin[] {
  try {
    const data: unknown = JSON.parse(localStorage.getItem(libraryKey) ?? "[]");
    return Array.isArray(data) ? data.filter((s): s is Skin =>
      typeof s?.name === "string" && typeof s.png === "string" && /^[A-Za-z0-9+/=]{1,87384}$/.test(s.png) &&
      (s.model === "classic" || s.model === "slim")).slice(0, 24) : [];
  } catch {
    return [];
  }
}

function Preview({ skin, back = false }: { skin: Skin; back?: boolean }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const context = ref.current?.getContext("2d");
    if (!context) return;
    context.clearRect(0, 0, 16, 32);
    const image = new Image();
    image.onload = () => {
      const arm = skin.model === "slim" ? 3 : 4;
      const part = (x: number, y: number, width: number, height: number, depth: number,
        dx: number, dy: number, overlayX: number, overlayY: number) => {
        const offset = back ? 2 * depth + width : depth;
        context.drawImage(image, x + offset, y + depth, width, height, dx, dy, width, height);
        context.drawImage(image, overlayX + offset, overlayY + depth, width, height, dx, dy, width, height);
      };
      part(0, 0, 8, 8, 8, 4, 0, 32, 0);
      part(16, 16, 8, 12, 4, 4, 8, 16, 32);
      part(40, 16, arm, 12, 4, back ? 12 : 4 - arm, 8, 40, 32);
      part(32, 48, arm, 12, 4, back ? 4 - arm : 12, 8, 48, 48);
      part(0, 16, 4, 12, 4, back ? 8 : 4, 20, 0, 32);
      part(16, 48, 4, 12, 4, back ? 4 : 8, 20, 0, 48);
    };
    image.src = "data:image/png;base64," + skin.png;
    return () => { image.onload = null; };
  }, [skin, back]);
  return <canvas ref={ref} width={16} height={32} role="img" aria-label={skin.name + (back ? " back" : " front")} />;
}

export function Skins({ account, reload }: { account?: Account | null; reload: () => Promise<void> }) {
  const [library, setLibrary] = useState(readLibrary);
  const [defaults, setDefaults] = useState<Skin[] | null>(null);
  const [selected, setSelected] = useState<Skin | null>(() => readLibrary()[0] ?? null);
  const [model, setModel] = useState<Model>(selected?.model ?? "classic");
  const [back, setBack] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  useEffect(() => {
    let active = true;
    void api<Skin[]>("default_skins").then((skins) => {
      if (active) setDefaults(skins);
    }).catch(() => { if (active) setDefaults([]); });
    return () => { active = false; };
  }, []);

  function choose(skin: Skin) {
    setSelected(skin);
    setModel(skin.model);
    setMessage("");
    setError("");
  }

  async function upload(file: File) {
    setError("");
    try {
      if (file.size > 65536 || !file.name.toLowerCase().endsWith(".png"))
        throw new Error("Choose a skin PNG under 64 KB.");
      const bytes = new Uint8Array(await file.arrayBuffer());
      const view = new DataView(bytes.buffer);
      if (bytes.length < 24 || view.getUint32(0) !== 0x89504e47 ||
          view.getUint32(4) !== 0x0d0a1a0a || view.getUint32(16) !== 64 || view.getUint32(20) !== 64)
        throw new Error("Choose a 64 × 64 Minecraft skin PNG.");
      const png = btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(""));
      const image = new Image();
      image.src = "data:image/png;base64," + png;
      await image.decode();
      const skin: Skin = { name: file.name.slice(0, -4).slice(0, 80), png, model };
      const next = [skin, ...library.filter((saved) => saved.png !== png)];
      if (next.length > 24) throw new Error("Your skin library is full. Remove a saved skin first.");
      localStorage.setItem(libraryKey, JSON.stringify(next));
      setLibrary(next);
      choose(skin);
    } catch (e) {
      setError(errorMessage(e));
    }
  }

  function remove() {
    const next = library.filter((skin) => skin.png !== selected?.png);
    try {
      localStorage.setItem(libraryKey, JSON.stringify(next));
      setLibrary(next);
      setSelected(null);
      setMessage("");
      setError("");
    } catch (e) { setError(errorMessage(e)); }
  }

  async function apply() {
    if (!account || !selected || busy) return;
    setBusy(true);
    setMessage("");
    setError("");
    try {
      await api("apply_skin", { id: account.id, png: selected.png, model });
      await reload();
      setMessage("Skin applied to " + account.username + ".");
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  function cards(skins: Skin[]) {
    return skins.map((skin) => <button type="button" className="skin-card" key={skin.png}
      disabled={busy} aria-pressed={selected?.png === skin.png} onClick={() => choose(skin)}>
      <Preview skin={skin} /><span title={skin.name}>{skin.name}</span>
    </button>);
  }

  return <>
    <PageHeader kicker="JAVA EDITION" title="Skins" description="Choose an outfit for your Minecraft character." />
    <div className="skin-layout">
      <section className="skin-preview">
        {selected ? <Preview skin={{ ...selected, model }} back={back} /> : <p>Choose a skin to preview it here.</p>}
        {selected && <>
          <strong>{selected.name}</strong>
          <label>Arm model <select value={model} disabled={busy} onChange={(e) => setModel(e.target.value === "slim" ? "slim" : "classic")}>
            <option value="classic">Classic</option><option value="slim">Slim</option>
          </select></label>
          <Button onClick={() => setBack(!back)}>{back ? "Show front" : "Show back"}</Button>
          <Button variant="primary" busy={busy} disabled={!account?.java_owned} onClick={() => void apply()}>Apply skin</Button>
          {!account?.java_owned && <small>Connect a Minecraft Java account to apply a skin.</small>}
          {library.some((skin) => skin.png === selected.png) && <Button disabled={busy} onClick={remove}>Remove from library</Button>}
        </>}
        {error && <p role="alert">{error}</p>}
        {message && <p role="status">{message}</p>}
      </section>
      <div className="skin-library">
        <h2>My Skins</h2>
        <div className="skin-grid">
          <label className="skin-card skin-upload">Upload Skin
            <input type="file" accept="image/png,.png" disabled={busy} onChange={(e) => {
              const file = e.currentTarget.files?.[0];
              e.currentTarget.value = "";
              if (file) void upload(file);
            }} />
          </label>
          {cards(library)}
        </div>
        <h2>Default Skins</h2>
        {defaults === null ? <p>Loading default skins…</p> : defaults.length ?
          <div className="skin-grid">{cards(defaults)}</div> :
          <p>Install a recent Minecraft Java version to load the nine default skins.</p>}
      </div>
    </div>
  </>;
}
