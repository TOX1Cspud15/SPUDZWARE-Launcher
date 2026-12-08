package net.spudzware.nativecore.runtime.loader;
import org.json.*;
import java.io.IOException;

/** Vanilla does not install a mod loader or Fabric API. */
public final class VanillaResolver implements LoaderResolver {
    public String type(){return "vanilla";}
    public JSONArray versions(String mc,LoaderMetadata metadata)throws Exception{return new JSONArray().put(new JSONObject().put("version","").put("stable",true));}
    public ResolvedLoader resolve(String mc,String requested,LoaderMetadata metadata)throws Exception{
        if(requested!=null&&!requested.isEmpty())throw new IOException("Vanilla has no loader version");
        return new ResolvedLoader(type(),"",null,null,null);
    }
}
