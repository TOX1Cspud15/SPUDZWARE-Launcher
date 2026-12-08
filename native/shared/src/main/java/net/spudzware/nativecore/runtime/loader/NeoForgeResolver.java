package net.spudzware.nativecore.runtime.loader;
import org.json.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** NeoForge's Maven coordinates/version mapping are independent of Forge. */
public final class NeoForgeResolver extends ForgeResolver {
    @Override public String type(){return "neoforge";}
    public static String prefix(String mc)throws IOException{
        String[] p=mc.split("\\.");for(String part:p)if(!part.matches("[0-9]+"))throw new IOException("NeoForge does not publish a mapping for this Minecraft identity");
        if(p.length<2)throw new IOException("No NeoForge version mapping");
        return p[0].equals("1")?p[1]+"."+(p.length>2?p[2]:"0")+".":mc+(p.length==2?".0.":".");
    }
    @Override public JSONArray versions(String mc,LoaderMetadata metadata)throws Exception{
        boolean legacy=mc.equals("1.20.1");String project=legacy?"forge":"neoforge";
        String xml=new String(metadata.bytes(repository(mc)+"net/neoforged/"+project+"/maven-metadata.xml"),StandardCharsets.UTF_8);
        if(xml.contains("<!DOCTYPE")||xml.contains("<!ENTITY"))throw new IOException("Unsafe Maven metadata");
        String prefix=legacy?mc+"-":prefix(mc);ArrayList<String> names=new ArrayList<>();Matcher m=Pattern.compile("<version>\\s*([^<\\s]+)\\s*</version>").matcher(xml);
        while(m.find()){String v=m.group(1);if(v.startsWith(prefix))names.add(legacy?v.substring(prefix.length()):v);}
        return LoaderMetadata.ordered(names);
    }
    @Override protected String coordinate(String mc,String v){return mc.equals("1.20.1")?"net.neoforged:forge:"+mc+"-"+v+":installer":"net.neoforged:neoforge:"+v+":installer";}
    @Override protected String repository(String mc){return "https://maven.neoforged.net/releases/";}
}
