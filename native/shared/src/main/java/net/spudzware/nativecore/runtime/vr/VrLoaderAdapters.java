package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;
import java.util.jar.JarFile;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;
import java.util.zip.*;

/** Separate VR bootstraps; FML retains its real selected loader and uses an explicit translation layer. */
public final class VrLoaderAdapters {
    public static final class Result {
        public final String variant;
        public final JSONObject compatibility;
        public final JSONArray required;
        Result(String variant, JSONObject compatibility, JSONArray required) { this.variant = variant; this.compatibility = compatibility; this.required = required; }
    }
    public interface Adapter { Result resolve(JSONObject component, String minecraft, ResolvedLoader loader, LoaderMetadata metadata) throws Exception; }
    private static final Map<String, Adapter> ADAPTERS = new LinkedHashMap<>();
    static { ADAPTERS.put("vanilla", new VanillaVrAdapter()); ADAPTERS.put("fabric", new FabricVrAdapter()); ADAPTERS.put("quilt", new QuiltVrAdapter()); ADAPTERS.put("forge", new ForgeVrAdapter()); ADAPTERS.put("neoforge", new NeoForgeVrAdapter()); }
    public static Result resolve(JSONObject component, String minecraft, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
        Adapter adapter = ADAPTERS.get(loader.type);
        if (adapter == null) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER, "UNSUPPORTED", "Unknown selected loader " + loader.type);
        return adapter.resolve(component, minecraft, loader, metadata);
    }
    public static Set<String> types() { return Collections.unmodifiableSet(ADAPTERS.keySet()); }
    public static final class VanillaVrAdapter implements Adapter {
        public Result resolve(JSONObject c, String mc, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
            JSONObject bootstrap = c.optJSONObject("internalBootstrap");
            if (bootstrap != null) {
                QuestVrBootstrap.require(bootstrap, mc, bootstrap.getJSONObject("launchMetadata"));
                fabricRequirement(c, bootstrap.getString("loaderVersion"));
                return new Result("VANILLA_INTERNAL_FABRIC_OPENXR", bootstrap, new JSONArray());
            }
            if (!c.optString("bootstrap").equals("VANILLA_MAIN") || !c.optString("mainClass").matches("[A-Za-z_$][A-Za-z0-9_.$]+"))
                throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VIVECRAFT, "PENDING", "No loader-free mobile OpenXR Vivecraft bootstrap exists for " + mc);
            return new Result("VANILLA_OPENXR_MAIN", new JSONObject().put("type", "VANILLA_MAIN").put("mainClass", c.getString("mainClass")), new JSONArray());
        }
    }
    private static void fabricRequirement(JSONObject component, String version) throws Exception {
        Object rule = component.getJSONObject("depends").opt("fabricloader");
        if (rule != null && !ModDependencyGraph.compatible(version, rule)) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER, "UNSUPPORTED", "Selected bootstrap version " + version + " does not satisfy Vivecraft's Fabric API requirement " + rule);
    }
    public static final class FabricVrAdapter implements Adapter {
        public Result resolve(JSONObject c, String mc, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
            fabricRequirement(c, loader.version);
            if (loader.launch == null || !loader.launch.optString("mainClass").contains("KnotClient")) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER, "BROKEN", "Fabric client entrypoint missing");
            return new Result("FABRIC_OPENXR", new JSONObject().put("type", "FABRIC").put("fabricLoaderVersion", loader.version), new JSONArray());
        }
    }
    public static final class QuiltVrAdapter implements Adapter {
        public Result resolve(JSONObject c, String mc, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
            if (loader.launch == null || !loader.launch.optString("mainClass").startsWith("org.quiltmc.")) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER, "BROKEN", "Actual Quilt entrypoint missing");
            String provided = ""; JSONArray libs = loader.launch.getJSONArray("libraries");
            for (int i = 0; i < libs.length(); i++) if (libs.getJSONObject(i).getString("name").startsWith("org.quiltmc:quilt-loader:")) {
                File jar = metadata.files.fetch(LoaderLibraries.artifact(libs.getJSONObject(i), null, metadata), metadata.deadline);
                JSONArray aliases = LoaderInstaller.json(jar, "quilt.mod.json").getJSONObject("quilt_loader").getJSONArray("provides");
                for (int j = 0; j < aliases.length(); j++) if (aliases.optJSONObject(j) != null && aliases.getJSONObject(j).optString("id").equals("fabricloader")) provided = aliases.getJSONObject(j).getString("version");
            }
            if (provided.isEmpty()) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY, "UNSUPPORTED", "Selected Quilt loader does not declare Fabric-style compatibility");
            fabricRequirement(c, provided);
            return new Result("QUILT_FABRIC_MODULES_OPENXR", new JSONObject().put("type", "QUILT").put("fabricLoaderVersion", provided).put("actualEntrypoint", loader.launch.getString("mainClass")), new JSONArray());
        }
    }
    public static final class ForgeVrAdapter implements Adapter {
        public Result resolve(JSONObject c, String mc, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
            if(c.optString("bootstrap").equals("NATIVE_FML"))return nativeFml(c,mc,loader,metadata);
            return connector(c, mc, loader, metadata, "FORGE_CONNECTOR_OPENXR");
        }
    }
    public static final class NeoForgeVrAdapter implements Adapter {
        public Result resolve(JSONObject c, String mc, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
            if(c.optString("bootstrap").equals("NATIVE_FML"))return nativeFml(c,mc,loader,metadata);
            return connector(c, mc, loader, metadata, "NEOFORGE_CONNECTOR_OPENXR");
        }
    }
    private static Result nativeFml(JSONObject component,String mc,ResolvedLoader loader,LoaderMetadata metadata)throws Exception {
        if(!loader.type.equals(component.getString("nativeLoader"))||loader.installer==null||loader.archive==null)throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER,"BROKEN","Native mobile FML component and selected client installer disagree");
        File jar=metadata.files.fetch(component.getJSONObject("artifact"),metadata.deadline);String name=loader.type.equals("forge")?"META-INF/mods.toml":"META-INF/neoforge.mods.toml";JSONArray requirements=new JSONArray();
        try(ZipFile zip=new ZipFile(jar)){
            ZipEntry entry=zip.getEntry(name);if(entry==null||zip.getEntry("fabric.mod.json")!=null)throw new IOException("Native mobile FML component has no matching loader metadata");
            try(InputStream in=zip.getInputStream(entry);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){metadata.files.check(metadata.deadline);if(out.size()+n>2*1024*1024)throw new IOException("Native FML metadata exceeds budget");out.write(b,0,n);}validateFmlToml(out.toString("UTF-8"),mc,loader.type,loader.version,requirements);}
        }
        Set<String> declared=new HashSet<>();for(int i=0;i<requirements.length();i++)declared.add(requirements.getJSONObject(i).getString("component"));if(!declared.contains("minecraft")||!declared.contains(loader.type))throw new IOException("Native FML component lacks exact Minecraft/loader requirements");
        JSONObject bridge=new JSONObject().put("type","NATIVE_FML").put("loaderType",loader.type).put("loaderVersion",loader.version).put("declaredPlatformRequirements",requirements).put("artifact",component.getJSONObject("artifact"));
        return new Result(loader.type.toUpperCase(Locale.ROOT)+"_NATIVE_OPENXR",bridge,new JSONArray());
    }
    private static Result connector(JSONObject component, String mc, ResolvedLoader loader, LoaderMetadata metadata, String variant) throws Exception {
        if (loader.installer == null || loader.archive == null) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER, "BROKEN", "Selected FML client installer metadata is incomplete");
        JSONArray mods = new JSONArray(); Set<String> seen = new HashSet<>();
        // NeoForge's 1.20.1 fork still publishes the Forge FML namespace. Its own
        // installer and selected version remain authoritative; later NeoForge is separate.
        String metadataLoader = legacyNeoForgeNamespace(mc, loader.type) ? "forge" : loader.type;
        JSONObject connector = project("u58R1TMW", mc, metadataLoader, metadata);
        add(connector, mc, metadataLoader, metadata, mods, seen, 0);
        JSONObject artifact = mods.getJSONObject(0); File jar = metadata.files.fetch(artifact, metadata.deadline);
        String version; try (JarFile zip = new JarFile(jar)) { version = zip.getManifest().getMainAttributes().getValue("Fabric-Loader-Version"); }
        if (version == null || version.isEmpty()) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY, "PENDING", "Connector does not declare its Fabric bootstrap API version");
        fabricRequirement(component, version);
        JSONArray requirements = new JSONArray();
        for(int i=0;i<mods.length();i++) {
            File dependency=metadata.files.fetch(mods.getJSONObject(i),metadata.deadline);
            scanFml(new FileInputStream(dependency),mc,loader.type,loader.version,metadata,requirements,0,new long[]{0});
        }
        return new Result(variant, new JSONObject().put("type", "SINYTRA_CONNECTOR").put("loaderType", loader.type)
            .put("loaderVersion", loader.version).put("version", connector.getString("version_number"))
            .put("fabricLoaderVersion", version).put("platformMetadataLoader", metadataLoader).put("scope", "PINNED_RUNTIME_COMPONENTS_ONLY")
            .put("source", "https://github.com/Sinytra/Connector").put("license", "MIT").put("declaredPlatformRequirements",requirements).put("artifacts", mods), mods);
    }
    /** Read the actual service bootstrap's nested mod metadata before accepting a manually selected FML version. */
    private static void scanFml(InputStream input,String mc,String loader,String version,LoaderMetadata metadata,JSONArray requirements,int depth,long[] budget)throws Exception {
        if(depth>4)throw new IOException("FML compatibility metadata nesting exceeds budget");
        try(ZipInputStream zip=new ZipInputStream(input)) {
            ZipEntry entry;int count=0;
            while((entry=zip.getNextEntry())!=null) {
                metadata.files.check(metadata.deadline);if(++count>20000)throw new IOException("FML compatibility archive exceeds entry budget");
                boolean toml=entry.getName().equals("META-INF/mods.toml")||entry.getName().equals("META-INF/neoforge.mods.toml"),nested=entry.getName().endsWith(".jar");
                if(!toml&&!nested)continue;
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[32768];int n;
                while((n=zip.read(bytes))!=-1){metadata.files.check(metadata.deadline);budget[0]+=n;if(out.size()+n>(toml?2*1024*1024:64*1024*1024)||budget[0]>192L*1024*1024)throw new IOException("FML compatibility metadata exceeds byte budget");out.write(bytes,0,n);}
                if(nested)scanFml(new ByteArrayInputStream(out.toByteArray()),mc,loader,version,metadata,requirements,depth+1,budget);
                else validateFmlToml(new String(out.toByteArray(),StandardCharsets.UTF_8),mc,loader,version,requirements);
            }
        }
    }
    public static void validateFmlToml(String toml,String mc,String loader,String version,JSONArray requirements)throws Exception {
        String[] sections=toml.split("(?m)^\\s*(?=\\[\\[)");
        for(String section:sections) {
            if(!section.trim().startsWith("[[dependencies."))continue;
            Map<String,String> values=new HashMap<>();Matcher lines=Pattern.compile("(?m)^\\s*(modId|mandatory|type|versionRange|side)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s#]+))").matcher(section);
            while(lines.find())values.put(lines.group(1),lines.group(2)!=null?lines.group(2):lines.group(3)!=null?lines.group(3):lines.group(4));
            boolean required=values.containsKey("mandatory")?values.get("mandatory").equals("true"):values.getOrDefault("type","required").equals("required");
            if(!required||values.getOrDefault("side","BOTH").equals("SERVER"))continue;
            String id=values.get("modId"),range=values.getOrDefault("versionRange","*");
            if(!Arrays.asList("forge","neoforge","minecraft").contains(id))continue;
            if((id.equals("forge")||id.equals("neoforge"))&&!id.equals(loader)&&!(id.equals("forge")&&legacyNeoForgeNamespace(mc,loader)))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY,"UNSUPPORTED","Compatibility component requires "+id+", selected "+loader);
            String actual=id.equals("minecraft")?mc:version;
            requirements.put(new JSONObject().put("component",id).put("range",range).put("selected",actual));
            if(!mavenRange(actual,range))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY,"UNSUPPORTED","Compatibility component requires "+id+" "+range+", selected "+actual);
        }
    }
    private static boolean legacyNeoForgeNamespace(String mc, String loader) {
        return mc.equals("1.20.1") && loader.equals("neoforge");
    }
    public static boolean mavenRange(String actual,String requested)throws Exception {
        String range=requested.trim();if(range.isEmpty()||range.equals("*"))return true;
        if(!range.startsWith("[")&&!range.startsWith("("))return actual.equals(range);
        Matcher parts=Pattern.compile("([\\[(])([^\\[\\]()]*)([\\])])").matcher(range);int end=0;boolean allowed=false;
        while(parts.find()) {
            if(!range.substring(end,parts.start()).replace(",","").trim().isEmpty())throw new IOException("Unrecognized FML dependency range "+range);
            end=parts.end();String[] bounds=parts.group(2).split(",",-1);
            if(bounds.length==1){allowed|=parts.group(1).equals("[")&&parts.group(3).equals("]")&&LoaderMetadata.compare(actual,bounds[0].trim())==0;continue;}
            if(bounds.length!=2)throw new IOException("Unrecognized FML dependency range "+range);
            String low=bounds[0].trim(),high=bounds[1].trim();int a=low.isEmpty()?1:LoaderMetadata.compare(actual,low),b=high.isEmpty()?-1:LoaderMetadata.compare(actual,high);
            allowed|=(low.isEmpty()||a>0||a==0&&parts.group(1).equals("["))&&(high.isEmpty()||b<0||b==0&&parts.group(3).equals("]"));
        }
        if(end!=range.length())throw new IOException("Unrecognized FML dependency range "+range);return allowed;
    }
    private static JSONObject project(String project, String mc, String loader, LoaderMetadata metadata) throws Exception {
        String query = "?game_versions=" + URLEncoder.encode(new JSONArray().put(mc).toString(), "UTF-8") + "&loaders=" + URLEncoder.encode(new JSONArray().put(loader).toString(), "UTF-8");
        JSONArray rows = (JSONArray)metadata.json("https://api.modrinth.com/v2/project/" + project + "/version" + query);
        for (int i = 0; i < rows.length(); i++) { JSONObject r = rows.getJSONObject(i);
            if (contains(r.getJSONArray("game_versions"), mc) && contains(r.getJSONArray("loaders"), loader)) return r;
        }
        throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY, "PENDING", "No published " + project + " compatibility component targets Minecraft " + mc + " + " + loader);
    }
    private static boolean contains(JSONArray array, String value) { for (int i = 0; i < array.length(); i++) if (value.equals(array.optString(i))) return true; return false; }
    private static void add(JSONObject row, String mc, String loader, LoaderMetadata metadata, JSONArray mods, Set<String> seen, int depth) throws Exception {
        if (depth > 6 || seen.size() > 32) throw new IOException("VR compatibility dependency graph exceeds budget");
        if (!seen.add(row.getString("id"))) return;
        if (!contains(row.getJSONArray("game_versions"), mc) || !contains(row.getJSONArray("loaders"), loader)) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY, "UNSUPPORTED", "Compatibility dependency targets another Minecraft/loader");
        JSONArray files = row.getJSONArray("files"); JSONObject file = null;
        for (int i = 0; i < files.length(); i++) if (files.getJSONObject(i).optBoolean("primary")) file = files.getJSONObject(i);
        if (file == null && files.length() == 1) file = files.getJSONObject(0);
        if (file == null || !file.getString("filename").endsWith(".jar")) throw new IOException("Compatibility component has no unambiguous primary jar");
        JSONObject artifact = new JSONObject().put("filename", file.getString("filename")).put("url", file.getString("url"))
            .put("checksum", file.getJSONObject("hashes").getString("sha512")).put("size", file.getLong("size"))
            .put("projectId", row.getString("project_id")).put("versionId", row.getString("id"))
            .put("version", row.getString("version_number")).put("runtimeOwned", true);
        MobileModPolicy.inspect(metadata.files.fetch(artifact, metadata.deadline)); mods.put(artifact);
        JSONArray dependencies = row.getJSONArray("dependencies");
        for (int i = 0; i < dependencies.length(); i++) { JSONObject d = dependencies.getJSONObject(i);
            if (!d.optString("dependency_type").equals("required")) continue;
            JSONObject child = !d.isNull("version_id") && !d.optString("version_id").isEmpty()
                ? (JSONObject)metadata.json("https://api.modrinth.com/v2/version/" + d.getString("version_id"))
                : project(d.getString("project_id"), mc, loader, metadata);
            add(child, mc, loader, metadata, mods, seen, depth + 1);
        }
    }
}
