import { startPanelPolling } from "../lib/background-work";
import {
  Box,
  Check,
  ChevronDown,
  LoaderCircle,
  TriangleAlert,
} from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../lib/api";
import { useApp } from "../lib/context";
import { Button, Modal } from "./ui";

/** Backend-emitted steps only. No synthetic timers, file progress or assumed checks. */
export function LaunchPreparation({
  instanceId,
  name,
  failed,
  started = false,
  excludedTaskIds = [],
  onClose,
}: {
  instanceId: string;
  name: string;
  failed: boolean;
  started?: boolean;
  excludedTaskIds?: string[];
  onClose: () => void;
}) {
  const app = useApp();
  const [consoleText, setConsoleText] = useState(""),
    [consoleError, setConsoleError] = useState(""),
    [running, setRunning] = useState(true),
    [windowOpened, setWindowOpened] = useState(false);
  const [detailsOpen, setDetailsOpen] = useState(false);
  const consoleBox = useRef<HTMLPreElement>(null);
  useEffect(()=>{setWindowOpened(false);setRunning(true);},[instanceId,started]);
  useEffect(() => {
    if (!started) return;
    let active = true,
      inFlight = false;
    const update = async () => {
      if (inFlight) return;
      inFlight = true;
      try {
        const value = await api<{ running: boolean; windowVisible?:boolean|null; log: string }>(
          "launch_progress",
          { id: instanceId, include_log: detailsOpen },
        );
        if (active) {
          setRunning(value.running);
          if(value.running&&value.windowVisible===true)setWindowOpened(true);
          if (detailsOpen)
            setConsoleText(value.log.split("\n").slice(-80).join("\n"));
          setConsoleError("");
        }
      } catch (error) {
        if (active) setConsoleError(errorMessage(error));
      } finally {
        inFlight = false;
      }
    };
    const stop = startPanelPolling(update,1000);
    return () => {
      active = false;
      stop();
    };
  }, [instanceId, started, detailsOpen]);
  useEffect(() => {
    if (consoleBox.current)
      consoleBox.current.scrollTop = consoleBox.current.scrollHeight;
  }, [consoleText]);
  const task = app.data?.tasks.find(
    (t) =>
      t.action === "launch" &&
      t.instance_id === instanceId &&
      !excludedTaskIds.includes(t.id),
  );
  const steps = [...new Set(task?.steps ?? [])];
  const broken =
    failed || task?.status === "failed" || task?.status === "cancelled";
  const gameOpened=started&&running&&windowOpened;
  const active = !broken && !gameOpened && (!started || running);
  return (
    <Modal
      title={
        broken
          ? "Minecraft couldn’t start"
          : started
            ? running
              ? gameOpened ? "Minecraft started" : "Minecraft is starting"
              : "Minecraft has closed"
            : "Preparing Minecraft"
      }
      kicker={name}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>
            {started ? "Hide progress" : "Hide preparation"}
          </Button>
          <Button
            onClick={() => {
              onClose();
              app.navigate(
                started ? "instance" : "downloads",
                started ? instanceId : undefined,
                started ? "logs" : undefined,
              );
            }}
          >
            {started ? "Open game logs" : "View downloads & details"}
          </Button>
        </>
      }
    >
      <div
        className={`launch-preparation launch-clean ${broken ? "has-error" : ""}`}
      >
        <div className="launch-emblem" aria-hidden="true">
          {broken ? <TriangleAlert size={34} /> : gameOpened ? <Check size={38}/> : <Box size={38} />}
        </div>
        <div role="status" aria-live="polite" className="launch-status">
          <h3>
            {broken
              ? "Let’s check what happened."
              : started
                ? running
                  ? gameOpened ? "Minecraft started" : "Opening Minecraft…"
                  : "Your game session has ended."
                : "Getting your game ready…"}
          </h3>
          <p>
            {broken
              ? "Your worlds and instance files are preserved. Open Details for the error."
              : started
                ? running
                  ? gameOpened ? "Your Minecraft window is open. Loading may continue in the game." : "Minecraft opens in its own window. You can hide this panel at any time."
                  : "You can close this panel and return to the launcher."
                : task?.step || "Preparing this launch…"}
          </p>
        </div>
        <div className="launch-phases" aria-label="Launch stages">
          <span className={started ? "is-complete" : "is-current"}>
            {started ? (
              <Check size={15} />
            ) : (
              <LoaderCircle size={15} className={active ? "spin" : ""} />
            )}
            Prepare
          </span>
          <span className={gameOpened ? "is-complete" : started ? "is-current" : ""}>
            {gameOpened ? <Check size={15}/> : started && active ? (
              <LoaderCircle size={15} className="spin" />
            ) : (
              <span className="launch-phase-dot" />
            )}
            Open game
          </span>
        </div>
        {active &&
          (!started && typeof task?.total === "number" && task.total > 0 ? (
            <div className="launch-file-progress">
              <progress
                max={task.total}
                value={task.completed}
                aria-label="Current file check progress"
              />
              <small>
                {task.completed.toLocaleString()} /{" "}
                {task.total.toLocaleString()} {task.unit || "files"}
              </small>
            </div>
          ) : (
            <div className="launch-activity" aria-hidden="true">
              <span />
            </div>
          ))}
        <button
          className="launch-details-toggle"
          aria-expanded={detailsOpen}
          aria-controls="launch-technical-details"
          onClick={() => setDetailsOpen((v) => !v)}
        >
          <ChevronDown size={15} />
          {detailsOpen ? "Hide details" : "Details"}
        </button>
        {detailsOpen && (
          <div
            id="launch-technical-details"
            className="launch-technical-details"
          >
            {!started && steps.length > 0 && (
              <ol>
                {steps.map((step, index) => (
                  <li key={step}>
                    {!broken && index < steps.length - 1 ? (
                      <Check size={15} />
                    ) : (
                      <span className="status-dot" />
                    )}
                    {step}
                  </li>
                ))}
              </ol>
            )}
            {started && (
              <pre
                ref={consoleBox}
                aria-label="Live Minecraft loading messages"
              >
                {consoleText ||
                  "Waiting for Minecraft’s first loading message…"}
              </pre>
            )}
            {consoleError && <p>{consoleError}</p>}
            {broken && task?.error && <pre>{task.error}</pre>}
          </div>
        )}
      </div>
    </Modal>
  );
}
