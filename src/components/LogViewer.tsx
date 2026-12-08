import { startPanelPolling } from "../lib/background-work";
import { useEffect, useRef, useState } from "react";
import {
  ArrowDownToLine,
  Copy,
  Download,
  FolderOpen,
  Pause,
  Play,
  Search,
  ShieldCheck,
  Stethoscope,
} from "lucide-react";
import { api, saveFile } from "../lib/api";
import { useApp } from "../lib/context";
import type { Finding, Instance } from "../lib/types";
import { Button, Empty, Modal, Note } from "./ui";
export function LogViewer({ instance: i }: { instance: Instance }) {
  const app = useApp();
  const [log, setLog] = useState(""),
    [paused, setPaused] = useState(false),
    [scroll, setScroll] = useState(true),
    [query, setQuery] = useState(""),
    [severity, setSeverity] = useState("all"),
    [findings, setFindings] = useState<Finding[] | null>(null);
  const box = useRef<HTMLPreElement>(null);
  useEffect(() => {
    let active = true;
    async function update() {
      if (paused) return;
      try {
        const text = await api<string>("logs", { id: i.id });
        if (active) setLog(text);
      } catch (e) {
        if (active) app.notify(String(e), "error");
      }
    }
    const stop = startPanelPolling(update,1800);
    return () => {
      active = false;
      stop();
    };
  }, [i.id, paused]);
  useEffect(() => {
    if (scroll && box.current) box.current.scrollTop = box.current.scrollHeight;
  }, [log, scroll]);
  const filtered = log
    .split("\n")
    .filter(
      (line) =>
        line.toLowerCase().includes(query.toLowerCase()) &&
        (severity === "all" ||
          (severity === "error" && /ERROR|Exception|FATAL/.test(line)) ||
          (severity === "warning" && /WARN/.test(line)) ||
          (severity === "info" && /INFO/.test(line))),
    )
    .join("\n");
  async function doctor() {
    const result = await app.run("Reading crash patterns", () =>
      api<Finding[]>("doctor", { id: i.id }),
    );
    if (result) setFindings(result);
  }
  async function safe(restore: boolean) {
    if (
      !restore &&
      !(await app.confirm(
        "Prepare a safe-mode launch?",
        "All mod JARs in this instance will be disabled temporarily. A snapshot is created first. Launch normally after preparation, then restore mods here when finished.",
      ))
    )
      return;
    await app.run(
      restore ? "Restoring normal mod state" : "Preparing safe mode",
      () => api("safe_mode", { id: i.id, restore }),
      restore
        ? "Normal mod state restored"
        : "Mods temporarily disabled; the instance is ready for a safe-mode launch",
    );
  }
  async function save() {
    const path = await saveFile(`${i.name}-minecraft.log`, "log");
    if (path)
      await app.run(
        "Saving redacted log",
        () => api("export_logs", { id: i.id, path }),
        "Log saved",
      );
  }
  return (
    <>
      <div className="section-heading">
        <div>
          <h2>Every detail, in view.</h2>
          <p>Live game output. Authentication secrets are redacted.</p>
        </div>
        <div className="heading-actions">
          <Button onClick={() => void doctor()}>
            <Stethoscope size={16} />
            Crash Doctor
          </Button>
          <Button
            onClick={() =>
              void app.run("Opening log folder", () =>
                api("open_folder", { id: i.id, folder: "logs" }),
              )
            }
          >
            <FolderOpen size={16} />
            Open folder
          </Button>
        </div>
      </div>
      <div className="toolbar log-toolbar">
        <div className="search-field">
          <Search size={16} />
          <input
            aria-label="Search Minecraft logs"
            placeholder="Search logs…"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
        <select
          aria-label="Log severity"
          value={severity}
          onChange={(e) => setSeverity(e.target.value)}
        >
          <option value="all">All messages</option>
          <option value="info">Info</option>
          <option value="warning">Warnings</option>
          <option value="error">Errors & crashes</option>
        </select>
        <Button variant="ghost" onClick={() => setPaused(!paused)}>
          {paused ? <Play size={16} /> : <Pause size={16} />}
        </Button>
        <Button
          variant={scroll ? "secondary" : "ghost"}
          title="Toggle auto-scroll"
          onClick={() => setScroll(!scroll)}
        >
          <ArrowDownToLine size={16} />
        </Button>
        <Button
          variant="ghost"
          title="Copy displayed log"
          onClick={() =>
            void navigator.clipboard
              .writeText(filtered)
              .then(() => app.notify("Redacted log copied"))
          }
        >
          <Copy size={16} />
        </Button>
        <Button
          variant="ghost"
          title="Save complete redacted log"
          onClick={() => void save()}
        >
          <Download size={16} />
        </Button>
      </div>
      {log ? (
        <pre className="log-console" ref={box}>
          {filtered || "No messages match these filters."}
        </pre>
      ) : (
        <Empty
          title="This instance hasn’t spoken yet"
          detail="Launch Minecraft to see its actual console output here."
        />
      )}
      <div className="safe-mode-actions">
        <span>
          <ShieldCheck size={17} />
          Experiment without deleting mods.
        </span>
        <Button onClick={() => void safe(false)}>Prepare safe mode</Button>
        <Button onClick={() => void safe(true)}>Restore normal mods</Button>
      </div>
      {findings && (
        <Modal
          title="Let’s figure this out."
          kicker="SPUDZWARE CRASH DOCTOR"
          onClose={() => setFindings(null)}
          footer={<Button onClick={() => setFindings(null)}>Done</Button>}
        >
          <div className="heading-actions"><Button onClick={()=>{setFindings(null);app.navigate("instance",i.id,"mods");}}>Review mods</Button><Button onClick={()=>{setFindings(null);app.navigate("instance",i.id,"settings");}}>Java & memory settings</Button><Button onClick={()=>void save()}>Save redacted log</Button></div>
          <Note>
            These findings come from recognized log patterns. Mod conflicts and
            graphics failures can have more than one cause.
          </Note>
          <div className="doctor-findings">
            {findings.map((f, n) => (
              <div key={n}>
                <span className="badge">{f.confidence}</span>
                <h3>{f.title}</h3>
                <p>{f.detail}</p>{f.evidence&&<details><summary>Matching log lines</summary><pre>{f.evidence}</pre></details>}
              </div>
            ))}
          </div>
          <Button
            onClick={() =>
              void navigator.clipboard
                .writeText(
                  findings
                    .map((f) => `${f.confidence}: ${f.title}\n${f.detail}`)
                    .join("\n\n"),
                )
                .then(() => app.notify("Diagnostic notes copied"))
            }
          >
            <Copy size={15} />
            Copy diagnostic notes
          </Button>
        </Modal>
      )}
    </>
  );
}
