package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class QuestBootstrapTest {
    private JSONObject bootstrap() throws Exception {
        JSONObject launch = new JSONObject().put("inheritsFrom", "1.21.11")
            .put("mainClass", "net.fabricmc.loader.impl.launch.knot.KnotClient")
            .put("spudzwareLoaderVersion", "0.19.5").put("libraries", new JSONArray());
        return new JSONObject().put("type", "INTERNAL_FABRIC_BOOTSTRAP").put("loaderType", "fabric")
            .put("userSelectedLoader", "vanilla").put("loaderVersion", "0.19.5")
            .put("minecraftVersion", "1.21.11").put("launchMetadata", launch);
    }
    @Test public void internalBootstrapKeepsVanillaIdentityAndUsesItsRealEntrypoint() throws Exception {
        JSONObject b = bootstrap(), recipe = new JSONObject().put("minecraftVersion", "1.21.11").put("compatibilityRuntime", b);
        ResolvedLoader selected = new ResolvedLoader("vanilla", "", null, null, null);
        ResolvedLoader actual = QuestVrBootstrap.effective(selected, recipe);
        assertEquals("vanilla", actual.type); assertEquals("", actual.version);
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", actual.launch.getString("mainClass"));
        assertEquals("fabric", actual.launch.getString("spudzwareBootstrapLoaderType"));
        assertEquals("0.19.5", actual.launch.getString("spudzwareBootstrapLoaderVersion"));
        assertEquals("0.19.5", b.getJSONObject("launchMetadata").getString("spudzwareLoaderVersion"));
        b.put("minecraftVersion", "1.20.1");
        assertThrows(VrRuntimeFailure.class, () -> QuestVrBootstrap.effective(selected, recipe));
    }
    @Test public void rendererUsesActualLibraryGenerationAndRejectsUnreviewedFutureApis() throws Exception {
        JSONObject renderer = new JSONObject().put("name", "MobileGlues").put("version", "2.0.0").put("integrated", true);
        JSONObject old = new JSONObject().put("libraries", new JSONArray().put(new JSONObject().put("name", "org.lwjgl:lwjgl:3.2.2")));
        assertEquals("GLFW_LWJGL32", QuestRendererResolver.resolve(old, renderer).getString("runtimeFamily"));
        JSONObject next = new JSONObject().put("libraries", new JSONArray().put(new JSONObject().put("name", "org.lwjgl:lwjgl:3.4.3")).put(new JSONObject().put("name", "org.lwjgl:lwjgl-sdl:3.4.3")));
        assertEquals("SDL3",QuestRendererResolver.resolve(next,renderer).getString("windowSystem"));
        assertEquals("ANDROID_LWJGL34",QuestRendererResolver.resolve(next,renderer).getString("nativeGeneration"));
        next.getJSONArray("libraries").getJSONObject(0).put("name","org.lwjgl:lwjgl:3.4.9");
        VrRuntimeFailure failure = assertThrows(VrRuntimeFailure.class, () -> QuestRendererResolver.resolve(next, renderer));
        assertEquals("PENDING", failure.status); assertTrue(failure.getMessage().contains("SDL3"));
    }
}
