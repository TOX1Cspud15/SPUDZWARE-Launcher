import { useState } from "react";
import {
  ArrowUpRight,
  Copy,
  Globe2,
  Play,
  Plus,
  Star,
  Trash2,
} from "lucide-react";
import { api } from "../lib/api";
import { LocalHosting } from "../components/LocalHosting";
import { useApp } from "../lib/context";
import type { Server } from "../lib/types";
import {
  Button,
  Empty,
  Field,
  Modal,
  Note,
  PageHeader,
} from "../components/ui";
export function Servers() {
  const [tab,setTab]=useState<"saved"|"hosting">("saved");
  return <>
    <div className="hosting-tabs" role="tablist" aria-label="Server pages">
      <button role="tab" aria-selected={tab==="saved"} onClick={()=>setTab("saved")}>Saved Servers</button>
      <button role="tab" aria-selected={tab==="hosting"} onClick={()=>setTab("hosting")}>Local Hosting</button>
    </div>
    {tab==="saved"?<SavedServers/>:<><PageHeader kicker="BETTER TOGETHER" title="A world worth sharing." description="Your hardware. Your world. A SPUDZWARE address for your friends."/><LocalHosting/></>}
  </>;
}
function SavedServers() {
  const app = useApp();
  const [editing, setEditing] = useState<Server | null>(null);
  const servers = app.data?.servers ?? [];
  function add() {
    setEditing({
      id: crypto.randomUUID(),
      name: "",
      address: "",
      instance_id: app.selected?.id ?? "",
      notes: "",
      favorite: false,
    });
  }
  async function save() {
    if (!editing) return;
    const result = await app.run(
      "Saving server",
      () => api<Server>("save_server", editing),
      "Server saved",
    );
    if (result) setEditing(null);
  }
  async function remove(s: Server) {
    if (
      await app.confirm(
        "Remove this saved server?",
        `“${s.name}” will be removed from the launcher’s server list.`,
        true,
      )
    )
      await app.run(
        "Removing server",
        () => api("delete_server", { id: s.id }),
        "Saved server removed",
      );
  }
  return (
    <>
      <PageHeader
        kicker="BETTER TOGETHER"
        title="Your people. Your places."
        description="Pair a server with the right instance, and keep the details close."
      >
        <Button variant="primary" onClick={add}>
          <Plus size={16} />
          Add server
        </Button>
      </PageHeader>
      {servers.length ? (
        <div className="server-grid">
          {[...servers]
            .sort((a, b) => Number(b.favorite) - Number(a.favorite))
            .map((s) => {
              const instance = app.data?.instances.find(
                (i) => i.id === s.instance_id,
              );
              return (
                <article className="server-card" key={s.id}>
                  <div className="server-card-head">
                    <span>
                      <Globe2 size={27} />
                    </span>
                    <button
                      className={`icon-button ${s.favorite ? "active" : ""}`}
                      aria-label={`Favorite ${s.name}`}
                      onClick={() =>
                        void app.run("Saving server favorite", () =>
                          api("save_server", { ...s, favorite: !s.favorite }),
                        )
                      }
                    >
                      <Star
                        size={17}
                        fill={s.favorite ? "currentColor" : "none"}
                      />
                    </button>
                  </div>
                  <h2>{s.name}</h2>
                  <button
                    className="server-address"
                    onClick={() =>
                      void navigator.clipboard
                        .writeText(s.address)
                        .then(() => app.notify("Server address copied"))
                    }
                  >
                    {s.address}
                    <Copy size={14} />
                  </button>
                  {s.notes && <p>{s.notes}</p>}
                  <div className="server-instance">
                    <small>Launch with</small>
                    <strong>{instance?.name ?? "Instance was removed"}</strong>
                    <span>
                      {instance
                        ? `${instance.minecraft} / ${instance.loader}`
                        : ""}
                    </span>
                  </div>
                  <div className="server-actions">
                    <Button
                      variant="primary"
                      disabled={
                        !instance ||
                        instance.status !== "ready" ||
                        app.data?.running.includes(instance.id)
                      }
                      onClick={() =>
                        instance && void app.play(instance, false, s.address)
                      }
                    >
                      <Play size={16} fill="currentColor" />
                      Play
                    </Button>
                    <Button onClick={() => setEditing(s)}>Edit</Button>
                    <Button
                      variant="ghost"
                      title="Remove server"
                      onClick={() => void remove(s)}
                    >
                      <Trash2 size={16} />
                    </Button>
                  </div>
                </article>
              );
            })}
        </div>
      ) : (
        <Empty
          icon={<Globe2 size={32} />}
          title="A good world is better with friends"
          detail="Save a server address and associate it with an installed Minecraft instance."
          action={
            <Button variant="primary" onClick={add}>
              <Plus size={16} />
              Add your first server
            </Button>
          }
        />
      )}
      <Note>
        Recent Minecraft versions support Quick Play connections. Older clients
        open normally; use Multiplayer to connect. Server status and player
        counts are not inferred.
      </Note>
      {editing && (
        <Modal
          title={
            servers.some((s) => s.id === editing.id)
              ? "Keep the details close."
              : "Save a place to play."
          }
          kicker="MINECRAFT SERVER"
          onClose={() => setEditing(null)}
          footer={
            <>
              <Button onClick={() => setEditing(null)}>Cancel</Button>
              <Button
                variant="primary"
                disabled={
                  !editing.name.trim() ||
                  !editing.address.trim() ||
                  !editing.instance_id
                }
                onClick={() => void save()}
              >
                Save server
              </Button>
            </>
          }
        >
          <Field label="Server name">
            <input
              data-autofocus
              value={editing.name}
              maxLength={100}
              onChange={(e) => setEditing({ ...editing, name: e.target.value })}
              placeholder="Your server’s name"
            />
          </Field>
          <Field label="Address" hint="Domain or IP, with an optional port.">
            <input
              value={editing.address}
              onChange={(e) =>
                setEditing({ ...editing, address: e.target.value })
              }
              placeholder="play.example.net"
            />
          </Field>
          <Field label="Minecraft instance">
            <select
              value={editing.instance_id}
              onChange={(e) =>
                setEditing({ ...editing, instance_id: e.target.value })
              }
            >
              <option value="">Choose an instance</option>
              {app.data?.instances.map((i) => (
                <option value={i.id} key={i.id}>
                  {i.name} · {i.minecraft} / {i.loader}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Notes">
            <textarea
              value={editing.notes}
              rows={3}
              onChange={(e) =>
                setEditing({ ...editing, notes: e.target.value })
              }
            />
          </Field>
        </Modal>
      )}
    </>
  );
}
