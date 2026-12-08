package net.spudzware.nativecore.runtime;
import java.io.*;
import org.json.*;
/** One hash-pinned shader-parser repair for Quest SDL. Legacy/phone rendering remains packaged. */
public final class QuestSdlRenderer {
    private QuestSdlRenderer(){}
    public static JSONObject select(RuntimeManifest manifest,boolean quest,String generation)throws Exception{
        if(!quest||!"ANDROID_LWJGL34".equals(generation)||manifest==null)return null;
        JSONObject q=manifest.data.optJSONObject("quest"),a=q==null?null:q.optJSONObject("sdlShaderCompilerFix");
        if(a==null)return null;validate(a);return new JSONObject(a.toString());
    }
    private static void validate(JSONObject a)throws Exception{
        if(!"runtime/quest-sdl-mobileglues/libmobileglues.so".equals(a.getString("asset"))||!"arm64-v8a".equals(a.getString("abi"))||!a.getString("checksum").matches("[a-f0-9]{64}")||a.getLong("size")<20||a.getLong("size")>32*1024*1024)throw new IOException("Invalid packaged Quest SDL shader repair");
    }
    public static File library(JSONObject artifact,File cache,File packaged)throws Exception{
        if(artifact==null)return new File(packaged,"libmobileglues.so");validate(artifact);
        if(cache==null)throw new IOException("Quest SDL shader repair cache unavailable");
        File canonicalRoot=cache.getCanonicalFile();
        File expected=new File(canonicalRoot,"native-generations/mobileglues-sdl-"+artifact.getString("checksum")+"/libmobileglues.so");
        File safe=RuntimeFiles.safe(canonicalRoot,"native-generations/mobileglues-sdl-"+artifact.getString("checksum")+"/libmobileglues.so");
        if(!safe.equals(expected.getAbsoluteFile()))throw new IOException("Quest SDL shader cache is a symbolic link");return safe;
    }
    public interface Assets {InputStream open(String asset)throws IOException;}
    public static void prepare(JSONObject artifact,File cache,File destination,Assets assets,long deadline)throws Exception{
        if(artifact==null)return;validate(artifact);
        if(!destination.getCanonicalFile().equals(library(artifact,cache,cache)))throw new IOException("Quest SDL shader path mismatch");
        if(valid(artifact,destination,deadline))return;
        if(!destination.getParentFile().isDirectory()&&!destination.getParentFile().mkdirs())throw new IOException("Quest SDL shader cache unavailable");
        File partial=RuntimeFiles.safe(destination.getParentFile(),"libmobileglues.so.partial");
        try{
            try(InputStream in=assets.open(artifact.getString("asset"));OutputStream out=new FileOutputStream(partial)){
                byte[] bytes=new byte[32768];long total=0;int n;
                while((n=in.read(bytes))!=-1){if(System.nanoTime()>deadline)throw new IOException("Quest SDL shader staging timed out");total+=n;if(total>artifact.getLong("size"))throw new IOException("Quest SDL shader asset exceeds pin");out.write(bytes,0,n);}
            }
            if(!valid(artifact,partial,deadline))throw new IOException("Quest SDL shader asset integrity mismatch");
            RuntimeFiles.move(partial,destination);
        }finally{if(partial.isFile())partial.delete();}
    }
    private static boolean valid(JSONObject a,File f,long deadline)throws Exception{return f.isFile()&&f.length()==a.getLong("size")&&SpudzwareJavaRuntimeManager.elf(f,"arm64-v8a")&&RuntimeFiles.sha256(f,deadline).equals(a.getString("checksum"));}
}
