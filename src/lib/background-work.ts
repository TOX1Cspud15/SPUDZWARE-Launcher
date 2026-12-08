/** Opt-in UI scheduling only. Downloads, authentication and game tracking stay in the backend. */
let enabled = false;
const changed = "spudzware-background-policy";
export function backgroundOptimizationEnabled() { return enabled; }
export function configureBackgroundOptimization(value: boolean) {
  enabled = value;
  const update = () => {
    if (enabled && (document.visibilityState === "hidden" || !document.hasFocus()))
      document.documentElement.dataset.gameOptimizationIdle = "true";
    else delete document.documentElement.dataset.gameOptimizationIdle;
  };
  update();
  window.dispatchEvent(new Event(changed));
  document.addEventListener("visibilitychange", update);
  window.addEventListener("focus", update);
  window.addEventListener("blur", update);
  return () => {
    document.removeEventListener("visibilitychange", update);
    window.removeEventListener("focus", update);
    window.removeEventListener("blur", update);
    enabled = false;
    delete document.documentElement.dataset.gameOptimizationIdle;
    window.dispatchEvent(new Event(changed));
  };
}
export function startPanelPolling(task: () => Promise<void>, normalMs: number) {
  let stopped = false, busy = false, refreshPending = false;
  let timer: ReturnType<typeof setTimeout> | undefined;
  const hidden = () => document.visibilityState === "hidden";
  const delay = () => enabled && !document.hasFocus() ? Math.max(15000, normalMs) : normalMs;
  const schedule = () => {
    clearTimeout(timer);
    if (!stopped && !hidden()) timer = setTimeout(() => void tick(), delay());
  };
  const tick = async () => {
    clearTimeout(timer);
    if (stopped || hidden()) return;
    if (busy) { refreshPending = true; return; }
    busy = true;
    try { await task(); }
    finally {
      busy = false;
      if (refreshPending && !stopped && !hidden()) { refreshPending = false; void tick(); }
      else schedule();
    }
  };
  const resume = () => { if (!hidden()) void tick(); else clearTimeout(timer); };
  const policy = () => { if (enabled && !document.hasFocus()) schedule(); else resume(); };
  window.addEventListener("focus", resume);
  window.addEventListener("blur", policy);
  window.addEventListener(changed, policy);
  document.addEventListener("visibilitychange", resume);
  void tick();
  return () => {
    stopped = true; clearTimeout(timer);
    window.removeEventListener("focus", resume);
    window.removeEventListener("blur", policy);
    window.removeEventListener(changed, policy);
    document.removeEventListener("visibilitychange", resume);
  };
}
