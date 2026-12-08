import {latestInstall,installStatus} from "../lib/installation-state";
import {instanceArtwork} from "./ContentImage";
import {defaultArtwork} from "../lib/builtin-artwork";
import { Box, ChevronRight, Headset, Play, Star } from "lucide-react";
import { useApp } from "../lib/context";
import { api, imagePath, relative, duration } from "../lib/api";
import type { Instance } from "../lib/types";
import { OrganizeInstance } from "./OrganizeInstance";
import { desktopPreferences } from "../lib/desktop-library";
export function InstanceCard({ instance: i }: { instance: Instance }) {
  const app = useApp();
  const running = app.data?.running.includes(i.id);
  const task=latestInstall(app.data?.tasks??[],i.id);
  const background = instanceArtwork(i, app.data?.data_dir);
  const labels = desktopPreferences(app.data).instances[i.id];
  return (
    <article
      className="instance-card"
      onContextMenu={(e) => {
        e.preventDefault();
        app.navigate("instance", i.id);
      }}
    >
      <button
        className="instance-art"
        onClick={() => app.navigate("instance", i.id)}
        style={{
          backgroundImage: `linear-gradient(0deg,rgba(16,16,22,.75),transparent),url("${background}"),url("${defaultArtwork}")`,
        }}
        aria-label={`Open ${i.name}`}
      >
        <span className="instance-symbol">
          {i.vr ? <Headset size={23} /> : <Box size={23} />}
        </span>
        {i.vr && <span className="badge purple">PCVR</span>}
      </button>
      <OrganizeInstance instance={i}/>
      <button
        className={`favorite icon-button ${i.favorite ? "active" : ""}`}
        aria-label={i.favorite ? "Remove favorite" : "Favorite instance"}
        onClick={() =>
          void app.run("Saving favorite", () =>
            api("save_instance", { id: i.id, favorite: !i.favorite }),
          )
        }
      >
        <Star size={16} fill={i.favorite ? "currentColor" : "none"} />
      </button>
      <div className="instance-body">
        <button
          className="instance-name"
          onClick={() => app.navigate("instance", i.id)}
        >
          {i.name}
          <ChevronRight size={16} />
        </button>
        <div className="metadata">
          <span>{i.minecraft}</span>
          <span className="loader-label">{i.loader}</span>
          <span>
            {i.mods.filter((m) => m.enabled && m.kind === "mod").length} mods
          </span>
        </div>
        {(labels?.group || labels?.tags.length > 0) && <div className="instance-labels" aria-label="Group and tags">{labels.group && <span className="group-label">{labels.group}</span>}{labels.tags.slice(0, 3).map(tag => <span key={tag}>#{tag}</span>)}{labels.tags.length > 3 && <span title={labels.tags.slice(3).join(", ")}>+{labels.tags.length - 3}</span>}</div>}
        <div className="instance-footer">
          <small>
            {running
              ? "Running"
              : task&&task.status!=="complete"?installStatus(task):i.status === "ready" ? relative(i.last_played) : i.status.replaceAll("_"," ").toUpperCase()}
            {i.playtime_seconds > 0 && ` · ${duration(i.playtime_seconds)}`}
          </small>
          <button
            className="mini-play"
            disabled={running || i.status !== "ready"}
            onClick={() => void app.play(i)}
            aria-label={`Play ${i.name}`}
          >
            <Play size={15} fill="currentColor" />
          </button>
        </div>
      </div>
    </article>
  );
}
