package net.spudzware.nativecore.runtime;
import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
public final class RuntimeManifest {
    public final JSONObject data;
    public RuntimeManifest(JSONObject data)throws Exception {if(data.getInt("schemaVersion")!=1||data.optJSONArray("verifiedProfiles")==null||data.getJSONArray("verifiedProfiles").length()!=0)throw new IOException("Unsupported runtime catalogue or unaccepted validation claims.");JSONArray j=data.getJSONArray("javaRuntimes");for(int i=0;i<j.length();i++){JSONObject a=j.getJSONObject(i);RuntimeFiles.url(a.getString("url"));if(!RuntimeFiles.algorithm(a.getString("checksum")).equals("SHA-256")||a.getLong("size")<=0)throw new IOException("Java runtime pin missing.");}this.data=new JSONObject(data.toString());}
    public static RuntimeManifest load(Context c)throws Exception {try(InputStream in=c.getAssets().open("spudzware-runtime.json")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>1024*1024)throw new IOException("Runtime catalogue exceeds limit.");out.write(b,0,n);}return new RuntimeManifest(new JSONObject(out.toString(StandardCharsets.UTF_8.name())));}}
    public JSONObject java(int major,String abi)throws Exception {JSONArray rows=data.getJSONArray("javaRuntimes");for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(r.getInt("majorVersion")==major&&r.getString("abi").equals(abi))return new JSONObject(r.toString());}throw new IOException("No managed Android Java "+major+" runtime for "+abi+".");}
}
