package net.spudzware.nativecore.runtime.loader;
import net.spudzware.nativecore.ContentPolicy;
import org.json.*;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;

/** Five implemented adapters; platform/VR capability is a separate decision. */
public final class LoaderRegistry {
    private final Map<String,LoaderResolver> resolvers=new LinkedHashMap<>();
    public LoaderRegistry(){for(LoaderResolver r:new LoaderResolver[]{new VanillaResolver(),new FabricResolver(),new QuiltResolver(),new ForgeResolver(),new NeoForgeResolver()})resolvers.put(r.type(),r);}
    public LoaderResolver resolver(String type)throws IOException{LoaderResolver r=resolvers.get(type);if(r==null)throw new IOException("Unknown loader family: "+type);return r;}
    public Set<String> types(){return Collections.unmodifiableSet(resolvers.keySet());}
    public static String minecraft(String mc)throws Exception{return URLEncoder.encode(ContentPolicy.minecraftId(mc),"UTF-8").replace("+","%20");}
    public ResolvedLoader resolve(String type,String mc,String version,LoaderMetadata metadata)throws Exception{return resolver(type).resolve(mc,version,metadata);}
    public JSONArray availability(String mc,String platform,JSONObject runtime,LoaderMetadata metadata)throws Exception{
        JSONArray rows=new JSONArray();
        for(LoaderResolver r:resolvers.values()){
            JSONObject row=new JSONObject().put("type",r.type()).put("resolverImplemented",true).put("selectable",false);
            try{JSONArray versions=r.versions(mc,metadata);String latest="";try{latest=LoaderMetadata.choose(versions,"");}catch(Exception ignored){}
                row.put("versions",versions).put("version",latest).put("upstreamAvailable",versions.length()>0).put("metadataSource",metadata.source);
                if(versions.length()==0)row.put("status","UPSTREAM UNAVAILABLE").put("reason","UPSTREAM LOADER DOES NOT EXIST: "+r.type()+" for Minecraft "+mc);
                else if(runtime!=null&&!runtime.optBoolean("complete"))row.put("status","PENDING").put("reason",runtime.optJSONArray("missingComponents"));
                else row.put("status",platform.equals("windows")?"AVAILABLE":"EXPERIMENTAL").put("selectable",true).put("reason","Upstream loader resolved; gameplay acceptance is separate");
            }catch(Exception e){metadata.files.check(metadata.deadline);row.put("status","PENDING").put("reason",e.getMessage()).put("upstreamAvailable",false);}
            row.put("label",row.getString("status"));rows.put(row);
        }
        return rows;
    }
}
