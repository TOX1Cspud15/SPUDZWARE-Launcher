import type { Bootstrap, DesktopPreferences, SavedWorld } from "./types";

const defaults: DesktopPreferences = {
  schema: 1,
  home: { background: "instance", compact: false, pinned: [], custom_background: null },
  instances: {},
};
export const desktopPreferences = (data: Bootstrap | null) => data?.desktop?.preferences ?? defaults;
export const worldKey = (world: Pick<SavedWorld, "instance_id" | "folder">) => JSON.stringify([world.instance_id, world.folder]);
export function collectionGroups(data: Bootstrap | null) {
  const config = desktopPreferences(data), groups = new Map<string, string>();
  for (const i of data?.instances ?? []) {
    const group = config.instances[i.id]?.group;
    if (group) groups.set(group.toLocaleLowerCase(), group);
  }
  return [...groups.values()].sort((a, b) => a.localeCompare(b));
}
export function collectionTags(data: Bootstrap | null) {
  const config = desktopPreferences(data), tags = new Map<string, string>();
  for (const i of data?.instances ?? []) for (const tag of config.instances[i.id]?.tags ?? []) tags.set(tag.toLocaleLowerCase(), tag);
  return [...tags.values()].sort((a, b) => a.localeCompare(b));
}
