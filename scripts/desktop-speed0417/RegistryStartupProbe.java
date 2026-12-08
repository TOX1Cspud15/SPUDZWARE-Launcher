// Headless bootstrap timing, in a disposable working directory. Never calls
// Minecraft client main, opens a world, requests an account or creates a window.
public final class RegistryStartupProbe {
    public static void main(String[] args) throws Exception {
        long start=System.nanoTime();
        Class.forName("net.minecraft.SharedConstants").getMethod("tryDetectVersion").invoke(null);
        long version=System.nanoTime();
        Class.forName("net.minecraft.server.Bootstrap").getMethod("bootStrap").invoke(null);
        long registry=System.nanoTime();
        System.out.println("REGISTRY "+((version-start)/1000000)+" "+((registry-version)/1000000)+" "+((registry-start)/1000000));
    }
}
