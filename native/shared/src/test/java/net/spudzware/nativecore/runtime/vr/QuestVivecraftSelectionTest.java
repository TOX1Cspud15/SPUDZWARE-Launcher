package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Exercises the actual resolver with deterministic publisher metadata and JAR bytes; never contacts a headset. */
public class QuestVivecraftSelectionTest {
    private static final String MC = "37.8.4";
    private static final String INDEX = "https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/releases?per_page=100&page=1";
    private static final String OFFICIAL = ProductionConfig.VIVECRAFT_VERSIONS + "?include_changelog=false";
    private static final String BRIDGE = "org/vivecraft/client_vr/provider/openxr/VLoader.class";
    private static final String BINDING = "META-INF/jars/lwjgl-openxr-reviewed.jar";
    private static final byte[] REVIEWED = bytes("reviewed Android bridge"), XR = bytes("reviewed OpenXR Java binding");

    static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }
    static String hash(byte[] value) throws Exception { return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(value)); }
    static final class FilesFixture extends RuntimeFiles {
        final Map<String, byte[]> responses = new HashMap<>();
        int jarsRead;
        FilesFixture(File root) { super(root, null); }
        @Override public byte[] read(String address, int max, long deadline) throws Exception {
            check(deadline); byte[] value = responses.get(address);
            if (value == null) throw new IOException("Publisher metadata unavailable in fixture");
            if (value.length > max) throw new IOException("Fixture exceeds production read budget");
            if (address.endsWith(".jar")) jarsRead++;
            return value;
        }
        void json(String url, Object value) { responses.put(url, bytes(value.toString())); }
    }
    static final class Fixture implements AutoCloseable {
        final File root = Files.createTempDirectory("quest-selection").toFile();
        final FilesFixture files = new FilesFixture(new File(root, "artifacts"));
        final LoaderMetadata metadata = new LoaderMetadata(files, new File(root, "metadata"), System.nanoTime() + TimeUnit.SECONDS.toNanos(30));
        final JSONObject contract = new JSONObject().put("classes", new JSONObject().put(BRIDGE, hash(REVIEWED))).put("openxrBindingSha256", hash(XR));
        final JSONObject catalog = new JSONObject().put("components", new JSONArray());
        final JSONObject extraRequirements = new JSONObject();
        final Map<String, byte[]> nestedModules = new LinkedHashMap<>();
        final RuntimeManifest manifest = new RuntimeManifest(new JSONObject().put("schemaVersion", 1).put("verifiedProfiles", new JSONArray())
            .put("javaRuntimes", new JSONArray().put(new JSONObject().put("majorVersion", 21).put("abi", "arm64-v8a")
                .put("url", "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/fixture/java.tar.xz")
                .put("checksum", hash(bytes("java fixture"))).put("size", 1)))
            .put("quest", new JSONObject().put("adapterContracts", new JSONArray().put(contract))));
        Fixture() throws Exception { files.json(OFFICIAL, official(MC, "fabric")); }
        VivecraftResolver resolver() throws Exception { return new VivecraftResolver(catalog, manifest,
            new QuestVersionManifest(new JSONObject().put("schemaVersion", 2).put("revision", "fixture").put("profiles", new JSONArray()))); }
        JSONObject pin(String bootstrap, String loader) throws Exception {
            JSONObject p = new JSONObject().put("minecraftVersions", new JSONArray().put(MC)).put("bootstrap", bootstrap)
                .put("artifact", new JSONObject().put("version", "reviewed-older-mobile").put("checksum", hash(bytes("retained")))
                    .put("url", "https://github.com/QuestCraftPlusPlus/VivecraftMod/releases/download/reviewed/pinned.jar"));
            if (loader != null) p.put("nativeLoader", loader);
            catalog.getJSONArray("components").put(p); return p;
        }
        JSONObject release(String tag, String published, String game, String version, String loaderRule, byte[] bridge) throws Exception {
            JSONObject mod = new JSONObject().put("id", "vivecraft").put("version", version)
                .put("depends", new JSONObject().put("minecraft", new JSONArray().put(game)).put("fabricloader", loaderRule).put("java", ">=21"));
            for (Iterator<String> ids = extraRequirements.keys(); ids.hasNext();) {
                String id = ids.next(); mod.getJSONObject("depends").put(id, extraRequirements.get(id));
            }
            JSONArray nested = new JSONArray(); for (String name : nestedModules.keySet()) nested.put(new JSONObject().put("file", name));
            mod.put("jars", nested);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(out)) {
                Map<String, byte[]> entries = new LinkedHashMap<>(Map.of("fabric.mod.json", bytes(mod.toString()), BRIDGE, bridge, BINDING, XR)); entries.putAll(nestedModules);
                for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                    zip.putNextEntry(new ZipEntry(entry.getKey())); zip.write(entry.getValue()); zip.closeEntry();
                }
            }
            byte[] jar = out.toByteArray(); String url = "https://github.com/QuestCraftPlusPlus/VivecraftMod/releases/download/" + tag + "/artifact.jar";
            files.responses.put(url, jar);
            files.json("https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/git/ref/tags/" + tag,
                new JSONObject().put("object", new JSONObject().put("type", "commit").put("sha", String.join("", Collections.nCopies(40, "a")))));
            return new JSONObject().put("tag_name", tag).put("published_at", published).put("draft", false).put("prerelease", false)
                .put("assets", new JSONArray().put(new JSONObject().put("name", "artifact.jar").put("size", jar.length)
                    .put("digest", "sha256:" + hash(jar)).put("browser_download_url", url)));
        }
        @Override public void close() { files.close(); }
    }
    static JSONArray official(String mc, String loader) throws Exception {
        return new JSONArray().put(new JSONObject().put("project_id", QuestDiscovery.PROJECT).put("id", "RealId12")
            .put("date_published", "2026-10-01T00:00:00Z").put("game_versions", new JSONArray().put(mc))
            .put("loaders", new JSONArray().put(loader)).put("version_type", "release").put("version_number", "official-newer")
            .put("dependencies", new JSONArray()).put("files", new JSONArray().put(new JSONObject().put("filename", "official.jar")
                .put("url", "https://cdn.modrinth.com/data/wGoQDPN5/versions/RealId12/official.jar").put("size", 1)
                .put("hashes", new JSONObject().put("sha512", String.join("", Collections.nCopies(128, "b")))))));
    }
    static ResolvedLoader fabric(String version) throws Exception {
        return new ResolvedLoader("fabric", version, new JSONObject().put("mainClass", "net.fabricmc.loader.impl.launch.knot.KnotClient"), null, null);
    }

    @Test public void futureMinecraftIsMatchedFromJarAndNewestPublicationWinsWithoutTagOrIndexOrderAssumptions() throws Exception {
        try (Fixture f = new Fixture()) {
            f.pin("FABRIC_ENTRYPOINT", null);
            JSONObject old = f.release("opaque-first", "2026-01-01T00:00:00Z", MC, "2.0", ">=0.16", REVIEWED);
            JSONObject newest = f.release("opaque-second", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", REVIEWED);
            f.files.json(INDEX, new JSONArray().put(old).put(newest));
            JSONObject c = f.resolver().component(MC, fabric("0.19.5"), f.metadata);
            assertEquals("3.0", c.getJSONObject("artifact").getString("version"));
            assertEquals("opaque-second", c.getJSONObject("artifact").getString("releaseTag"));
            assertEquals("TAG_REFERENCE_ONLY", c.getJSONObject("artifact").getString("sourceReferenceVerification"));
            assertEquals("PUBLISHED_QUEST_ARTIFACT", c.getJSONObject("selection").getString("policy"));
            assertFalse(c.getJSONObject("selection").getBoolean("questGameplayVerified"));
            assertEquals(1, f.files.jarsRead);
        }
    }
    @Test public void newerChangedAndroidAbiIsRejectedBeforeAnOlderMatchingCandidateIsSelected() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject changed = f.release("changed", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", bytes("unreviewed bridge"));
            JSONObject good = f.release("reviewed", "2026-01-01T00:00:00Z", MC, "2.0", ">=0.16", REVIEWED);
            f.files.json(INDEX, new JSONArray().put(changed).put(good));
            JSONObject c = f.resolver().component(MC, fabric("0.19.5"), f.metadata);
            assertEquals("2.0", c.getJSONObject("artifact").getString("version"));
            assertTrue(c.getJSONObject("selection").getString("reason").contains("packaged Quest bridge"));
            assertEquals(2, f.files.jarsRead);
        }
    }
    @Test public void exactSelectedLoaderConstraintRejectsNewestCandidate() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject tooNew = f.release("loader-new", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.99", REVIEWED);
            JSONObject good = f.release("loader-ok", "2026-01-01T00:00:00Z", MC, "2.0", ">=0.16", REVIEWED);
            f.files.json(INDEX, new JSONArray().put(tooNew).put(good));
            assertEquals("2.0", f.resolver().component(MC, fabric("0.19.5"), f.metadata).getJSONObject("artifact").getString("version"));
        }
    }
    @Test public void officialDesktopAvailabilityCannotPromoteAChangedQuestNativeContract() throws Exception {
        try (Fixture f = new Fixture()) {
            f.files.json(INDEX, new JSONArray().put(f.release("desktop-like", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", bytes("wrong bridge"))));
            VrRuntimeFailure failure = assertThrows(VrRuntimeFailure.class, () -> f.resolver().component(MC, fabric("0.19.5"), f.metadata));
            assertEquals("PENDING", failure.status);
            assertTrue(failure.getMessage().contains("packaged Quest bridge"));
        }
    }
    @Test public void metadataOutageRetainsExactPinAndExplainsUnavailableDiscovery() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject pin = f.pin("FABRIC_ENTRYPOINT", null); f.files.responses.remove(OFFICIAL);
            JSONObject c = f.resolver().component(MC, fabric("0.19.5"), f.metadata), report = c.getJSONObject("selection");
            assertEquals(pin.getJSONObject("artifact").getString("checksum"), c.getJSONObject("artifact").getString("checksum"));
            assertEquals("REVIEWED_PIN_FALLBACK", report.getString("policy"));
            assertEquals("UNAVAILABLE", report.getString("officialMetadataState"));
            assertEquals("UNKNOWN", report.getString("officialAvailability"));
            assertFalse(report.getBoolean("questDiscoveryComplete"));
            assertTrue(report.getString("reason").contains("unavailable"));
            assertTrue(report.getString("versionExplanation").contains("reviewed-older-mobile"));
            assertTrue(QuestVivecraftSelection.explanation(report).contains("unavailable"));
        }
    }
    @Test public void nativeFmlPinCannotBeReplacedByACompatibleFabricPublication() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject pin = f.pin("NATIVE_FML", "neoforge"); f.files.json(OFFICIAL, official(MC, "neoforge"));
            JSONObject c = f.resolver().component(MC, "neoforge", f.metadata);
            assertEquals(pin.getJSONObject("artifact").getString("checksum"), c.getJSONObject("artifact").getString("checksum"));
            assertEquals("REVIEWED_NATIVE_FML", c.getJSONObject("selection").getString("policy"));
            assertEquals(0, f.files.jarsRead);
        }
    }
    @Test public void inspectionBudgetIsExplicitAndNeverReportsAnIncompleteScanAsNewest() throws Exception {
        try (Fixture f = new Fixture()) {
            f.pin("FABRIC_ENTRYPOINT", null); JSONArray releases = new JSONArray();
            for (int i = 0; i < 13; i++) releases.put(f.release("unrelated-" + i, "2026-09-01T00:00:00Z", "99.0", "3.0", ">=0.16", REVIEWED));
            f.files.json(INDEX, releases); JSONObject report = f.resolver().component(MC, fabric("0.19.5"), f.metadata).getJSONObject("selection");
            assertFalse(report.getBoolean("questDiscoveryComplete")); assertEquals(12, f.files.jarsRead);
            assertTrue(report.getString("reason").contains("budget"));
        }
    }
    @Test public void unavailableNewerAssetCannotMakeAnOlderInspectedArtifactLookNewest() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject unavailable = f.release("network-new", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", REVIEWED);
            f.files.responses.remove(unavailable.getJSONArray("assets").getJSONObject(0).getString("browser_download_url"));
            JSONObject older = f.release("network-old", "2026-01-01T00:00:00Z", MC, "2.0", ">=0.16", REVIEWED);
            f.files.json(INDEX, new JSONArray().put(unavailable).put(older));
            JSONObject c = f.resolver().component(MC, fabric("0.19.5"), f.metadata), report = c.getJSONObject("selection");
            assertEquals("2.0", c.getJSONObject("artifact").getString("version"));
            assertFalse(report.getBoolean("questDiscoveryComplete"));
            assertTrue(report.getString("reason").contains("discovery was incomplete"));
            assertFalse(report.getString("reason").contains("Selected the newest"));
        }
    }
    @Test public void realOfficialReleaseFixturePreservesAvailabilityAndQuestAcceptanceSeparation() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/vivecraft-4042-official.json")) {
            JSONArray actual = new JSONArray(new String(in.readAllBytes(), StandardCharsets.UTF_8)); QuestDiscovery.validateFeed(actual);
            JSONObject release = QuestDiscovery.newest("26.3", "fabric", actual, false);
            assertEquals("ralsIVj7", release.getString("releaseId"));
            JSONObject status = QuestDiscovery.status("26.3", "fabric", actual, null, true, true, true);
            assertTrue(status.getBoolean("upstreamVivecraftAvailable")); assertFalse(status.getBoolean("questRuntimeVerified")); assertFalse(status.getBoolean("selectable"));
        }
    }
    @Test public void confirmedNoOfficialMatchIsDifferentFromUnavailableReleaseMetadata() throws Exception {
        try (Fixture f = new Fixture()) {
            f.pin("FABRIC_ENTRYPOINT", null); f.files.json(OFFICIAL, official("99.0", "fabric"));
            JSONObject report = f.resolver().component(MC, fabric("0.19.5"), f.metadata).getJSONObject("selection");
            assertEquals("NOT_LISTED", report.getString("officialAvailability"));
            assertFalse(report.getBoolean("officialVivecraftAvailable"));
        }
    }
    @Test public void unresolvedNewRequiredModRejectsCandidateBeforeItCanReplaceReviewedPin() throws Exception {
        try (Fixture f = new Fixture()) {
            f.pin("FABRIC_ENTRYPOINT", null); f.extraRequirements.put("new-required-module", ">=1.0");
            f.files.json(INDEX, new JSONArray().put(f.release("missing-module", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", REVIEWED)));
            JSONObject c = f.resolver().component(MC, fabric("0.19.5"), f.metadata);
            assertEquals("reviewed-older-mobile", c.getJSONObject("artifact").getString("version"));
            assertTrue(c.getJSONObject("selection").getString("reason").contains("new-required-module"));
        }
    }
    @Test public void actualEmbeddedRequiredModuleSatisfiesDependencyPreflight() throws Exception {
        try (Fixture f = new Fixture()) {
            f.extraRequirements.put("new-required-module", ">=1.0");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry("fabric.mod.json"));
                zip.write(bytes(new JSONObject().put("id", "new-required-module").put("version", "1.0")
                    .put("depends", new JSONObject().put("minecraft", MC)).toString())); zip.closeEntry();
            }
            f.nestedModules.put("META-INF/jars/required-module.jar", out.toByteArray());
            f.files.json(INDEX, new JSONArray().put(f.release("embedded-module", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", REVIEWED)));
            assertEquals("3.0", f.resolver().component(MC, fabric("0.19.5"), f.metadata).getJSONObject("artifact").getString("version"));
        }
    }
    @Test public void unsupportedFullJavaConstraintCannotReplaceAnInstallablePin() throws Exception {
        try (Fixture f = new Fixture()) {
            f.pin("FABRIC_ENTRYPOINT", null); f.extraRequirements.put("java", ">=22 <25");
            f.files.json(INDEX, new JSONArray().put(f.release("java-unavailable", "2026-09-01T00:00:00Z", MC, "3.0", ">=0.16", REVIEWED)));
            JSONObject c = f.resolver().component(MC, fabric("0.19.5"), f.metadata);
            assertEquals("reviewed-older-mobile", c.getJSONObject("artifact").getString("version"));
            assertTrue(c.getJSONObject("selection").getString("reason").contains("No managed Android ARM64 Java runtime"));
        }
    }
    @Test public void javaSelectionUsesActualCatalogAndFullConstraintIncludingUpperBounds() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject java25 = new JSONObject(f.manifest.data.getJSONArray("javaRuntimes").getJSONObject(0).toString()).put("majorVersion", 25);
            f.manifest.data.getJSONArray("javaRuntimes").put(java25);
            assertEquals(25, QuestVivecraftSelection.javaVersion(new JSONObject().put("java", ">=22"), 21, f.manifest, fabric("0.19.5")));
            assertEquals(21, QuestVivecraftSelection.javaVersion(new JSONObject().put("java", ">=17 <25"), 17, f.manifest, fabric("0.19.5")));
            assertThrows(IOException.class, () -> QuestVivecraftSelection.javaVersion(new JSONObject().put("java", ">=17 <25"), 25, f.manifest, fabric("0.19.5")));
        }
    }
}
