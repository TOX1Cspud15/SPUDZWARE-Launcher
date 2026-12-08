import { Check, Download, PackageCheck } from "lucide-react";
import { useRef, useState } from "react";
import { api, bytes } from "../lib/api";
import { useApp } from "../lib/context";
import type { Instance, ModPlan } from "../lib/types";
import { Button, Modal, Note } from "./ui";
export function ModReview({
  plan,
  onClose,
  onInstalled,
}: {
  plan: ModPlan;
  onClose: () => void;
  onInstalled?: (instance: Instance) => void;
}) {
  const app = useApp();
  const instance = app.data?.instances.find((i) => i.id === plan.instance_id);
  const [busy,setBusy] = useState(false), [failed,setFailed] = useState(false);
  const installing = useRef(false);
  const install = async () => {
    if (installing.current) return;
    installing.current = true;setBusy(true);setFailed(false);
    try {
      const instance = await app.run(
        `Installing ${plan.items.length} file${plan.items.length === 1 ? "" : "s"}`,
        () => api<Instance>("install_mod_plan", plan),
        "Mods installed",
      );
      if (instance) {
        if (onInstalled) onInstalled(instance);
        else onClose();
      } else setFailed(true);
    } finally { installing.current = false;setBusy(false); }
  };
  return (
    <Modal
      title="Review changes before installing"
      kicker="INSTALLATION REVIEW"
      onClose={onClose}
      busy={busy}
      footer={
        <>
          <Button disabled={busy} onClick={onClose}>Cancel</Button>
          <Button variant="primary" busy={busy} onClick={() => void install()}>
            <Download size={16} />
            {busy ? "Installing…" : <>Install{" "}
            {plan.items.length === 1
              ? "file"
              : `all ${plan.items.length} files`}</>}
          </Button>
        </>
      }
    >
      <p className="dialog-intro">
        Install into{" "}
        <strong>{instance?.name ?? "the selected instance"}</strong>. Required
        dependencies are included in this review.
      </p>
      {busy && <p role="status">Downloading and installing the reviewed files. This review will update when installation finishes.</p>}
      {failed && <Note warning>Installation didn’t finish. Check the error message, then retry or cancel.</Note>}
      <div className="plan-list">
        {plan.items.map((item) => (
          <div key={item.version.id}>
            <div className="plan-icon">
              {item.dependency ? (
                <PackageCheck size={20} />
              ) : (
                <Download size={20} />
              )}
            </div>
            <span>
              <strong>{item.name}</strong>
              <small>
                {item.version.version_number} ·{" "}
                {item.dependency ? "Required dependency" : "Selected project"}
              </small>
            </span>
            <span className="plan-size">
              {bytes(
                item.version.files.find((f) => f.primary)?.size ??
                  item.version.files[0]?.size ??
                  0,
              )}
            </span>
            <Check size={17} />
          </div>
        ))}
      </div>
      <div className="review-list">
        <div><span>Compatibility</span><strong>Minecraft {instance?.minecraft} · {instance?.loader}</strong></div>
        {plan.items.map(item=>{const old=instance?.mods.find(m=>m.project_id===item.version.project_id);return <div key={item.version.id}><span>{old?"Update":"Add dependency / mod"}: {item.name}</span><strong>{old?`${old.version} → `:""}{item.version.version_number}</strong></div>;})}
        <div>
          <span>Download size</span>
          <strong>{bytes(plan.bytes)}</strong>
        </div>
        <div>
          <span>Recovery</span>
          <strong>Automatic snapshot before changes</strong>
        </div>
      </div>
      {plan.warnings.map((warning, n) => (
        <Note key={n} warning>
          {warning}
        </Note>
      ))}
      <Note>
        The exact release list is checked again before installation. If a
        dependency changes, you’ll be asked to review the new plan.
      </Note>
    </Modal>
  );
}
