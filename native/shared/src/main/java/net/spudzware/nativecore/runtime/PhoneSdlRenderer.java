package net.spudzware.nativecore.runtime;

import java.io.*;
import org.json.*;

/** Pinned phone/ARM64/SDL shader repair. Legacy and Quest providers stay unchanged. */
public final class PhoneSdlRenderer {
    private PhoneSdlRenderer(){}
    public static JSONObject select(RuntimeManifest manifest,boolean quest,String generation,String abi)throws Exception {
        if(quest||!"ANDROID_LWJGL34".equals(generation)||!"arm64-v8a".equals(abi)||manifest==null)return null;
        JSONObject phone=manifest.data.optJSONObject("phone"),asset=phone==null?null:phone.optJSONObject("sdlShaderCompilerFix");
        if(asset==null)return null;
        validate(asset);return new JSONObject(asset.toString());
    }
    private static void validate(JSONObject asset)throws Exception {
        if(!"runtime/phone-sdl-mobileglues/libmobileglues.so".equals(asset.getString("asset"))||!"arm64-v8a".equals(asset.getString("abi"))||!asset.getString("checksum").matches("[a-f0-9]{64}")||asset.getLong("size")<20||asset.getLong("size")>32*1024*1024)throw new IOException("Invalid packaged phone SDL shader repair");
    }
    public static File library(JSONObject asset,File cache)throws Exception {
        validate(asset);if(cache==null)throw new IOException("Phone shader cache unavailable");
        File root=cache.getCanonicalFile();
        String relative="native-generations/phone-mobileglues-sdl-"+asset.getString("checksum")+"/libmobileglues.so";
        File expected=new File(root,relative),safe=RuntimeFiles.safe(root,relative);
        if(!safe.equals(expected.getAbsoluteFile()))throw new IOException("Phone shader cache is a symbolic link");
        return safe;
    }
    public interface Assets {InputStream open(String path)throws IOException;}
    public static void prepare(JSONObject asset,File cache,File destination,Assets assets,long deadline)throws Exception {
        validate(asset);
        if(!destination.getCanonicalFile().equals(library(asset,cache)))throw new IOException("Phone shader path mismatch");
        if(valid(asset,destination,deadline))return;
        if(!destination.getParentFile().isDirectory()&&!destination.getParentFile().mkdirs())throw new IOException("Phone shader cache unavailable");
        File partial=RuntimeFiles.safe(destination.getParentFile(),"libmobileglues.so.partial");
        try {
            try(InputStream in=assets.open(asset.getString("asset"));OutputStream out=new FileOutputStream(partial)) {
                byte[] bytes=new byte[32768];long total=0;int n;
                while((n=in.read(bytes))!=-1) {
                    if(System.nanoTime()>deadline)throw new IOException("Phone shader staging timed out");
                    total+=n;if(total>asset.getLong("size"))throw new IOException("Phone shader asset exceeds pin");
                    out.write(bytes,0,n);
                }
            }
            if(!valid(asset,partial,deadline))throw new IOException("Phone shader asset integrity mismatch");
            RuntimeFiles.move(partial,destination);
        } finally {if(partial.isFile())partial.delete();}
    }
    private static boolean valid(JSONObject asset,File file,long deadline)throws Exception {
        return file.isFile()&&file.length()==asset.getLong("size")&&SpudzwareJavaRuntimeManager.elf(file,"arm64-v8a")&&RuntimeFiles.sha256(file,deadline).equals(asset.getString("checksum"));
    }
}
