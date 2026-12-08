package net.spudzware.nativecore;

import java.util.*;

/** Exact metadata match never certifies standalone Quest game/runtime support. */
public final class VRCompatibilityResolver {
    public enum Result { VIVECRAFT_PC_COMPATIBLE, QUEST_OPENXR_COMPATIBLE, QUEST_RUNTIME_REQUIRED, VR_UNSUPPORTED }
    public static Result resolve(String platform,String minecraft,String loader,String model,String abi,
            int javaMajor,int ramMb,boolean metadataMatch,boolean openxr,boolean gameJvm,boolean certifiedQuestRuntime) {
        if(minecraft==null||minecraft.isEmpty()||!Arrays.asList("fabric","forge","neoforge","quilt").contains(loader)||javaMajor<8||javaMajor>25||ramMb<512)return Result.VR_UNSUPPORTED;
        if("windows".equals(platform))return metadataMatch?Result.VIVECRAFT_PC_COMPATIBLE:Result.VR_UNSUPPORTED;
        if(!"quest".equals(platform)||model==null||!Arrays.asList("quest 2","quest pro","quest 3","quest 3s","oculus quest 2","oculus quest pro","oculus quest 3","oculus quest 3s","meta quest 2","meta quest pro","meta quest 3","meta quest 3s").contains(model.toLowerCase(Locale.ROOT).trim())||!"arm64-v8a".equals(abi))return Result.VR_UNSUPPORTED;
        // Even a current desktop Vivecraft release does not supply an Android JVM,
        // renderer or Quest VR bridge. This checkpoint always passes false here.
        return openxr&&gameJvm&&certifiedQuestRuntime?Result.QUEST_OPENXR_COMPATIBLE:Result.QUEST_RUNTIME_REQUIRED;
    }
}
