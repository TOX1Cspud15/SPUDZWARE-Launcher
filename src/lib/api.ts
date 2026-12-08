import { invoke, convertFileSrc } from "@tauri-apps/api/core";
import { open, save } from "@tauri-apps/plugin-dialog";
export const native = () =>
  typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
export async function api<T>(
  action: string,
  payload: unknown = {},
): Promise<T> {
  if (!native())
    throw new Error(
      "Open the desktop application to use Minecraft, downloads, accounts, and local files. The browser view is for interface development.",
    );
  return invoke<T>("dispatch", { request: { action, payload } });
}
export async function pick(
  kind: "upload" | "pack" | "mod" | "resourcepack" | "shader" | "java" | "image",
): Promise<string | null> {
  if (!native())
    throw new Error("File selection requires the desktop application.");
  const value = await open({
    multiple: false,
    directory: false,
    filters:
      kind === "java"
        ? undefined
        : [
            {
              name:
                kind === "image" ? "Profile image" : kind === "upload" ? "Mods and modpacks" : kind === "pack"
                  ? "Minecraft modpack"
                  : kind === "mod"
                    ? "Minecraft mod"
                    : "Minecraft pack",
              extensions:
                kind === "image" ? ["png", "jpg", "jpeg", "webp"] : kind === "upload" ? ["jar", "zip", "mrpack", "spw"] : kind === "pack"
                  ? ["spw", "mrpack", "zip"]
                  : kind === "mod"
                    ? ["jar"]
                    : ["zip"],
            },
          ],
  });
  return typeof value === "string" ? value : null;
}
export async function saveFile(
  name: string,
  extension: string,
): Promise<string | null> {
  if (!native())
    throw new Error("Saving files requires the desktop application.");
  return save({
    defaultPath: name,
    filters: [{ name: extension.toUpperCase(), extensions: [extension] }],
  });
}
export function imagePath(path: string) {
  return native() ? convertFileSrc(path) : "";
}
export function bytes(value: number) {
  if (value < 1024) return `${value} B`;
  const unit = Math.min(Math.floor(Math.log(value) / Math.log(1024)), 4);
  return `${(value / 1024 ** unit).toFixed(unit >= 2 ? 1 : 0)} ${["B", "KB", "MB", "GB", "TB"][unit]}`;
}
export const compact = (n: number) =>
  new Intl.NumberFormat("en", {
    notation: "compact",
    maximumFractionDigits: 1,
  }).format(n);
export function duration(seconds: number) {
  if (seconds < 60) return "Less than a minute";
  const minutes = Math.floor(seconds / 60);
  return minutes >= 60
    ? `${Math.floor(minutes / 60)}h ${minutes % 60}m`
    : `${minutes}m`;
}
export function relative(timestamp: number | null) {
  if (!timestamp) return "Never played";
  const seconds = Date.now() / 1000 - timestamp;
  if (seconds < 60) return "Just now";
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`;
  return `${Math.floor(seconds / 86400)}d ago`;
}
export function formatDate(timestamp: number) {
  return new Date(timestamp * 1000).toLocaleString();
}
export function errorMessage(error: unknown) {
  return redactText(error instanceof Error ? error.message : String(error));
}
export function redactText(text:string){
  return text
    .replace(/("(?:access[_-]?token|refresh[_-]?token|session[_-]?token|agent[_-]?token|token|client[_-]?secret|api[_-]?key|password|identityToken|(?:minecraft|xbox|xsts)[_-]?token|id_token|code_verifier|device_code|authorization_code|RpsTicket|link[_-]?id|pending[_-]?link[_-]?secret|reset[_-]?token|reset[_-]?code|verification[_-]?code|new[_-]?password|confirmation|code)"\s*:\s*")(?:\\.|[^"\\])*/gi,"$1[REDACTED]")
    .replace(/((?:access[_-]?token|refresh[_-]?token|session[_-]?token|agent[_-]?token|token|client[_-]?secret|api[_-]?key|password|identityToken|(?:minecraft|xbox|xsts)[_-]?token|id_token|code_verifier|device_code|authorization_code|RpsTicket|link[_-]?id|pending[_-]?link[_-]?secret|reset[_-]?token|reset[_-]?code|verification[_-]?code|new[_-]?password|confirmation|code)\s*["\']?\s*[:=]\s*["\']?)[^\s",}&]+/gi,"$1[REDACTED]")
    .replace(/([?&](?:code|state)=)[^\s",}&]+/gi,"$1[REDACTED]")
    .replace(/(XBL3\.0\s+x=)[^\s",}]+/gi,"$1[REDACTED]")
    .replace(/(authorization[\s"=:]+)(?:Bearer\s+|Basic\s+)?[^\r\n",}]+/gi,"$1[REDACTED]")
    .replace(/(Bearer\s+)[a-z0-9._~+/-]+/gi,"$1[REDACTED]")
    .replace(/\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+\b/g,"[REDACTED]");
}
export function readPreference(key:string){try{return localStorage.getItem(key);}catch{return null;}}
export const activeDownload=(status:string)=>["queued","connecting","active","retrying","verifying","installing"].includes(status);
