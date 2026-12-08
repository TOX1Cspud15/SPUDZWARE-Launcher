import { useState } from "react";
import { FolderOpen, Save, Trash2 } from "lucide-react";
import { api, pick } from "../lib/api";
import { useApp } from "../lib/context";
import type { Instance } from "../lib/types";
import { Button, Field, Note } from "./ui";
import { builtinArtwork, defaultArtwork } from "../lib/builtin-artwork";
import { instanceArtwork } from "./ContentImage";
export function InstanceSettings({ instance: i }: { instance: Instance }) {
  const app = useApp();
  const [imageBusy, setImageBusy] = useState(false);
  const [name, setName] = useState(i.name),
    [ram, setRam] = useState(i.ram_mb),
    [java, setJava] = useState(i.custom_java ?? ""),
    [args, setArgs] = useState(i.jvm_args.join("\n"));
  async function image(mode:string) {
    setImageBusy(true);
    try {
      const path=mode==="custom"?await pick("image"):null;
      if(mode==="custom"&&!path)return;
      await app.run("Saving instance profile image",()=>api("instance_image_set",{id:i.id,mode,path}),"Profile image saved");
    } catch(error) { app.notify(String(error),"error"); }
    finally { setImageBusy(false); }
  }
  async function save() {
    await app.run(
      "Saving instance settings",
      () =>
        api("save_instance", {
          id: i.id,
          name,
          ram_mb: ram,
          custom_java: java || null,
          jvm_args: args
            .split("\n")
            .map((s) => s.trim())
            .filter(Boolean),
        }),
      "Instance settings saved",
    );
  }
  async function remove() {
    if (
      await app.confirm(
        `Remove ${i.name}?`,
        "The full instance, including worlds, will be moved to a dated recovery folder under Backups. It will disappear from your library.",
        true,
      )
    ) {
      const done = await app.run(
        "Moving instance to recovery",
        async () => {
          await api("delete_instance", { id: i.id });
          return true;
        },
        "Instance moved to recovery",
      );
      if (done) app.navigate("library");
    }
  }
  return (
    <div className="instance-settings">
      <div className="settings-panel">
        <h2>Customize instance</h2>
        <p>
          Changes apply the next time Minecraft starts. Close it before editing.
        </p>
        <Field label="Instance image" hint="PNG, JPEG or WEBP · centered and copied into managed storage.">
          <div className="instance-image-preview" role="img" aria-label={`${i.name} current artwork`}
            style={{backgroundImage:`url("${instanceArtwork(i,app.data?.data_dir)}"),url("${defaultArtwork}")`}}/>
          <div className="builtin-artwork-grid" role="group" aria-label="Built-in instance artwork">
            {builtinArtwork.map(art => <button key={art.id} type="button" disabled={imageBusy}
              className="builtin-artwork-choice" aria-pressed={i.profile_image_mode===`builtin:${art.id}`}
              onClick={()=>void image(`builtin:${art.id}`)}>
              <img src={art.image} alt=""/><span>{art.label}</span>
            </button>)}
          </div>
          <div className="button-row"><Button disabled={imageBusy} onClick={()=>void image("custom")}>Upload image</Button><Button disabled={imageBusy||!i.pack_image} onClick={()=>void image("pack")}>Use modpack artwork</Button><Button disabled={imageBusy} onClick={()=>void image("reset")}>Reset to default</Button></div>
        </Field>
        <Field label="Instance name">
          <input
            value={name}
            maxLength={64}
            onChange={(e) => setName(e.target.value)}
          />
        </Field>
        <Field
          label="Memory allocation (MB)"
          hint={`Required Java: ${i.java_major}. System memory: ${app.data ? `${(app.data.system.ram_mb / 1024).toFixed(1)} GB` : "Detected in the desktop app"}.`}
        >
          <input
            type="number"
            min={512}
            step={256}
            value={ram}
            onChange={(e) => setRam(Number(e.target.value))}
          />
        </Field>
        <Field
          label="Custom Java executable"
          hint="Leave empty to select a matching installed runtime automatically."
        >
          <div className="input-with-button">
            <input
              value={java}
              placeholder="Automatic"
              onChange={(e) => setJava(e.target.value)}
            />
            <Button
              onClick={() =>
                void pick("java")
                  .then((path) => {
                    if (path) setJava(path);
                  })
                  .catch((e) => app.notify(String(e), "error"))
              }
            >
              <FolderOpen size={16} />
              Browse
            </Button>
          </div>
        </Field>
        <Field
          label="Custom JVM arguments"
          hint="One argument per line. Use the memory control for -Xms and -Xmx."
        >
          <textarea
            rows={4}
            value={args}
            onChange={(e) => setArgs(e.target.value)}
            placeholder="Optional advanced settings"
          />
        </Field>
        <Button variant="primary" onClick={() => void save()}>
          <Save size={16} />
          Save settings
        </Button>
      </div>
      <div className="settings-panel danger-zone">
        <h3>Make room for something new.</h3>
        <p>
          Removing an instance keeps its complete files in a recovery folder.
          You can open that folder from Settings → Storage.
        </p>
        <Button variant="danger" onClick={() => void remove()}>
          <Trash2 size={16} />
          Remove instance
        </Button>
      </div>
    </div>
  );
}
