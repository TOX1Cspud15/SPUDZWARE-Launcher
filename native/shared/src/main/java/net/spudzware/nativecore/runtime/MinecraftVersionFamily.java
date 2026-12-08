package net.spudzware.nativecore.runtime;
import org.json.*;

/** Detect the actual library generation; a release name never makes an adapter available. */
public final class MinecraftVersionFamily {
    public final String id,windowSystem,lwjgl,minecraftVersion;
    public final boolean implemented;
    public MinecraftVersionFamily(JSONObject metadata)throws Exception {
        minecraftVersion=metadata.getString("id");lwjgl=MinecraftMetadata.lwjgl(metadata);boolean sdl=false,vulkan=false;
        JSONArray libraries=metadata.getJSONArray("libraries");for(int i=0;i<libraries.length();i++){String name=libraries.getJSONObject(i).optString("name");sdl|=name.startsWith("org.lwjgl:lwjgl-sdl:");vulkan|=name.startsWith("org.lwjgl:lwjgl-vulkan:");}
        windowSystem=sdl?"SDL3":"GLFW";
        id=sdl?"SDL3_LWJGL34":lwjgl.startsWith("3.4.")?"GLFW_LWJGL34_VULKAN":lwjgl.startsWith("3.3.")?"GLFW_LWJGL33":lwjgl.startsWith("3.2.")?"GLFW_LWJGL32":"LEGACY_OR_UNKNOWN";
        implemented=!sdl&&(lwjgl.startsWith("3.2.")||lwjgl.startsWith("3.3."))||NativeRuntimeSelection.modern(this)&&(!sdl||lwjgl.equals("3.4.3"));
    }
    public String pendingReason(){return windowSystem.equals("SDL3")?"SDL3 Android window/input, LWJGL "+lwjgl+" JNI and shaderc/SPVC adapters pending":"LWJGL "+lwjgl+" mobile JNI/rendering generation adapter pending";}
}
