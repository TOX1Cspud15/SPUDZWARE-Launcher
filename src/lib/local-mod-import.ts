import type { Instance, ModPlan } from "./types";
import type { ModUploadPreview } from "../components/ModUploadReview";

type Request = <T>(action: string, payload: unknown) => Promise<T>;
export interface LocalModUpload {
  id: string;
  path: string;
  preview: ModUploadPreview;
}

export async function installLocalMod(
  upload: LocalModUpload,
  confirmed: boolean,
  plans: ModPlan[],
  request: Request,
): Promise<Instance> {
  // Recheck the reviewed local bytes before downloading dependencies or changing
  // an instance. A plan may only change the instance shown in this review.
  const current = await request<ModUploadPreview>("mod_upload_preview", {id:upload.id,path:upload.path});
  if (current.sha256 !== upload.preview.sha256) throw new Error("The uploaded file changed. Review it again before installing.");
  if (current.errors.length || (current.uncertain && !confirmed)) throw new Error("Review this mod's current import warnings before installing.");
  for (const plan of plans) {
    if (plan.instance_id !== upload.id || (plan.upload_sha256 && plan.upload_sha256 !== current.sha256)) {
      throw new Error("The dependency plan belongs to a different upload or instance. Review it again.");
    }
  }
  let installed: Instance | undefined;
  for (const plan of plans) installed = await request<Instance>("install_mod_plan", plan);
  if (installed && plans.some(plan=>plan.upload_sha256===current.sha256)) return installed;
  return request<Instance>("import_file", {id:upload.id,path:upload.path,kind:"mod",confirmed,sha256:current.sha256});
}
