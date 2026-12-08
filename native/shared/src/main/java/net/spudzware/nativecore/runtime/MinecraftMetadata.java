package net.spudzware.nativecore.runtime;
import org.json.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;
/** Ordered Mojang rules and direct JVM arguments; metadata is never executed by a shell. */
public final class MinecraftMetadata {
    public static int javaMajor(JSONObject meta){JSONObject j=meta.optJSONObject("javaVersion");return j==null?8:j.optInt("majorVersion",8);}
    public static String lwjgl(JSONObject meta){JSONArray libs=meta.optJSONArray("libraries");if(libs!=null)for(int i=0;i<libs.length();i++){String name=libs.optJSONObject(i).optString("name");if(name.startsWith("org.lwjgl:lwjgl:"))return name.split(":")[2];if(name.startsWith("org.lwjgl.lwjgl:lwjgl:"))return "2";}return "unknown";}
    public static boolean allowed(JSONObject value,String abi){return allowed(value,abi,Collections.emptySet());}
    private static boolean allowed(JSONObject value,String abi,Set<String> enabled){JSONArray rules=value.optJSONArray("rules");if(rules==null)return true;boolean allow=false;for(int i=0;i<rules.length();i++){JSONObject r=rules.optJSONObject(i);if(r==null)continue;JSONObject os=r.optJSONObject("os");boolean matches=true;if(os!=null){matches=!os.has("name")||os.optString("name").equals("linux");if(os.has("arch"))matches&=os.optString("arch").equals(abi.equals("arm64-v8a")?"aarch64":"amd64");if(os.has("version"))try{matches&=Pattern.compile(os.getString("version")).matcher("Android").find();}catch(Exception e){matches=false;}}JSONObject features=r.optJSONObject("features");if(features!=null){Iterator<String> k=features.keys();while(k.hasNext()){String key=k.next();if(features.optBoolean(key)!=enabled.contains(key))matches=false;}}if(matches)allow=r.optString("action").equals("allow");}return allow;}
    public static boolean replacement(String name){return name.startsWith("org.lwjgl:")||name.startsWith("org.lwjgl.lwjgl:")||name.startsWith("net.java.dev.jna:");}
    public static boolean desktopNative(String name){String[] p=name.split(":");return p.length>3&&p[3].startsWith("natives-");}
    public static String maven(String coordinate)throws IOException {String[] p=coordinate.split(":",-1);if(p.length<3||p.length>4)throw new IOException("Unsupported library coordinate.");for(String part:p)if(!part.matches("[A-Za-z0-9_.+\\-]+"))throw new IOException("Invalid library coordinate.");return p[0].replace('.','/')+"/"+p[1]+"/"+p[2]+"/"+p[1]+"-"+p[2]+(p.length==4?"-"+p[3]:"")+".jar";}
    public static List<String> arguments(JSONObject meta,String category,String abi)throws Exception {
        return arguments(meta,category,abi,Collections.emptySet());
    }
    public static List<String> arguments(JSONObject meta,String category,String abi,Set<String> features)throws Exception {List<String> out=new ArrayList<>();JSONObject args=meta.optJSONObject("arguments");if(args!=null){JSONArray a=args.optJSONArray(category);if(a!=null)for(int i=0;i<a.length();i++){Object v=a.get(i);if(v instanceof String)out.add((String)v);else if(v instanceof JSONObject&&allowed((JSONObject)v,abi,features)){Object val=((JSONObject)v).get("value");if(val instanceof JSONArray)for(int j=0;j<((JSONArray)val).length();j++)out.add(((JSONArray)val).getString(j));else out.add((String)val);}}}else if(category.equals("game"))out.addAll(tokenize(meta.optString("minecraftArguments")));return out;}
    public static Set<String> singleplayerQuickPlay() {
        return Set.of("has_quick_plays_support","is_quick_play_singleplayer");
    }
    public static List<String> tokenize(String text)throws IOException {List<String> out=new ArrayList<>();StringBuilder token=new StringBuilder();char quote=0;for(char c:text.toCharArray()){if(c=='\0'||c=='\n'||c=='\r')throw new IOException("Invalid launch argument.");if(c=='\''||c=='\"'){if(quote==0)quote=c;else if(quote==c)quote=0;else token.append(c);}else if(Character.isWhitespace(c)&&quote==0){if(token.length()>0){out.add(token.toString());token.setLength(0);}}else token.append(c);}if(quote!=0)throw new IOException("Unclosed launch argument.");if(token.length()>0)out.add(token.toString());return out;}
    /** Expand Mojang/loader placeholders as literal argv data, never as a regex or shell command.
     * Android ICU rejects the former pattern's unescaped closing brace; desktop Java accepted it.
     * Replacement values are not rescanned, so dollars, backslashes and JSON remain literal. */
    public static String expand(String input, Map<String,String> values) throws IOException {
        if (input == null || values == null) throw new IOException("Missing Minecraft launch argument or parameter values.");
        if (input.length() > 65536) throw new IOException("Minecraft launch argument exceeds 65536 characters.");
        StringBuilder out = new StringBuilder();
        int offset = 0;
        while (offset < input.length()) {
            int start = input.indexOf("${", offset);
            if (start < 0) { out.append(input, offset, input.length()); break; }
            out.append(input, offset, start);
            int end = input.indexOf('}', start + 2);
            if (end < 0) throw new IOException("Unclosed Minecraft launch parameter at offset " + start + ".");
            String key = input.substring(start + 2, end);
            if (key.isEmpty() || key.indexOf('{') >= 0)
                throw new IOException("Malformed Minecraft launch parameter at offset " + start + ".");
            String value = values.get(key);
            if (value == null) throw new IOException("Unsupported Minecraft launch parameter: " + key);
            if (out.length() + (long)value.length() > 65536)
                throw new IOException("Minecraft launch argument exceeds 65536 characters.");
            out.append(value);
            offset = end + 1;
        }
        String result = out.toString();
        if (result.indexOf('\0') >= 0 || result.indexOf('\n') >= 0 || result.indexOf('\r') >= 0 || result.length() > 65536)
            throw new IOException("Invalid Minecraft launch argument.");
        return result;
    }
}
