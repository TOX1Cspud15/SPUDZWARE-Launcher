package net.spudzware.nativecore.runtime;

import org.json.*;
import net.spudzware.nativecore.runtime.vr.*;

/** Select by the client's actual native APIs, rather than its version label. */
public final class QuestRendererResolver {
    private QuestRendererResolver() {}
    public static JSONObject resolve(JSONObject minecraft, JSONObject packaged) throws Exception {
        MinecraftVersionFamily family = new MinecraftVersionFamily(minecraft);
        if (!family.implemented)
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.RENDERER, "PENDING", family.pendingReason());
        JSONObject renderer = new JSONObject(packaged.toString());
        if (!renderer.optBoolean("integrated") || !renderer.optString("name").equals("MobileGlues"))
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.RENDERER, "BROKEN", "Packaged mobile renderer is unavailable");
        return renderer.put("runtimeFamily", family.id).put("clientLwjglVersion", family.lwjgl)
            .put("windowSystem", family.windowSystem).put("nativeGeneration", NativeRuntimeSelection.modern(family)?"ANDROID_LWJGL34":"ANDROID_GLFW_LWJGL33")
            .put("graphicsAPI", "OpenGL translated to GLES 3").put("minimumGlesVersion", 3)
            .put("compatibilityFlags", new JSONArray().put(family.windowSystem.equals("SDL3")?"MANAGED_SDL3":"MANAGED_GLFW").put("ANDROID_EGL").put("NO_DESKTOP_NATIVES").put("OPENGL_BACKEND"));
    }
}
