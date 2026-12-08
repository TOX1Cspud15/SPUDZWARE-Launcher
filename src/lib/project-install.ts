import type { Instance } from "./types";

/** Only actual provider IDs identify an installed project, never its display name. */
export function installedProject(instance: Instance, projectId: string) {
  return instance.mods.find(mod => mod.project_id === projectId || mod.provider_project_id === projectId);
}

export function projectInstances(instances: Instance[], projectId: string) {
  return instances.filter(instance => installedProject(instance, projectId));
}
