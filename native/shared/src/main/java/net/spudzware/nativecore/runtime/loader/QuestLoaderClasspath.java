package net.spudzware.nativecore.runtime.loader;

import net.spudzware.nativecore.runtime.MinecraftMetadata;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Merge inherited managed libraries for final Quest argv, without rewriting a receipt or JAR. */
public final class QuestLoaderClasspath {
    private QuestLoaderClasspath() {}
    private static String key(String coordinate)throws IOException {
        // Validate the entire coordinate, including classifier and extension.
        LoaderLibraries.path(coordinate);
        String[] extension=coordinate.split("@",-1),parts=extension[0].split(":",-1);
        return parts[0]+":"+parts[1]+":"+(parts.length==4?parts[3]:"")+":"+(extension.length==2?extension[1]:"jar");
    }
    private static boolean usable(JSONObject library,String abi)throws Exception {
        String name=library.getString("name");
        return MinecraftMetadata.allowed(library,abi)&&!MinecraftMetadata.desktopNative(name)&&!MinecraftMetadata.replacement(name);
    }
    public static List<String> resolve(JSONArray classpath,JSONObject minecraft,JSONObject loader,File cache,String abi)throws Exception {
        List<String> original=new ArrayList<>();for(int i=0;i<classpath.length();i++)original.add(classpath.getString(i));
        JSONArray inherited=minecraft.optJSONArray("libraries"),selected=loader==null?null:loader.optJSONArray("libraries");
        String root=loader==null?"":loader.optString("spudzwareLibraryRoot");
        if(cache==null||inherited==null||selected==null||root.isEmpty())return original;
        Set<String> present=new HashSet<>();for(String path:original)present.add(new File(path).getCanonicalPath());
        Map<String,String> replacements=new LinkedHashMap<>(),coordinates=new HashMap<>();Set<String> loaderPaths=new HashSet<>();
        for(int i=0;i<selected.length();i++){
            JSONObject library=selected.getJSONObject(i);if(!usable(library,abi))continue;
            String name=library.getString("name"),identity=key(name),path=new File(root,LoaderLibraries.path(name)).getCanonicalPath();
            String previous=coordinates.put(identity,name);
            if(previous!=null&&!previous.equals(name))throw new IOException("Selected loader declares conflicting library versions: "+previous+" and "+name);
            replacements.put(identity,path);loaderPaths.add(path);
        }
        Set<String> superseded=new HashSet<>();
        Map<String,File> namedInherited=new HashMap<>();
        boolean forgeBootstrap="cpw.mods.bootstraplauncher.BootstrapLauncher".equals(loader.optString("mainClass"));
        if(forgeBootstrap){
            String version=minecraft.optString("id");
            String filename=version+".jar";
            File vanillaClient=new File(new File(root).getParentFile(),"client.jar").getCanonicalFile();
            if(present.contains(vanillaClient.getPath())&&version.matches("[A-Za-z0-9][A-Za-z0-9._+-]*")
                    &&ignoresVanillaClient(loader,abi,filename)){
                String hash=minecraft.getJSONObject("downloads").getJSONObject("client").getString("sha1").toLowerCase(Locale.ROOT);
                if(!hash.matches("[a-f0-9]{40}"))throw new IOException("Vanilla client has no exact managed artifact identity");
                namedInherited.put(vanillaClient.getPath(),RuntimeFiles.safe(cache,"forge-library-names/"+hash+"/"+filename));
            }
        }
        for(int i=0;i<inherited.length();i++){
            JSONObject library=inherited.getJSONObject(i);if(!usable(library,abi))continue;
            String name=library.getString("name"),identity=key(name),replacement=replacements.get(identity);
            if(replacement==null&&!forgeBootstrap)continue;
            JSONObject downloads=library.optJSONObject("downloads"),artifact=downloads==null?null:downloads.optJSONObject("artifact");
            String hash=artifact==null?"":artifact.optString("sha1").toLowerCase(Locale.ROOT);
            if(!hash.matches("[a-f0-9]{40}")){
                if(replacement!=null)throw new IOException("Inherited library has no exact managed artifact identity");
                continue;
            }
            String inheritedPath=new File(new File(cache,"artifacts"),hash).getCanonicalPath();
            if(!present.contains(inheritedPath)||inheritedPath.equals(replacement))continue;
            if(replacement==null){
                // Forge derives automatic module names and its ignore list from Maven filenames.
                String filename=new File(LoaderLibraries.path(name)).getName();
                if(filename.endsWith(".jar"))namedInherited.put(inheritedPath,RuntimeFiles.safe(cache,"forge-library-names/"+hash+"/"+filename));
                continue;
            }
            if(!present.contains(replacement))throw new IOException("Selected loader library is absent from the validated classpath: "+coordinates.get(identity));
            superseded.add(inheritedPath);
        }
        List<String> merged=new ArrayList<>();Set<String> keptLoaderPaths=new HashSet<>();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        for(String path:original){
            String canonical=new File(path).getCanonicalPath();
            if(superseded.contains(canonical))continue;
            if(loaderPaths.contains(canonical)&&!keptLoaderPaths.add(canonical))continue;
            File named=namedInherited.get(canonical);
            if(named==null)merged.add(path);
            else {
                String hash=named.getParentFile().getName();
                if(!named.isFile()||!hash.equals(RuntimeFiles.hash(named,hash,deadline))){
                    RuntimeFiles.copy(new File(canonical),named);
                    if(!hash.equals(RuntimeFiles.hash(named,hash,deadline)))throw new IOException("Forge library checksum mismatch: "+named.getName());
                }
                merged.add(named.getPath());
            }
        }
        return merged;
    }

    private static boolean ignoresVanillaClient(JSONObject loader,String abi,String filename)throws Exception{
        String prefix="-DignoreList=";
        for(String argument:MinecraftMetadata.arguments(loader,"jvm",abi)){
            if(!argument.startsWith(prefix))continue;
            List<String> ignored=Arrays.asList(argument.substring(prefix.length()).split(","));
            return ignored.contains(filename)||ignored.contains("${version_name}.jar");
        }
        return false;
    }
}
