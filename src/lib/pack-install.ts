import { api } from "./api";
import type { AppContextValue } from "./context";
import type { Instance, ModVersion } from "./types";
import type { PackChoices } from "../components/PackReview";

// Match the backend recommendation: newest stable supported archive, or newest
// prerelease if the project has no stable pack. Never inherit Home's instance.
export function packReleases(versions: ModVersion[]): ModVersion[] {
  return versions.filter(v => {
    const file = v.files.find(f => f.primary) ?? v.files[0];
    return file?.filename.toLowerCase().endsWith(".mrpack");
  }).sort((a, b) => b.date_published.localeCompare(a.date_published));
}
export function recommendedPack(versions: ModVersion[]): ModVersion | undefined {
  return versions.find(v => v.version_type === "release") ?? versions[0];
}

// The backend re-inspects the archive and its hash before creating the isolated
// instance. Resume performs the real game/Java/loader/content installation.
export async function installNewModpack(
  app: Pick<AppContextValue, "run" | "navigate">,
  path: string, name: string, choices: PackChoices,
): Promise<Instance | null> {
  const instance = await app.run("Creating modpack instance", () =>
    api<Instance>("pack_begin", { path, name, ...choices }));
  if (!instance) return null;
  app.navigate("instance", instance.id);
  return app.run(`Installing ${name}`, () =>
    api<Instance>("pack_resume", { id: instance.id }), "Modpack installed");
}
