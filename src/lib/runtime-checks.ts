const pending = new Map<string, Promise<unknown>>();
export function runtimeCheck<T>(key: string, check: () => Promise<T>, timeoutMs = 95_000): Promise<T> {
  const active = pending.get(key);
  if (active) return active as Promise<T>;
  const work = Promise.resolve().then(check);
  let timer: ReturnType<typeof setTimeout>;
  const visible = new Promise<T>((resolve, reject) => {
    timer = setTimeout(() => reject(new Error("Checking took too long. Your installation is kept. Check that the drive is responding, then try again.")), timeoutMs);
    void work.then(resolve, reject);
  });
  pending.set(key, visible);
  const clear = () => {
    clearTimeout(timer);
    if (pending.get(key) === visible) pending.delete(key);
  };
  // A display timeout does not cancel disk I/O. Do not queue another worker until it finishes.
  void work.then(clear, clear);
  return visible;
}

export function readinessAction(status: string, failed = false): string | null {
  if (status === "JAVA REQUIRED") return "JAVA SETTINGS";
  if (status === "MODS NEED ATTENTION") return "REVIEW MODS";
  if (status === "CHECK TIMED OUT" || status === "CHECK REQUIRED" || failed) return "CHECK AGAIN";
  return null;
}
