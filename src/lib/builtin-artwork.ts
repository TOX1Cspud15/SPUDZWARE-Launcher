import vanilla from "../../native/shared/src/main/assets/instance-covers/vanilla.png";
import fabric from "../../native/shared/src/main/assets/instance-covers/fabric.png";
import forge from "../../native/shared/src/main/assets/instance-covers/forge.png";
import neoforge from "../../native/shared/src/main/assets/instance-covers/neoforge.png";
import quilt from "../../native/shared/src/main/assets/instance-covers/quilt.png";
import survival from "../../native/shared/src/main/assets/instance-covers/survival.png";
import creative from "../../native/shared/src/main/assets/instance-covers/creative.png";
import modded from "../../native/shared/src/main/assets/instance-covers/modded.png";
import shaders from "../../native/shared/src/main/assets/instance-covers/shaders.png";
import vr from "../../native/shared/src/main/assets/instance-covers/vr.png";
import technical from "../../native/shared/src/main/assets/instance-covers/technical.png";
import meadow from "../../native/shared/src/main/assets/instance-covers/meadow.png";
import twilight from "../../native/shared/src/main/assets/instance-covers/twilight.png";
import mesa from "../../native/shared/src/main/assets/instance-covers/mesa.png";
import frost from "../../native/shared/src/main/assets/instance-covers/frost.png";

export const builtinArtwork = [
  { id: "meadow", label: "Meadow", image: meadow },
  { id: "twilight", label: "Violet Peaks", image: twilight },
  { id: "mesa", label: "Ember Mesa", image: mesa },
  { id: "frost", label: "Frozen Valley", image: frost },
  { id: "vanilla", label: "Vanilla", image: vanilla },
  { id: "fabric", label: "Fabric", image: fabric },
  { id: "forge", label: "Forge", image: forge },
  { id: "neoforge", label: "NeoForge", image: neoforge },
  { id: "quilt", label: "Quilt", image: quilt },
  { id: "survival", label: "Survival", image: survival },
  { id: "creative", label: "Creative", image: creative },
  { id: "modded", label: "Modded", image: modded },
  { id: "shaders", label: "Shaders", image: shaders },
  { id: "vr", label: "VR", image: vr },
  { id: "technical", label: "Technical", image: technical },
] as const;

export const defaultArtwork = vanilla;
export function builtinImage(mode?: string) {
  return builtinArtwork.find(art => mode === `builtin:${art.id}`)?.image;
}
