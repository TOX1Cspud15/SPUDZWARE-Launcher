import { useEffect, useRef, useState } from "react";
import { listen } from "@tauri-apps/api/event";
import { CheckCircle2, Copy, ExternalLink, ShieldCheck } from "lucide-react";
import { api, errorMessage, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { Account, OperationTask } from "../lib/types";
import { Button, Loading, Modal, Note } from "./ui";
import { MinecraftAccount, AuthStages } from "./MinecraftAccount";
import { authProblem, accountReady, microsoftConnected } from "../lib/account-state";

interface Flow { user_code: string; verification_uri: string; expires_at: number; expires_in?: number; interval: number }
type Method = "choose" | "browser" | "device";
export function SignIn({ onClose }: { onClose: () => void }) {
  const app = useApp();
  const configuredId = app.settings.microsoft_development_override_enabled ? app.settings.microsoft_client_id.trim() : app.data?.microsoft_publisher?.clientId || "";
  const hasMicrosoftClientId = app.data?.microsoft_auth?.configured ?? (/^[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$/.test(configuredId) && configuredId !== "00000000-0000-0000-0000-000000000000");
  const canOpenSetup = import.meta.env.DEV && app.settings.developer_mode;
  const [method, setMethod] = useState<Method>("choose");
  const [flow, setFlow] = useState<Flow | null>(null), [error, setError] = useState("");
  const [done, setDone] = useState(false), [switching, setSwitching] = useState(false);
  const [committing, setCommitting] = useState(false);
  const [authorizing, setAuthorizing] = useState(false);
  const [account, setAccount] = useState<Account | null>(null);
  const [generation, setGeneration] = useState(0), [clock, setClock] = useState(Date.now());
  const [stage, setStage] = useState("Preparing secure sign-in…");
  const currentAttempt = useRef<string | null>(null);
  const pollTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const verificationInProgress = useRef(false);
  useEffect(() => {
    if (method === "choose") return;
    let active = true;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let stop: (() => void) | undefined;
    const attemptId = crypto.randomUUID();
    currentAttempt.current = attemptId;
    verificationInProgress.current = false;
    setCommitting(false); setAuthorizing(false); setError(""); setFlow(null); setStage("Preparing secure sign-in…");
    async function complete(result: {account?:Account}) {
      if (!active) return;
      if (!microsoftConnected(result.account)) { setError("Microsoft returned an invalid or expired account session. Please sign in again."); setCommitting(false); return; }
      setCommitting(false); setAccount(result.account ?? null); setDone(true);
      await app.reload();
    }
    function poll(interval: number, expiresAt: number) {
      timer = setTimeout(async () => {
        if (!active) return;
        if (Date.now() / 1000 >= expiresAt) {
          setError("Microsoft sign-in code expired.");
          void api("auth_cancel", { attemptId }).catch(() => {});
          return;
        }
        try {
          const result = await api<{ pending?: boolean; interval?: number; account?:Account }>("auth_poll", { attemptId });
          if (!active) return;
          if (result.pending) poll(result.interval ?? interval, expiresAt);
          else await complete(result);
        } catch (e) { if (active) { setCommitting(false); setError(Date.now() / 1000 >= expiresAt && !verificationInProgress.current ? "Microsoft sign-in code expired." : errorMessage(e)); } }
      }, interval * 1000);
      pollTimer.current = timer;
    }
    if (native()) void listen<{ topic: string; data: OperationTask & {attemptId?:string;committing?:boolean;authorizing?:boolean} }>("launcher-event", event => {
      if (!active) return;
      if (event.payload.topic === "task" && ["auth_browser_login", "auth_poll"].includes(event.payload.data.action)) setStage(event.payload.data.step);
      if (event.payload.topic === "microsoft-auth" && event.payload.data.attemptId === attemptId) {
        setCommitting(!!event.payload.data.committing); setStage(event.payload.data.step);
        if (event.payload.data.authorizing) { verificationInProgress.current = true; setAuthorizing(true); }
      }
    }).then(unlisten => { if (active) stop = unlisten; else unlisten(); }).catch(() => {});
    if (method === "browser") {
      void api<{account:Account}>("auth_browser_login", { attemptId }).then(complete).catch(e => { if (active) { setCommitting(false); setError(errorMessage(e)); } });
    } else {
      void api<Flow>("auth_begin", { attemptId }).then(value => {
        if (active) { setClock(Date.now()); setFlow(value); poll(value.interval, value.expires_at); }
      }).catch(e => { if (active) { setCommitting(false); setError(errorMessage(e)); } });
    }
    return () => {
      active = false; clearTimeout(timer); stop?.();
      if (pollTimer.current === timer) pollTimer.current = undefined;
      if (currentAttempt.current === attemptId) currentAttempt.current = null;
      void api("auth_cancel", { attemptId }).catch(() => {});
    };
  }, [method, generation]);
  useEffect(() => {
    if (!flow || done || error || authorizing || committing) return;
    const timer = setInterval(() => {
      const now = Date.now(); setClock(now);
      if (now / 1000 >= flow.expires_at && !verificationInProgress.current) {
        clearTimeout(pollTimer.current); pollTimer.current = undefined;
        setError("Microsoft sign-in code expired.");
        if (currentAttempt.current) void api("auth_cancel", { attemptId: currentAttempt.current }).catch(() => {});
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [flow, done, error, authorizing, committing]);
  const seconds = flow ? Math.max(0, Math.ceil(flow.expires_at - clock / 1000)) : 0;
  const countdown = `${Math.floor(seconds / 60).toString().padStart(2, "0")}:${(seconds % 60).toString().padStart(2, "0")}`;
  async function choose(value: Method) {
    if (switching || committing) return;
    setSwitching(true);
    try {
      if (currentAttempt.current) await api("auth_cancel", { attemptId: currentAttempt.current });
      setError(""); setDone(false); setMethod(value); setGeneration(n => n + 1); setClock(Date.now());
    } catch (e) { setError(errorMessage(e)); }
    finally { setSwitching(false); }
  }
  return <Modal
    title={done ? accountReady(account)?"Minecraft Java verified":"Microsoft connected" : method === "device" ? "Connect Microsoft Account" : "Your Minecraft. Your account."}
    kicker="MICROSOFT SIGN-IN" onClose={onClose} busy={committing}
    footer={<Button variant={done ? "primary" : "secondary"} disabled={committing} onClick={onClose}>{done ? "Continue" : "Cancel"}</Button>}
  >
    {done ? <MinecraftAccount account={account}/> : <>
      {error && <div className="auth-problem" role="alert"><h3>{authProblem(error).title}</h3><p>{authProblem(error).detail}</p><details><summary>View technical details</summary><p>{error}</p></details></div>}
      {method !== "choose" && !error && <AuthStages stage={stage}/>}
      {method === "choose" && !hasMicrosoftClientId ? <>
        <Note warning>Microsoft sign-in is unavailable in this launcher version.</Note>
        {canOpenSetup ? <Button variant="primary" className="full" onClick={() => { onClose(); app.navigate("settings", "Advanced"); }}>Open Microsoft Setup</Button> : <p className="dialog-intro">Check for a launcher update, then try signing in again.</p>}
      </> : method === "choose" ? <>
        <p className="dialog-intro">Sign in securely in your default browser. SPUDZWARE will check your Minecraft Java Edition account when you return.</p>
        <Button variant="primary" className="full" disabled={switching || committing} onClick={() => void choose("browser")}><ExternalLink size={17}/> Sign in with Microsoft</Button>
        <p className="subtle">Recommended · opens your default browser</p>
      </> : method === "browser" ? <>
        {!error && <Loading label={stage}/>}
        <p className="dialog-intro">Finish signing in on Microsoft’s website. Keep this window open; SPUDZWARE will receive the response automatically.</p>
      </> : (committing || authorizing) && !error ? <Loading label={stage}/> : !flow && !error ? <Loading label="Requesting a secure sign-in code…"/> : flow && !error ? <>
        <p className="dialog-intro">On your phone, tablet or computer open:</p>
        <span className="device-verification-uri">{flow.verification_uri}</span>
        <p className="dialog-intro">Then enter this Microsoft code:</p>
        <button className="device-code" title="Copy sign-in code" onClick={() => void navigator.clipboard.writeText(flow.user_code).then(() => app.notify("Sign-in code copied")).catch(e => app.notify(errorMessage(e), "error"))}>{flow.user_code}<Copy size={20}/></button>
        <Button variant="primary" className="full" onClick={() => void app.run("Opening Microsoft sign-in", () => api("open_url", { url: flow.verification_uri }))}>Open Microsoft sign-in<ExternalLink size={17}/></Button>
        <p className="waiting"><span className="pulse-dot"/>Waiting for Microsoft sign-in…</p>
        <p className="device-expiry">Expires in: <strong>{countdown}</strong></p>
      </> : null}
      {hasMicrosoftClientId && (method !== "device" ? <div className="signin-fallback"><p>Having trouble?</p><Button variant="ghost" disabled={switching || committing} onClick={() => void choose("device")}>Use Device Code Instead</Button></div> : <Button variant="ghost" disabled={switching || committing} onClick={() => void choose("choose")}>Use browser sign-in</Button>)}
      {error && method === "device" && <Button disabled={switching || committing} onClick={() => void choose("device")}>Generate New Code</Button>}
      {error && <Button disabled={switching || committing} onClick={() => void choose("choose")}>Try sign-in again</Button>}
      <Note><ShieldCheck size={18}/>Passwords stay with Microsoft. Refresh tokens are saved in your operating system’s credential store.</Note>
    </>}
  </Modal>;
}
