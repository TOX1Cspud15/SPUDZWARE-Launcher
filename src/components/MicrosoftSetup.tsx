import { useEffect, useRef, useState } from "react";
import { api, errorMessage, native } from "../lib/api";
import { useApp } from "../lib/context";
import type { MicrosoftDiagnostics } from "../lib/types";
import { Button, Field, Modal, Note, Toggle } from "./ui";
import instructions from "../../MICROSOFT_PUBLISHER_SETUP.md?raw";

export function MicrosoftSetup() {
  const app = useApp();
  const [enabled, setEnabled] = useState(app.settings.microsoft_development_override_enabled);
  const [clientId, setClientId] = useState(app.settings.microsoft_client_id);
  const [authority, setAuthority] = useState(app.settings.microsoft_authority);
  const [status, setStatus] = useState<MicrosoftDiagnostics | undefined>(app.data?.microsoft_auth);
  const [error, setError] = useState("");
  const [testing, setTesting] = useState(false), [saving, setSaving] = useState(false);
  const [showInstructions, setShowInstructions] = useState(false);
  const attempt = useRef<string | null>(null);
  useEffect(() => {
    setEnabled(app.settings.microsoft_development_override_enabled);
    setClientId(app.settings.microsoft_client_id);
    setAuthority(app.settings.microsoft_authority);
    setStatus(app.data?.microsoft_auth);
  }, [app.settings, app.data?.microsoft_auth]);
  useEffect(() => () => {
    if (attempt.current) void api("auth_cancel", { attemptId: attempt.current }).catch(() => {});
    attempt.current = null;
  }, []);
  async function save(clear = false) {
    setSaving(true); setError("");
    try {
      const result = await api<MicrosoftDiagnostics>("microsoft_save_development_config", clear
        ? { enabled: false, clientId: "", authority: "consumers" }
        : { enabled, clientId, authority });
      setStatus(result);
      await app.reload();
      app.notify(clear ? "Development override cleared" : "Development configuration saved");
    } catch (e) { setError(errorMessage(e)); }
    finally { setSaving(false); }
  }
  async function test() {
    const attemptId = crypto.randomUUID();
    attempt.current = attemptId; setTesting(true); setError("");
    try {
      const result = await api<MicrosoftDiagnostics>("microsoft_test_configuration", { enabled, clientId, authority, attemptId });
      if (attempt.current === attemptId) setStatus(result);
    } catch (e) { if (attempt.current === attemptId) setError(errorMessage(e)); }
    finally { if (attempt.current === attemptId) { attempt.current = null; setTesting(false); } }
  }
  async function testStorage() {
    setTesting(true); setError("");
    try {
      await api("microsoft_storage_probe");
      setStatus(await api<MicrosoftDiagnostics>("microsoft_auth_diagnostics"));
      app.notify("Secure storage create/read/delete test passed; no account was used");
    } catch (e) {setError(errorMessage(e));}
    finally {setTesting(false);}
  }
  async function cancelTest() {
    const attemptId = attempt.current;
    if (!attemptId) return;
    try {
      await api("auth_cancel", { attemptId });
      if (attempt.current === attemptId) { attempt.current = null; setTesting(false); setError("Microsoft configuration test cancelled."); }
    } catch (e) { setError(errorMessage(e)); }
  }
  async function copyDiagnostics() {
    try {
      const safe = status ?? await api<MicrosoftDiagnostics>("microsoft_auth_diagnostics");
      await navigator.clipboard.writeText(JSON.stringify(safe, null, 2));
      app.notify("Safe Microsoft diagnostics copied");
    } catch (e) { setError(errorMessage(e)); }
  }
  const locked = testing || saving || !native();
  return <section className="microsoft-setup" aria-label="Microsoft Authentication Setup">
    <div className="microsoft-setup-heading"><div><span className="eyebrow">DEVELOPER</span><h3>Microsoft Authentication Setup</h3></div><span className={`status-tag ${status?.configured ? "ok" : "warning"}`}>{status?.configured ? "Configured" : "Not Configured"}</span></div>
    <p>Publisher configuration, development and diagnostics. Official releases include the public Client ID so players can sign in directly.</p>
    {error && <Note warning>{error}</Note>}
    <Toggle label="Enable development override" description="Use an explicitly saved development registration instead of the publisher build configuration." value={enabled} onChange={value => { if (!locked) setEnabled(value); }}/>
    <Field label="Application Client ID" hint={enabled ? "Your registered public Application (client) ID. No client secret is used." : "Publisher build configuration. Enable the override only for intentional development or testing."}>
      <input aria-label="Application Client ID" value={enabled ? clientId : status?.clientId ?? ""} disabled={!enabled || locked} onChange={e => setClientId(e.target.value.trim())} placeholder="Not configured"/>
    </Field>
    <Field label="Account Audience">
      <select aria-label="Account Audience" value={enabled ? authority : status?.authority ?? "consumers"} disabled={!enabled || locked} onChange={e => setAuthority(e.target.value as "consumers" | "common")}>
        <option value="consumers">Personal Microsoft Accounts</option><option value="common">Personal + Organization</option>
      </select>
    </Field>
    <dl className="microsoft-diagnostics" aria-label="Microsoft Authentication Diagnostics">
      <div><dt>Publisher Client ID</dt><dd>{status?.publisherClientId ?? "Not Configured"}</dd></div>
      <div><dt>Configuration source</dt><dd>{status?.source === "developmentOverride" ? "Development override" : status?.source === "publisher" ? "Publisher build" : "Not Configured"}</dd></div>
      <div><dt>Windows Redirect</dt><dd>{status?.windowsRedirect ?? "http://localhost"}</dd></div>
      <div><dt>Browser PKCE</dt><dd>{status?.test?.browserPkce ?? status?.browserPkce ?? "Not Ready"}</dd></div>
      <div><dt>Device Code</dt><dd>{status?.test?.deviceCode ?? status?.deviceCode ?? "Not Ready"}</dd></div>
      <div><dt>Public Client Flow</dt><dd>Required — enable in Microsoft</dd></div>
      <div><dt>Android Redirect</dt><dd>{status?.androidRedirect ?? "Not Configured"}</dd></div>
      <div><dt>Android Browser</dt><dd>{status?.androidBrowser ?? "Native adapter pending"}</dd></div>
      <div><dt>Quest Login</dt><dd>{status?.questLogin ?? "Device Code primary; native adapter pending"}</dd></div>
      <div><dt>Secure Token Storage</dt><dd>{status?.test?.secureTokenStorage ?? status?.secureTokenStorage ?? "Needs a native test"}</dd></div>
      <div><dt>Xbox Authentication</dt><dd>{status?.xboxAuthentication ?? "Needs live sign-in test"}</dd></div>
      <div><dt>Minecraft Authentication</dt><dd>{status?.test?.minecraftServices ?? status?.minecraftServices ?? "Needs Setup"}</dd></div>
      {Object.entries(status?.sessionStages?.results ?? {}).map(([stage, result]) => <div key={stage}><dt>{stage}</dt><dd>{result}</dd></div>)}
      {Object.entries(status?.restoreStages?.results ?? {}).filter(([, result]) => result !== "NOT RUN").map(([stage, result]) => <div key={`restore-${stage}`}><dt>Session restore · {stage}</dt><dd>{result}</dd></div>)}
    </dl>
    {status?.configurationError && <Note warning>{status.configurationError}</Note>}
    {status?.test && <Note warning={!status.test.passed}>{status.test.passed ? "Configuration test passed for Device Code and secure storage." : "Configuration test needs attention."} Browser redirect, Minecraft API access and ownership require a real sign-in.</Note>}
    <div className="microsoft-setup-actions">
      <Button disabled={locked} variant="primary" onClick={() => void save()}>Save Development Configuration</Button>
      <Button disabled={locked} busy={testing} onClick={() => void test()}>Test Configuration</Button>
      <Button disabled={locked} onClick={() => void testStorage()}>Test Secure Storage</Button>
      {testing && <Button onClick={() => void cancelTest()}>Cancel Test</Button>}
      <Button onClick={() => setShowInstructions(true)}>Open Setup Instructions</Button>
      <Button disabled={locked} onClick={() => void save(true)}>Clear Development Override</Button>
      <Button disabled={testing || saving || !native()} onClick={() => void copyDiagnostics()}>Copy Safe Diagnostics</Button>
    </div>
    <Note>The test makes one Microsoft Device Code request and tests a temporary OS credential entry. It never connects an account. Microsoft and SPUDZWARE account linking are separate systems.</Note>
    {showInstructions && <Modal title="Microsoft Publisher Setup" wide onClose={() => setShowInstructions(false)}><pre className="microsoft-setup-instructions">{instructions}</pre></Modal>}
  </section>;
}
