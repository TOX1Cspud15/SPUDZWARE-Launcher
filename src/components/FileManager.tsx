import {ContentImage} from "./ContentImage";
import { useEffect, useState } from "react";
import {
  ArrowUpRight,
  Camera,
  Copy,
  Download,
  FolderOpen,
  Image,
  Map,
  MoreHorizontal,
  ShieldCheck,
  Trash2,
} from "lucide-react";
import { api, bytes, formatDate, imagePath, saveFile } from "../lib/api";
import { useApp } from "../lib/context";
import type { FileItem, Instance } from "../lib/types";
import { Button, Empty, Loading, Modal, Note } from "./ui";
export function FileManager({
  instance: i,
  kind,
}: {
  instance: Instance;
  kind: "worlds" | "screenshots" | "resourcepack" | "shader";
}) {
  const app = useApp();
  useEffect(()=>{if(kind==="resourcepack"||kind==="shader")void api("content_artwork_refresh",{id:i.id}).then(()=>app.reload()).catch(()=>{});},[i.id,kind]);
  const [items, setItems] = useState<FileItem[]>([]),
    [loading, setLoading] = useState(true),
    [preview, setPreview] = useState<FileItem | null>(null),
    [refresh, setRefresh] = useState(0);
  useEffect(() => {
    let alive = true;
    setLoading(true);
    api<FileItem[]>("files", { id: i.id, kind })
      .then((v) => alive && setItems(v))
      .catch((e) => alive && app.notify(String(e), "error"))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, [i.id, kind, refresh, app.jobs.length]);
  const folder =
    kind === "worlds"
      ? "saves"
      : kind === "screenshots"
        ? "screenshots"
        : kind === "shader"
          ? "shaderpacks"
          : "resourcepacks";
  async function world(file: FileItem, action: string) {
    if (
      action === "delete" &&
      !(await app.confirm(
        "Delete this world?",
        `“${file.name}” will be backed up before its world folder is deleted. Close Minecraft first.`,
        true,
      ))
    )
      return;
    let path: string | null = null;
    if (action === "export") {
      path = await saveFile(`${file.name}.zip`, "zip");
      if (!path) return;
    }
    const result = await app.run(
      `${action === "delete" ? "Backing up and deleting" : action === "duplicate" ? "Duplicating" : action === "export" ? "Exporting" : "Backing up"} ${file.name}`,
      () => api("world_action", { id: i.id, name: file.name, action, path }),
      action === "delete"
        ? "World backed up and deleted"
        : action === "duplicate"
          ? "World duplicated"
          : action === "export"
            ? "World exported"
            : "World backup saved",
    );
    if (result !== null || action === "delete") setRefresh((n) => n + 1);
  }
  async function screenshot(file: FileItem, action: string) {
    if (
      action === "delete" &&
      !(await app.confirm(
        "Remove this screenshot?",
        `“${file.name}” will be moved into the instance’s recovery folder.`,
        true,
      ))
    )
      return;
    const path = action === "save" ? await saveFile(file.name, "png") : null;
    if (action === "save" && !path) return;
    await app.run(
      action === "background"
        ? "Setting instance artwork"
        : action === "save"
          ? "Saving screenshot"
          : "Removing screenshot",
      () =>
        api("screenshot_action", { id: i.id, name: file.name, action, path }),
      action === "background"
        ? "Instance artwork updated"
        : action === "save"
          ? "Screenshot saved"
          : "Screenshot moved to recovery",
    );
    setPreview(null);
    setRefresh((n) => n + 1);
  }
  return (
    <>
      <div className="section-heading">
        <div>
          <h2>
            {kind === "worlds"
              ? "Your worlds"
              : kind === "screenshots"
                ? "Captured moments"
                : kind === "shader"
                  ? "Installed shaders"
                  : "Resource pack files"}
          </h2>
          <p>
            {kind === "worlds"
              ? "Each folder belongs only to this instance."
              : kind === "screenshots"
                ? "Made in Minecraft. Saved here."
                : "Download compatible packs in Discover, or import a local ZIP."}
          </p>
        </div>
        <Button
          onClick={() =>
            void app.run("Opening game folder", () =>
              api("open_folder", { id: i.id, folder }),
            )
          }
        >
          <FolderOpen size={16} />
          Open folder
        </Button>
      </div>
      {(kind === "resourcepack" || kind === "shader") && (
        <Note>
          Manage installation and file availability in Mods. Enable and order
          resource packs, and select a shader, inside Minecraft’s own menus.{" "}
          {kind === "shader"
            ? "A compatible shader loader such as Iris is also required."
            : ""}
        </Note>
      )}
      {loading ? (
        <Loading label="Reading instance files…" />
      ) : !items.length ? (
        <Empty
          icon={
            kind === "worlds" ? (
              <Map size={31} />
            ) : kind === "screenshots" ? (
              <Camera size={31} />
            ) : (
              <Image size={31} />
            )
          }
          title={
            kind === "worlds"
              ? "Your next story starts in Minecraft"
              : kind === "screenshots"
                ? "Your best moments belong here"
                : "No packs installed yet"
          }
          detail={
            kind === "worlds"
              ? "Play the instance and create a world. Its real save folder will appear here."
              : kind === "screenshots"
                ? "Press F2 in Minecraft. Screenshots appear in this instance’s gallery."
                : "Find a compatible pack in Discover or import one through Mods."
          }
        />
      ) : kind === "screenshots" ? (
        <div className="screenshot-grid">
          {items.map((file) => (
            <button key={file.name} onClick={() => setPreview(file)}>
              <img
                src={imagePath(file.path)}
                alt={`Minecraft screenshot ${file.name}`}
                loading="lazy"
              />
              <span>
                {file.name}
                <small>{formatDate(file.modified)}</small>
              </span>
            </button>
          ))}
        </div>
      ) : (
        <div className="file-list">
          {items.map((file) => (
            <div key={file.name}>
              <div className="world-thumb">
                {file.thumbnail ? (
                  <img src={imagePath(file.thumbnail)} alt="" />
                ) : kind === "worlds" ? (
                  <Map size={25} />
                ) : (
                  <ContentImage name={file.name} path={i.mods.find(m=>m.filename===file.name.replace(/\.disabled$/,""))?.image_path}/>
                )}
              </div>
              <span>
                <strong>{file.name}</strong>
                <small>
                  {bytes(file.size)} · Modified {formatDate(file.modified)}
                </small>
              </span>
              {kind === "worlds" ? (
                <div className="file-actions">
                  <Button
                    variant="ghost"
                    title="Create world backup"
                    onClick={() => void world(file, "backup")}
                  >
                    <ShieldCheck size={17} />
                  </Button>
                  <Button
                    variant="ghost"
                    title="Duplicate world"
                    onClick={() => void world(file, "duplicate")}
                  >
                    <Copy size={17} />
                  </Button>
                  <Button
                    variant="ghost"
                    title="Export world"
                    onClick={() => void world(file, "export")}
                  >
                    <Download size={17} />
                  </Button>
                  <Button
                    variant="ghost"
                    title="Delete world after backup"
                    onClick={() => void world(file, "delete")}
                  >
                    <Trash2 size={17} />
                  </Button>
                </div>
              ) : (
                <span className="badge">
                  {file.name.endsWith(".disabled")
                    ? "Disabled file"
                    : "Available to Minecraft"}
                </span>
              )}
            </div>
          ))}
        </div>
      )}
      {preview && (
        <Modal
          title="A moment worth keeping."
          kicker={preview.name}
          wide
          onClose={() => setPreview(null)}
          footer={
            <>
              <Button
                onClick={() => void screenshot(preview, "delete")}
                variant="danger"
              >
                <Trash2 size={15} />
                Remove
              </Button>
              <Button onClick={() => void screenshot(preview, "background")}>
                <Image size={15} />
                Use as background
              </Button>
              <Button
                variant="primary"
                onClick={() => void screenshot(preview, "save")}
              >
                <Download size={15} />
                Save as
              </Button>
            </>
          }
        >
          <img
            className="screenshot-preview"
            src={imagePath(preview.path)}
            alt={preview.name}
          />
          <p className="subtle">
            {i.name} · Minecraft {i.minecraft} · {formatDate(preview.modified)}
          </p>
        </Modal>
      )}
    </>
  );
}
