package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import net.spudzware.nativecore.ContentPolicy;

/** Modrinth format v1 client importer. Review is read-only; all extraction remains in a staging directory. */
public final class ModpackImport {
    static final String EMI_STATE = "emi.json";
    private ModpackImport() {}
    /** Pack-owned folders outside the standard game content directories. */
    static boolean extraPackDirectory(String path){
        return path.startsWith("defaultconfigs/")||path.startsWith("kubejs/")
            ||path.startsWith("scripts/")||path.startsWith("patchouli_books/")
            ||path.startsWith("global_packs/optional_data/")||path.startsWith("global_packs/required_data/")
            ||path.startsWith("global_packs/required_resources/");
    }
    public static String path(String value)throws Exception {
        ContentPolicy.archivePath(value);if(value.indexOf('\0')>=0||value.endsWith("/")||value.length()>240)throw new IOException("Invalid pack file path.");
        if(!(value.startsWith("mods/")||value.startsWith("config/")||value.startsWith("resourcepacks/")||value.startsWith("shaderpacks/")||value.startsWith("resources/")||extraPackDirectory(value)||value.equals("options.txt")||value.equals(EMI_STATE)))throw new IOException("Pack path is not a managed client file; worlds and launcher data are protected: "+value);
        String lower=value.toLowerCase(Locale.ROOT);if(lower.endsWith(".dll")||lower.endsWith(".so")||lower.endsWith(".dylib")||lower.endsWith(".exe")||lower.endsWith(".sh")||lower.endsWith(".bat")||lower.endsWith(".cmd")||lower.endsWith(".ps1")||lower.endsWith(".msi")||lower.endsWith(".apk")||lower.endsWith(".aab")||lower.endsWith(".dex")||lower.endsWith(".class")||lower.endsWith(".com")||lower.endsWith(".jar")&&!value.startsWith("mods/"))throw new IOException("Native/executable pack override requires a reviewed mobile port.");
        if(value.startsWith("mods/")&&(!value.endsWith(".jar")||value.substring(5).contains("/")))throw new IOException("Pack mods must be direct JAR files.");return value;
    }
    /** Zero or omitted progress metadata still requires a bounded, checksum-pinned download. */
    private static long downloadSize(JSONObject file,String path)throws IOException {
        if(!file.has("fileSize")||file.isNull("fileSize"))return -1;
        Object value=file.opt("fileSize");
        long size;
        try {
            if(!(value instanceof Number))throw new NumberFormatException();
            size=Long.parseLong(value.toString());
        } catch(NumberFormatException invalid) {
            throw new IOException("Pack file size must be a whole number: "+path);
        }
        if(size<0)throw new IOException("Pack file size is negative: "+path);
        if(size>RuntimeFiles.MAX_ARTIFACT_BYTES)
            throw new IOException("Pack file exceeds the 512 MiB download limit: "+path);
        return size==0?-1:size;
    }
    public static JSONObject review(File archive)throws Exception {
        ContentPolicy.inspect(archive,true);try(ZipFile zip=new ZipFile(archive)){
            ZipEntry entry=zip.getEntry("modrinth.index.json");if(entry==null||entry.getSize()>4*1024*1024)throw new IOException("Missing or oversized pack index.");JSONObject index=new JSONObject(new String(read(zip.getInputStream(entry),4*1024*1024),StandardCharsets.UTF_8));
            if(index.getInt("formatVersion")!=1||!index.getString("game").equals("minecraft"))throw new IOException("Unsupported modpack format / game.");JSONObject dependencies=index.getJSONObject("dependencies");String mc=ContentPolicy.minecraftId(dependencies.getString("minecraft")),loader="vanilla",loaderVersion="";int count=0;
            for(String key:new String[]{"fabric-loader","quilt-loader","forge","neoforge"})if(dependencies.has(key)){count++;loader=key.equals("fabric-loader")?"fabric":key.equals("quilt-loader")?"quilt":key;loaderVersion=dependencies.getString(key);}
            if(count>1||!loaderVersion.matches("[A-Za-z0-9_.+\\-]{0,80}"))throw new IOException("Ambiguous or invalid modpack loader.");
            JSONArray files=index.getJSONArray("files");if(files.length()>5000)throw new IOException("Pack file budget exceeded.");Set<String> paths=new HashSet<>();long bytes=0;int optional=0,unknownSizes=0;
            for(int i=0;i<files.length();i++){JSONObject f=files.getJSONObject(i);String p=path(f.getString("path"));if(!paths.add(p))throw new IOException("Duplicate pack file path.");JSONObject env=f.optJSONObject("env");String client=env==null?"required":env.optString("client","required");if(!Arrays.asList("required","optional","unsupported").contains(client))throw new IOException("Invalid client environment.");if(client.equals("unsupported"))continue;if(client.equals("optional"))optional++;
                JSONObject hashes=f.getJSONObject("hashes");String pin=hashes.optString("sha512",hashes.optString("sha1"));RuntimeFiles.algorithm(pin);JSONArray downloads=f.getJSONArray("downloads");if(downloads.length()==0||downloads.length()>8)throw new IOException("Invalid pack download list.");for(int n=0;n<downloads.length();n++)ContentPolicy.url(downloads.getString(n),true);long size=downloadSize(f,p);if(size<0)unknownSizes++;else bytes+=size;
            }
            return new JSONObject().put("name",index.optString("name","Modpack")).put("minecraftVersion",mc).put("loader",loader).put("loaderVersion",loaderVersion).put("downloadBytes",bytes).put("unknownFileSizes",unknownSizes).put("optionalFiles",optional).put("files",files).put("index",index);
        }
    }
    public static LinkedHashMap<String,File> stage(File archive,JSONObject review,File staging,RuntimeFiles files,boolean optional,long deadline)throws Exception {
        return stage(archive,review,staging,files,optional,deadline,null);
    }
    static LinkedHashMap<String,File> stage(File archive,JSONObject review,File staging,RuntimeFiles files,boolean optional,long deadline,Map<String,String> nativeBlockers)throws Exception {
        LinkedHashMap<String,File> out=new LinkedHashMap<>();JSONArray rows=review.getJSONArray("files");
        for(int i=0;i<rows.length();i++){files.check(deadline);JSONObject item=rows.getJSONObject(i);JSONObject env=item.optJSONObject("env");String client=env==null?"required":env.optString("client","required");if(client.equals("unsupported")||client.equals("optional")&&!optional)continue;
            String relative=path(item.getString("path")),pin=item.getJSONObject("hashes").optString("sha512",item.getJSONObject("hashes").optString("sha1"));JSONArray downloads=item.getJSONArray("downloads");File downloaded=null;Exception failure=null;long size=downloadSize(item,relative);files.stage("Modpack client files",i,rows.length());
            for(int n=0;n<downloads.length();n++){try{downloaded=files.fetch(new JSONObject().put("url",downloads.getString(n)).put("checksum",pin).put("size",size),deadline);break;}catch(InterruptedIOException cancel){throw cancel;}catch(Exception e){failure=e;}}
            if(downloaded==null)throw new IOException("Pack file "+relative+": "+failure.getMessage(),failure);JSONObject hashes=item.getJSONObject("hashes");for(String algorithm:new String[]{"sha1","sha512"})if(hashes.has(algorithm)&&!RuntimeFiles.hash(downloaded,hashes.getString(algorithm),deadline).equals(hashes.getString(algorithm)))throw new IOException("Pack secondary checksum mismatch.");
            inspectMod(downloaded,relative,deadline,nativeBlockers);
            File target=RuntimeFiles.safe(staging,relative);RuntimeFiles.copy(downloaded,target);out.put(relative,target);
        }
        try(ZipFile zip=new ZipFile(archive)){ // Client overrides deliberately take precedence over general overrides.
            for(String prefix:new String[]{"overrides/","client-overrides/"}){Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){files.check(deadline);ZipEntry entry=entries.nextElement();if(entry.isDirectory()||!entry.getName().startsWith(prefix))continue;String relative=path(entry.getName().substring(prefix.length()));File target=RuntimeFiles.safe(staging,relative);target.getParentFile().mkdirs();if(entry.getSize()<0||entry.getSize()>64L*1024*1024)throw new IOException("Pack override entry exceeds limit.");StorageGuard.require(target,entry.getSize());try(InputStream input=zip.getInputStream(entry);OutputStream output=StorageGuard.output(target)){byte[] buffer=new byte[65536];long count=0;int n;while((n=input.read(buffer))!=-1){files.check(deadline);count+=n;if(count>64L*1024*1024||count>entry.getSize())throw new IOException("Pack override expands beyond its declared limit.");output.write(buffer,0,n);}if(count!=entry.getSize())throw new IOException("Pack override is incomplete.");}inspectMod(target,relative,deadline,nativeBlockers);out.put(relative,target);}}
        }
        files.stage("Modpack client files verified",1,1);return out;
    }
    private static void inspectMod(File file,String path,long deadline,Map<String,String> nativeBlockers)throws Exception {
        if(!path.startsWith("mods/"))return;
        try{
            MobileModPolicy.inspectContent(file,path,deadline);
            if(nativeBlockers!=null)nativeBlockers.remove(path);
        }catch(MobileModPolicy.NativeReviewRequired blocked){
            if(nativeBlockers==null)throw blocked;
            nativeBlockers.put(path,blocked.getMessage());
        }
    }
    private static byte[] read(InputStream input,int max)throws IOException {try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||out.size()+n>max)throw new IOException("Pack entry cancelled or oversized.");out.write(b,0,n);}return out.toByteArray();}}
}
