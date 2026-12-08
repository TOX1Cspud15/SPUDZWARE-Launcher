package net.spudzware.nativecore.runtime;
import android.content.Context;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Lazy upstream recipes, accepted only when the approved Android bridge and XR bindings match. */
public final class QuestPublicProfileResolver {
    private QuestPublicProfileResolver(){}
    private static File folder(Context c){return new File(c.getFilesDir(),"quest-public-runtime-profiles");}
    private static String hash(byte[] bytes)throws Exception{return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    private static byte[] entry(ZipFile zip,String name)throws Exception{ZipEntry e=zip.getEntry(name);if(e==null)throw new IOException("Quest mobile adapter class missing: "+name);try(InputStream in=zip.getInputStream(e)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){RuntimeValidation.check();if(out.size()+n>12*1024*1024||Thread.currentThread().isInterrupted())throw new IOException("Quest ABI inspection budget");out.write(b,0,n);}return out.toByteArray();}}
    public static void contract(File jar,JSONObject approved)throws Exception{
        RuntimeValidation.at("Vivecraft / OpenXR ABI contract",jar);try(ZipFile zip=new ZipFile(jar)){JSONObject classes=approved.getJSONObject("classes");Iterator<String> keys=classes.keys();while(keys.hasNext()){RuntimeValidation.check();String n=keys.next();if(!hash(entry(zip,n)).equals(classes.getString(n)))throw new IOException("Published Quest component changed its Android bridge ABI: "+n);}
            String mode=approved.optString("bindingMode","NESTED_JARS");
            if(mode.equals("ROOT_SHADED")){
                JSONObject bindings=approved.getJSONObject("bindingClasses");
                if(bindings.length()==0||!bindings.has("org/lwjgl/openxr/XR.class")||!bindings.has("org/lwjgl/openxr/XRCapabilities.class"))throw new IOException("Root OpenXR binding contract is incomplete");
                Iterator<String> names=bindings.keys();Set<String> expected=new HashSet<>();
                while(names.hasNext()){RuntimeValidation.check();String name=names.next();String pin=bindings.getString(name);if(!name.startsWith("org/lwjgl/openxr/")||!name.endsWith(".class")||!pin.matches("[a-f0-9]{64}"))throw new IOException("Invalid root OpenXR binding class pin");if(!hash(entry(zip,name)).equals(pin))throw new IOException("Root OpenXR binding class differs from this APK: "+name);expected.add(name);}
                Set<String> found=new HashSet<>();Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){RuntimeValidation.check();String name=entries.nextElement().getName();if(name.startsWith("org/lwjgl/openxr/")&&name.endsWith(".class")){if(!found.add(name)||!expected.contains(name))throw new IOException("Unapproved or duplicate root OpenXR binding class: "+name);}}
                if(found.size()!=expected.size())throw new IOException("Incomplete root OpenXR binding generation");return;
            }
            if(!mode.equals("NESTED_JARS"))throw new IOException("Unknown OpenXR binding mode: "+mode);
            JSONObject bindings=approved.optJSONObject("bindings");Set<String> checked=new HashSet<>();
            boolean binding=false;Enumeration<? extends ZipEntry> rows=zip.entries();while(rows.hasMoreElements()){RuntimeValidation.check();String n=rows.nextElement().getName();if(n.endsWith(".jar")&&n.contains("openxr")&&!n.contains("natives-")){String pin=bindings==null?approved.getString("openxrBindingSha256"):bindings.optString(n);if(!hash(entry(zip,n)).equals(pin))throw new IOException("Published Quest OpenXR Java/native binding generation differs from this APK");binding=true;checked.add(n);}}if(!binding||bindings!=null&&checked.size()!=bindings.length())throw new IOException("Published Quest component has no complete approved OpenXR Java binding set");
        }
    }
    public static QuestVersionManifest overlay(Context c,QuestVersionManifest base,RuntimeManifest manifest)throws Exception{
        LinkedHashMap<String,JSONObject> combined=new LinkedHashMap<>();JSONArray original=base.profiles();
        for(int i=0;i<original.length();i++){JSONObject p=original.getJSONObject(i);combined.put(p.getString("minecraftVersion")+"/"+p.getString("loaderType"),p);}
        File[] saved=folder(c).listFiles();int count=0;
        if(saved!=null)for(File f:saved){
            if(++count>512)break;if(!f.getName().endsWith(".json"))continue;
            try{
                JSONObject p=RuntimeFiles.object(f);QuestRuntimeContract.validate(p,manifest,null);
                String key=p.getString("minecraftVersion")+"/"+p.getString("loaderType");JSONObject previous=combined.get(key);
                if(previous==null||!previous.optString("status").equals("BROKEN")&&!QuestVRCompatibilityResolver.verified(previous)
                    &&(p.optLong("cachedAt")>previous.optLong("cachedAt")||LoaderMetadata.compare(p.optString("loaderVersion"),previous.optString("loaderVersion"))>0))combined.put(key,p);
            }catch(Exception invalid){}
        }
        return new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision",base.revision).put("profiles",new JSONArray(combined.values())));
    }
    public static JSONObject resolve(Context c,String mc,String loader,JSONObject minecraft,QuestVersionManifest bundled,RuntimeManifest manifest,LoaderMetadata metadata)throws Exception{
        if(!Arrays.asList("fabric","quilt").contains(loader))throw new IOException(QuestVersionManifest.missingReason(mc,loader));
        if(!new MinecraftVersionFamily(minecraft).implemented)throw new IOException(new MinecraftVersionFamily(minecraft).pendingReason());
        JSONObject template=null;JSONArray recipes=bundled.profiles();for(int i=0;i<recipes.length();i++){JSONObject p=recipes.getJSONObject(i);if(p.optString("loaderType").equals("fabric")&&p.has("adapterContract")){template=p;break;}}
        if(template==null)throw new IOException("Approved mobile adapter contract missing");
        JSONObject approved=manifest.data.getJSONObject("quest").getJSONObject("adapterContract");JSONObject component=null;String revision="";File archive=null;
        java.util.regex.Pattern tag=java.util.regex.Pattern.compile("(?:^|[^0-9])"+java.util.regex.Pattern.quote(mc)+"(?:$|[^0-9.])");
        String failure="No published Quest OpenXR artifact declares Minecraft "+mc;
        for(int page=1;page<=3&&component==null;page++){
            JSONArray releases=(JSONArray)metadata.json("https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/releases?per_page=100&page="+page);
            for(int i=0;i<releases.length()&&component==null;i++){JSONObject release=releases.getJSONObject(i);if(release.optBoolean("draft")||release.optBoolean("prerelease")||!tag.matcher(release.optString("tag_name")).find())continue;JSONArray assets=release.getJSONArray("assets");
                for(int j=0;j<assets.length();j++){JSONObject a=assets.getJSONObject(j);if(!a.optString("name").toLowerCase(Locale.ROOT).endsWith(".jar")||a.optLong("size")>32L*1024*1024)continue;
                    try{String url=a.getString("browser_download_url");byte[] bytes=metadata.files.read(url,32*1024*1024,metadata.deadline);String pin=hash(bytes);String digest=a.optString("digest");if(!digest.isEmpty()&&!digest.equals("null")&&!digest.equals("sha256:"+pin))throw new IOException("GitHub artifact digest mismatch");
                        File jar=new File(folder(c),pin+".jar");jar.getParentFile().mkdirs();try(OutputStream out=new FileOutputStream(jar)){out.write(bytes);}contract(jar,approved);JSONObject mod=LoaderInstaller.json(jar,"fabric.mod.json");JSONObject dep=mod.getJSONObject("depends");Object declared=dep.get("minecraft");if(!ModDependencyGraph.compatible(mc,declared))continue;
                        JSONObject ref=(JSONObject)metadata.json("https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/git/ref/tags/"+java.net.URLEncoder.encode(release.getString("tag_name"),"UTF-8"));JSONObject object=ref.getJSONObject("object");if(object.getString("type").equals("tag"))object=((JSONObject)metadata.json(object.getString("url"))).getJSONObject("object");if(!object.getString("type").equals("commit"))throw new IOException("Quest upstream source commit unresolved");revision=object.getString("sha");archive=jar;
                        component=new JSONObject(template.getJSONObject("questVivecraft").toString()).put("url",url).put("checksum",pin).put("size",bytes.length).put("version",mod.getString("version")).put("filename","Vivecraft-"+mc+".jar").put("sourceRevision",revision);break;
                    }catch(Exception e){metadata.files.check(metadata.deadline);failure=e.getMessage();}
                }
            }if(releases.length()<100)break;
        }
        if(component==null)throw new IOException(failure);
        ResolvedLoader resolved=new LoaderRegistry().resolve(loader,mc,"",metadata);JSONObject profile=new JSONObject(template.toString());profile.remove("fabricProfile");
        String profileUrl=(loader.equals("fabric")?"https://meta.fabricmc.net/v2":"https://meta.quiltmc.org/v3")+"/versions/loader/"+LoaderRegistry.minecraft(mc)+"/"+resolved.version+"/profile/json";byte[] launch=metadata.bytes(profileUrl);JSONObject pins=new JSONObject();JSONArray libs=resolved.launch.getJSONArray("libraries");
        for(int i=0;i<libs.length();i++){JSONObject l=libs.getJSONObject(i),a=LoaderLibraries.artifact(l,null,metadata);File f=metadata.files.fetch(a,metadata.deadline);pins.put(l.getString("name"),new JSONObject().put("checksum",RuntimeFiles.sha256(f,metadata.deadline)).put("size",f.length()));}
        int major=MinecraftMetadata.javaMajor(minecraft);String required=LoaderInstaller.json(archive,"fabric.mod.json").getJSONObject("depends").optString("java");java.util.regex.Matcher m=java.util.regex.Pattern.compile("[0-9]+").matcher(required);if(m.find())major=Math.max(major,Integer.parseInt(m.group()));if(major==16)major=17;
        profile.put("minecraftVersion",mc).put("loaderType",loader).put("loaderVersion",resolved.version).put("loaderProfile",new JSONObject().put("url",profileUrl).put("checksum",hash(launch)).put("size",launch.length)).put("loaderChecksums",pins).put("questVivecraft",component).put("adapterContract",approved).put("javaRuntime",new JSONObject().put("majorVersion",major).put("artifact",manifest.java(major,"arm64-v8a"))).put("requiredMods",new JSONArray()).put("recommendedMods",new JSONArray()).put("loaders",new JSONArray()).put("status","EXPERIMENTAL").put("recommendedLoader",loader.equals("fabric")).put("validation",new JSONObject().put("headsetPassed",false).put("evidence","").put("note","Public upstream components and approved ABI assembled; no physical device/gameplay acceptance"));
        QuestRuntimeContract.validate(profile,manifest,minecraft);RuntimeFiles.write(new File(folder(c),hash((mc+"/"+loader).getBytes(StandardCharsets.UTF_8))+".json"),profile);return profile;
    }
}
