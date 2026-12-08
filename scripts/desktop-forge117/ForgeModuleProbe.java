import cpw.mods.cl.JarModuleFinder;
import cpw.mods.jarhandling.JarMetadata;
import cpw.mods.jarhandling.SecureJar;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ResolutionException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;

/** Read the actual JAR metadata; resolve modules without defining layers or running the pack. */
public class ForgeModuleProbe {
    private static SecureJar forgeNamed(String name, Path... paths) {
        return SecureJar.from(jar -> new JarMetadata() {
            public String name() { return name; }
            public String version() { return "1"; }
            public ModuleDescriptor descriptor() {
                return ModuleDescriptor.newAutomaticModule(name).packages(jar.getPackages()).build();
            }
        }, paths);
    }

    private static Configuration resolve(Path vanilla, SecureJar minecraft, SecureJar justzoom, String exclusions) {
        Configuration bootstrap = ModuleLayer.boot().configuration();
        if (Arrays.stream(exclusions.split(",")).noneMatch(vanilla.getFileName().toString()::startsWith)) {
            SecureJar client = SecureJar.from(vanilla);
            if (!client.name().equals("client")) throw new AssertionError(client.name());
            bootstrap = bootstrap.resolve(JarModuleFinder.of(client), ModuleFinder.of(), Set.of("client"));
        }
        return bootstrap.resolve(JarModuleFinder.of(minecraft, justzoom), ModuleFinder.of(), Set.of("minecraft", "justzoom"));
    }

    public static void main(String[] args) {
        Path vanilla = Path.of(args[0]);
        var minecraft = forgeNamed("minecraft", Path.of(args[1]), Path.of(args[2]));
        var justzoom = forgeNamed("justzoom", Path.of(args[3]));
        String shared = "com.mojang.blaze3d.systems";
        if (!SecureJar.from(vanilla).getPackages().contains(shared) || !minecraft.getPackages().contains(shared))
            throw new AssertionError("The two real clients must both supply the package from the crash");
        try {
            resolve(vanilla, minecraft, justzoom, args[4]);
            throw new AssertionError("Original profile unexpectedly resolved");
        } catch (ResolutionException e) {
            if (!e.getMessage().contains("minecraft") || !e.getMessage().contains("client")
                || !e.getMessage().contains("export package") || !e.getMessage().contains("justzoom")) throw e;
            System.out.println("Before: " + e.getMessage());
        }
        Configuration repaired = resolve(vanilla, minecraft, justzoom, args[5]);
        if (repaired.findModule("client").isPresent() || repaired.findModule("minecraft").isEmpty()
            || repaired.findModule("justzoom").isEmpty()) throw new AssertionError("Wrong repaired module resolution");
        System.out.println("After: Java 17 resolves the patched Minecraft and Just Zoom modules; no extra client module.");
    }
}
