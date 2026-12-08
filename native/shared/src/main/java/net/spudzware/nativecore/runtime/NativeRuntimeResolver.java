package net.spudzware.nativecore.runtime;
import java.io.*;import org.json.*;
/** Resolves only native components packaged for this ABI, with pins on publisher binaries. */
public final class NativeRuntimeResolver {
    public static void verify(RuntimeManifest manifest,String abi,File directory,boolean quest,long deadline)throws Exception {
        JSONArray rows=manifest.data.getJSONObject("nativeLibraries").getJSONArray(abi);for(int i=0;i<rows.length();i++){JSONObject a=rows.getJSONObject(i);File f=RuntimeFiles.safe(directory,a.getString("filename"));if(!f.isFile()||!SpudzwareJavaRuntimeManager.elf(f,abi)||a.has("checksum")&&!RuntimeFiles.sha256(f,deadline).equals(a.getString("checksum")))throw damagedApk(a.getString("filename"));}
        if(quest)for(String name:new String[]{"libopenxr_loader.so","libspudzware_openxr.so"}){File f=new File(directory,name);if(!f.isFile()||!SpudzwareJavaRuntimeManager.elf(f,abi))throw damagedApk(name);}
    }
    private static IOException damagedApk(String filename){return new IOException("Installed Quest/Android APK component is missing or damaged: "+filename+". Update or reinstall the launcher APK; instance REPAIR cannot replace packaged libraries. Worlds and user files are preserved.");}
}
