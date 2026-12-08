package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Resolves actual Android OpenXR artifacts and their declared game/Java requirements. */
public final class VivecraftResolver {
    private final JSONObject catalog;
    private final RuntimeManifest manifest;
    private final QuestVersionManifest profiles;
    public VivecraftResolver(JSONObject catalog, RuntimeManifest manifest, QuestVersionManifest profiles) {
        this.catalog = catalog; this.manifest = manifest; this.profiles = profiles;
    }
    public JSONObject component(String minecraft, String loader, LoaderMetadata metadata) throws Exception {
        return component(minecraft, loader, "", null, 0, metadata);
    }
    public JSONObject component(String minecraft, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
        return component(minecraft, loader.type, loader.version, loader, 0, metadata);
    }
    private JSONObject pinned(String minecraft, String loader) throws Exception {
        JSONArray components = catalog.getJSONArray("components");
        for(int i=0;i<components.length();i++){JSONObject c=components.getJSONObject(i);if(loader.equals(c.optString("nativeLoader"))&&ModDependencyGraph.compatible(minecraft,c.get("minecraftVersions")))return new JSONObject(c.toString());}
        for (int i = 0; i < components.length(); i++) {
            JSONObject c = components.getJSONObject(i);
            if (ModDependencyGraph.compatible(minecraft, c.get("minecraftVersions")) && supports(c, loader)) return new JSONObject(c.toString());
        }
        // Previously assembled/pinned recipes remain usable without another discovery pass.
        JSONArray existing = profiles.profiles();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject p = existing.getJSONObject(i);
            if (!minecraft.equals(p.optString("minecraftVersion")) || !supports(p, loader)) continue;
            return fromRecipe(p);
        }
        return null;
    }
    private JSONObject component(String minecraft, String loader, String loaderVersion, ResolvedLoader selected, int minecraftJava, LoaderMetadata metadata) throws Exception {
        JSONObject retained = pinned(minecraft, loader);
        // Existing callers may inspect the reviewed catalog without any network activity.
        if (metadata == null) {
            if (retained != null) return retained;
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VIVECRAFT, "PENDING", "No reviewed Quest Vivecraft component for the selected Minecraft/loader");
        }
        JSONObject official = null; String officialState = "UNAVAILABLE", officialFailure = "";
        try {
            JSONArray feed = (JSONArray)metadata.json(ProductionConfig.VIVECRAFT_VERSIONS + "?include_changelog=false");
            QuestDiscovery.validateFeed(feed);
            // Vanilla's actual VR bootstrap is Fabric, while its public loader selection is preserved.
            official = QuestDiscovery.newest(minecraft, loader.equals("vanilla") ? "fabric" : loader, feed, false);
            officialState = metadata.source;
        } catch (Exception failure) {
            metadata.files.check(metadata.deadline); officialFailure = failure.getMessage();
        }
        if (retained != null && retained.optString("bootstrap").equals("NATIVE_FML")) {
            String reason = "Retaining the reviewed native " + loader + " Android/OpenXR artifact; Fabric discovery cannot replace its loader contract.";
            if (!officialFailure.isEmpty()) reason += " Official release lookup unavailable: " + officialFailure;
            return retained.put("selection", QuestVivecraftSelection.report(minecraft, loader, retained, official, officialState,
                "REVIEWED_NATIVE_FML", reason, false));
        }
        JSONObject search = new JSONObject();
        try {
            JSONObject candidate = upstream(minecraft, loader, loaderVersion, selected, minecraftJava, metadata, search);
            String reason = search.optBoolean("complete") ? "Selected the newest published inspected Quest artifact whose declared game/loader requirements and packaged Android/OpenXR contract match."
                : "Selected an inspected compatible Quest artifact; discovery was incomplete and no newest-version claim is made. " + search.optString("reason");
            if (search.optInt("rejectedCandidates") > 0) reason += " More recent candidate rejected: " + search.optString("reason");
            if (!officialFailure.isEmpty()) reason += " Official release lookup unavailable: " + officialFailure;
            return candidate.put("selection", QuestVivecraftSelection.report(minecraft, loader, candidate, official, officialState,
                "PUBLISHED_QUEST_ARTIFACT", reason, search.optBoolean("complete")));
        } catch (Exception failure) {
            metadata.files.check(metadata.deadline);
            if (retained == null) throw failure;
            String reason = "Retaining the hash-pinned reviewed Android/OpenXR artifact because published Quest discovery did not establish a replacement: " + failure.getMessage()
                + ". Official desktop Vivecraft availability does not establish Quest runtime compatibility.";
            if (!officialFailure.isEmpty()) reason += " Official release lookup unavailable: " + officialFailure;
            return retained.put("selection", QuestVivecraftSelection.report(minecraft, loader, retained, official, officialState,
                "REVIEWED_PIN_FALLBACK", reason, search.optBoolean("complete")));
        }
    }
    private static boolean supports(JSONObject component, String loader) throws Exception {
        if(component.has("nativeLoader"))return loader.equals(component.getString("nativeLoader"));
        if (loader.equals("vanilla")) return component.optString("bootstrap").equals("FABRIC_ENTRYPOINT")
            || component.optString("bootstrap").equals("VANILLA_MAIN") && component.has("mainClass")
            || component.optJSONObject("questVivecraft") != null;
        // FML adapters explicitly install Connector; they do not relabel the Fabric entrypoint.
        return Arrays.asList("fabric", "quilt", "forge", "neoforge").contains(loader);
    }
    private static JSONObject fromRecipe(JSONObject p) throws Exception {
        JSONObject component=new JSONObject().put("minecraftVersions", new JSONArray().put(p.getString("minecraftVersion")))
            .put("artifact", p.getJSONObject("questVivecraft")).put("adapterContract", p.optJSONObject("adapterContract"))
            .put("minimumJava", p.getJSONObject("javaRuntime").getInt("majorVersion"))
            .put("depends", new JSONObject().put("fabricloader", ">=0.16.1"))
            .put("bootstrap", "FABRIC_ENTRYPOINT");
        if(p.optJSONObject("compatibilityRuntime")!=null&&p.getJSONObject("compatibilityRuntime").optString("type").equals("NATIVE_FML"))component.put("bootstrap","NATIVE_FML").put("nativeLoader",p.getString("loaderType")).put("depends",new JSONObject());return component;
    }
    private JSONObject upstream(String mc, String loader, String loaderVersion, ResolvedLoader selected, int minecraftJava, LoaderMetadata metadata, JSONObject search) throws Exception {
        JSONArray index = new JSONArray(); boolean finished = false;
        boolean complete = true;
        // Bound metadata and archive work independently of the operation's existing deadline.
        for (int page = 1; page <= 10; page++) {
            JSONArray rows = (JSONArray)metadata.json("https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/releases?per_page=100&page=" + page);
            if (metadata.source.equals("OFFLINE_CACHE")) complete = false;
            for (int i = 0; i < rows.length(); i++) index.put(rows.getJSONObject(i));
            if (rows.length() < 100) { finished = true; break; }
        }
        if (!finished) throw new IOException("Quest release index exceeds the inspection budget; discovery incomplete");
        String reason = "No published inspected Android OpenXR Vivecraft artifact declares Minecraft " + mc;
        int inspected = 0, rejected = 0; long bytesInspected = 0;
        for (JSONObject release : QuestVivecraftSelection.published(index)) {
            JSONArray assets = release.getJSONArray("assets");
            for (int j = 0; j < assets.length(); j++) {
                JSONObject a = assets.getJSONObject(j); long size = a.optLong("size");
                if (!a.optString("name").toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
                if (size <= 0 || size > 32L * 1024 * 1024) { complete = false; reason = "A published Quest JAR exceeds the inspection budget"; continue; }
                if (++inspected > 12 || bytesInspected + size > 128L * 1024 * 1024) {
                    search.put("complete", false); throw new IOException("Quest artifact inspection budget reached; discovery incomplete");
                }
                bytesInspected += size;
                try {
                    byte[] bytes = metadata.files.read(a.getString("browser_download_url"), 32 * 1024 * 1024, metadata.deadline);
                    if (bytes.length != size) throw new IOException("Upstream artifact size mismatch");
                    String pin = RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
                    String digest = a.optString("digest");
                    if (!digest.isEmpty() && !digest.equals("null") && !digest.equals("sha256:" + pin)) throw new IOException("Upstream artifact digest mismatch");
                    File jar = new File(metadata.files.directory(), pin);
                    jar.getParentFile().mkdirs(); try (OutputStream out = new FileOutputStream(jar)) { out.write(bytes); }
                    JSONObject mod;
                    try { mod = LoaderInstaller.json(jar, "fabric.mod.json"); }
                    catch (IOException notFabric) { rejected++; reason = "Published artifact has no Fabric mobile bootstrap"; continue; }
                    JSONObject depends;
                    try { depends = QuestVivecraftSelection.fabric(mod, mc, loader, loaderVersion); }
                    catch (IOException incompatible) { rejected++; reason = incompatible.getMessage(); continue; }
                    JSONObject contract;
                    try { contract = approvedContract(jar); }
                    catch (VrRuntimeFailure abi) { rejected++; reason = abi.getMessage(); continue; }
                    JSONObject ref = (JSONObject)metadata.json("https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/git/ref/tags/" + URLEncoder.encode(release.getString("tag_name"), "UTF-8"));
                    JSONObject object = ref.getJSONObject("object");
                    if (object.getString("type").equals("tag")) object = ((JSONObject)metadata.json(object.getString("url"))).getJSONObject("object");
                    if (!object.getString("type").equals("commit") || !object.getString("sha").matches("[a-f0-9]{40}")) throw new IOException("Upstream source commit unresolved");
                    JSONObject artifact = new JSONObject().put("url", a.getString("browser_download_url")).put("checksum", pin).put("size", bytes.length)
                        .put("filename", "Vivecraft-" + mc + ".jar").put("version", mod.getString("version"))
                        .put("source", "https://github.com/QuestCraftPlusPlus/VivecraftMod").put("sourceRevision", object.getString("sha"))
                        .put("sourceReferenceVerification", "TAG_REFERENCE_ONLY")
                        .put("sourceReferenceNote", "Tag target recorded for attribution; correspondence between these source bytes and the published binary has not been established")
                        .put("releaseTag", release.getString("tag_name")).put("published", release.getString("published_at"))
                        .put("license", "LGPL-3.0").put("provider", "DeviceCompat.Mobile + MCOpenXR");
                    JSONObject candidate = new JSONObject().put("minecraftVersions", depends.get("minecraft")).put("artifact", artifact).put("adapterContract", contract)
                        .put("depends", depends).put("minimumJava", javaMinimum(depends.optString("java"))).put("bootstrap", "FABRIC_ENTRYPOINT");
                    try { candidate.put("minimumJava", QuestVivecraftSelection.javaVersion(depends, minecraftJava, manifest, selected)); }
                    catch (IOException incompatible) { rejected++; reason = incompatible.getMessage(); continue; }
                    if (selected != null) {
                        if (loader.equals("vanilla")) candidate.put("internalBootstrap", QuestVrBootstrap.internalFabric(mc, metadata));
                        try {
                            VrLoaderAdapters.Result support = VrLoaderAdapters.resolve(candidate, mc, selected, metadata);
                            candidateDependencies(jar, candidate, mc, selected, support, metadata);
                        }
                        catch (VrRuntimeFailure incompatible) { rejected++; reason = incompatible.getMessage(); continue; }
                        catch (ModDependencyGraph.Conflict incompatible) { rejected++; reason = incompatible.getMessage(); continue; }
                    }
                    search.put("complete", complete).put("reason", reason).put("rejectedCandidates", rejected);
                    return candidate;
                } catch (Exception failure) {
                    metadata.files.check(metadata.deadline); complete = false; reason = failure.getMessage();
                }
            }
        }
        search.put("complete", complete).put("reason", reason);
        throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VIVECRAFT, "PENDING", reason);
    }
    private void candidateDependencies(File jar, JSONObject candidate, String minecraft, ResolvedLoader selected,
                                       VrLoaderAdapters.Result support, LoaderMetadata metadata) throws Exception {
        List<File> jars = new ArrayList<>(); jars.add(jar);
        JSONArray required = support.required;
        JSONObject reviewed = profiles.profile(minecraft, selected.type);
        if ((selected.type.equals("fabric") || selected.type.equals("quilt")) && reviewed != null && reviewed.optJSONArray("requiredMods") != null)
            required = reviewed.getJSONArray("requiredMods");
        for (int i = 0; i < required.length(); i++) jars.add(metadata.files.fetch(required.getJSONObject(i), metadata.deadline));
        JSONObject context = new JSONObject().put("minecraftVersion", minecraft).put("loader", selected.type).put("loaderVersion", selected.version);
        if (support.compatibility.has("fabricLoaderVersion")) context.put("fabricCompatibilityVersion", support.compatibility.getString("fabricLoaderVersion"));
        if (selected.type.equals("vanilla")) context.put("loader", "fabric").put("loaderVersion", support.compatibility.getString("loaderVersion"));
        JSONArray translations = new JSONArray();
        if (support.compatibility.optString("type").equals("SINYTRA_CONNECTOR")) translations.put(new JSONObject().put("filename", jar.getName()).put("sha256", candidate.getJSONObject("artifact").getString("checksum")));
        ModDependencyGraph.validate(jars, context, candidate.getInt("minimumJava"), translations);
    }
    public JSONObject approvedContract(File jar) throws Exception {
        JSONArray contracts = manifest.data.getJSONObject("quest").optJSONArray("adapterContracts");
        if (contracts == null) contracts = new JSONArray().put(manifest.data.getJSONObject("quest").getJSONObject("adapterContract"));
        for (int i = 0; i < contracts.length(); i++) try {
            JSONObject contract = contracts.getJSONObject(i); QuestPublicProfileResolver.contract(jar, contract); return contract;
        } catch (IOException ignored) { }
        throw new VrRuntimeFailure(VrRuntimeFailure.Stage.QUEST_NATIVE, "PENDING", "Published Vivecraft Android/EGL/OpenXR ABI has no matching packaged Quest bridge");
    }
    public static int javaMinimum(String constraint) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9]+").matcher(constraint);
        return m.find() ? Integer.parseInt(m.group()) : 8;
    }
    public JSONObject recipe(JSONObject mc, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
        JSONObject component = component(mc.getString("id"), loader.type, loader.version, loader, MinecraftMetadata.javaMajor(mc), metadata);
        // The selected publisher jar is authoritative, including for previously pinned recipes.
        // Do not assume one minimum loader/Java version applies to every Vivecraft generation.
        File archive=metadata.files.fetch(component.getJSONObject("artifact"),metadata.deadline);
        if(!component.has("adapterContract"))component.put("adapterContract",approvedContract(archive));
        QuestPublicProfileResolver.contract(archive,component.getJSONObject("adapterContract"));
        if(!component.optString("bootstrap").equals("VANILLA_MAIN")&&!component.optString("bootstrap").equals("NATIVE_FML")){
            JSONObject declared=LoaderInstaller.json(archive,"fabric.mod.json").getJSONObject("depends");
            if(!ModDependencyGraph.compatible(mc.getString("id"),declared.get("minecraft")))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VIVECRAFT,"UNSUPPORTED","Selected Vivecraft artifact declares another Minecraft generation");
            component.put("depends",declared).put("minimumJava",QuestVivecraftSelection.javaVersion(declared,MinecraftMetadata.javaMajor(mc),manifest,loader));
        }
        if (loader.type.equals("vanilla") && !component.optString("bootstrap").equals("VANILLA_MAIN"))
            component.put("internalBootstrap", QuestVrBootstrap.internalFabric(mc.getString("id"), metadata));
        VrLoaderAdapters.Result support = VrLoaderAdapters.resolve(component, mc.getString("id"), loader, metadata);
        JSONObject template = profiles.profiles().getJSONObject(0), p = new JSONObject(template.toString());
        int major = loader.javaRequired(Math.max(MinecraftMetadata.javaMajor(mc), component.getInt("minimumJava"))); if (major == 16) major = 17;
        p.remove("fabricProfile"); p.remove("loaderProfile"); p.remove("fabricCompatibilityVersion");
        p.put("minecraftVersion", mc.getString("id")).put("loaderType", loader.type).put("loaderVersion", loader.version)
            .put("javaRuntime", new JSONObject().put("majorVersion", major).put("artifact", manifest.java(major, "arm64-v8a")))
            .put("questVivecraft", component.getJSONObject("artifact")).put("adapterContract", component.getJSONObject("adapterContract"))
            .put("vivecraftSelection", component.optJSONObject("selection"))
            .put("vivecraftVariant", support.variant).put("compatibilityRuntime", support.compatibility)
            .put("requiredMods", support.required).put("recommendedMods", new JSONArray()).put("status", "EXPERIMENTAL")
            .put("resolvedLoaderMetadata", loader.launch == null ? new JSONObject() : loader.launch)
            .put("loaderChecksums", new JSONObject()).put("loaders", new JSONArray()).put("recommendedLoader", loader.type.equals("fabric"))
            .put("validation", new JSONObject().put("headsetPassed", false).put("evidence", "").put("note", "Resolved Android OpenXR composition; physical VR gameplay unverified"));
        p.put("questRenderer", QuestRendererResolver.resolve(mc, template.getJSONObject("questRenderer")));
        JSONObject nativeGeneration=NativeRuntimeSelection.generation(manifest,new MinecraftVersionFamily(mc),"arm64-v8a");
        if(nativeGeneration!=null){
            LinkedHashMap<String,JSONObject> natives=new LinkedHashMap<>();JSONArray originalNatives=template.getJSONArray("nativeLibraries");
            for(int i=0;i<originalNatives.length();i++){JSONObject row=originalNatives.getJSONObject(i);natives.put(row.getString("filename"),row);}
            JSONArray selectedNatives=nativeGeneration.getJSONArray("nativeAssets");for(int i=0;i<selectedNatives.length();i++){JSONObject row=new JSONObject(selectedNatives.getJSONObject(i).toString()).put("location","MANAGED_NATIVE_GENERATION");natives.put(row.getString("filename"),row);}
            natives.put("libspudzware_lwjgl34.so",new JSONObject().put("filename","libspudzware_lwjgl34.so").put("abi","arm64-v8a").put("location","APK"));p.put("nativeLibraries",new JSONArray(natives.values())).put("nativeGeneration",nativeGeneration.getString("nativeGeneration"));
        }
        if (support.compatibility.has("fabricLoaderVersion")) p.put("fabricCompatibilityVersion", support.compatibility.getString("fabricLoaderVersion"));
        ResolvedLoader effective = QuestVrBootstrap.effective(loader, p);
        boolean internal = loader.type.equals("vanilla") && effective.launch != null;
        if (loader.type.equals("fabric") || loader.type.equals("quilt") || internal) {
            String root = loader.type.equals("quilt") ? "https://meta.quiltmc.org/v3" : "https://meta.fabricmc.net/v2";
            String bootstrapVersion = internal ? support.compatibility.getString("loaderVersion") : loader.version;
            String url = root + "/versions/loader/" + LoaderRegistry.minecraft(mc.getString("id")) + "/" + bootstrapVersion + "/profile/json";
            byte[] bytes = metadata.bytes(url);
            p.put("loaderProfile", new JSONObject().put("url", url).put("checksum", RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))).put("size", bytes.length));
            JSONObject pins = p.getJSONObject("loaderChecksums"); JSONArray libs = effective.launch.getJSONArray("libraries");
            for (int i = 0; i < libs.length(); i++) {
                JSONObject l = libs.getJSONObject(i), a = LoaderLibraries.artifact(l, null, metadata);
                File f = metadata.files.fetch(a, metadata.deadline);
                pins.put(l.getString("name"), new JSONObject().put("checksum", RuntimeFiles.sha256(f, metadata.deadline)).put("size", f.length()));
            }
        }
        JSONObject original=profiles.profile(mc.getString("id"),loader.type);if(original!=null){if(original.optJSONArray("recommendedMods")!=null)p.put("recommendedMods",original.getJSONArray("recommendedMods"));if((loader.type.equals("fabric")||loader.type.equals("quilt"))&&original.optJSONArray("requiredMods")!=null)p.put("requiredMods",original.getJSONArray("requiredMods"));}
        p.getJSONObject("controllerBindings").put("sourceRevision",component.getJSONObject("artifact").getString("sourceRevision"));
        QuestRuntimeContract.validate(p, manifest, mc); return p;
    }
}
