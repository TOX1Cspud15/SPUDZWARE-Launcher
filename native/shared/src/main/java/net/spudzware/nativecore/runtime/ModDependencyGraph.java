package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/** Checks declared Fabric/Quilt client requirements, including nested Java-only dependency jars. */
public final class ModDependencyGraph {
    private ModDependencyGraph() {}
    public static final class Conflict extends IOException {
        public final LinkedHashSet<String> roots=new LinkedHashSet<>();
        Conflict(String message,String... sources){super(message);for(String source:sources)if(source!=null&&!source.isEmpty())roots.add(new File(source.split("!/",2)[0]).getName());}
    }
    private static Conflict conflict(String message,JSONObject... rows){String[] sources=new String[rows.length];for(int n=0;n<rows.length;n++)sources[n]=rows[n]==null?"":rows[n].optString("_source");return new Conflict(message,sources);}

    public static boolean compatible(String actual,Object requested){return matches(actual,requested);}
    public static void validate(Collection<File> jars,JSONObject instance,int javaMajor)throws Exception {
        validate(jars,instance,javaMajor,new JSONArray());
    }
    public static void validate(Collection<File> jars,JSONObject instance,int javaMajor,JSONArray reviewedRuntimeTranslations)throws Exception {
        validate(jars,instance,javaMajor,reviewedRuntimeTranslations,null);
    }
    static void validate(Collection<File> jars,JSONObject instance,int javaMajor,JSONArray reviewedRuntimeTranslations,Map<String,String> connectorAliases)throws Exception {
        Map<String,String> translated=new HashMap<>();for(int i=0;i<reviewedRuntimeTranslations.length();i++){JSONObject row=reviewedRuntimeTranslations.getJSONObject(i);translated.put(row.getString("filename"),row.getString("sha256"));}
        String loader=instance.optString("loader","vanilla");LinkedHashMap<String,List<JSONObject>> candidates=new LinkedHashMap<>();long[] budget={0};String loaderJar=instance.optString("runtimeLoaderJar");if(!loaderJar.isEmpty())try(InputStream in=new FileInputStream(loaderJar)){collect(in,0,budget,candidates,loaderJar,new JSONArray(),loader);}for(File jar:jars){boolean reviewed=translated.containsKey(jar.getName())&&Arrays.asList("forge","neoforge").contains(loader)&&RuntimeFiles.sha256(jar,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30)).equals(translated.get(jar.getName()));if(!reviewed)loaderMatch(jar,loader);try(InputStream in=new FileInputStream(jar)){collect(in,0,budget,candidates,jar.getName(),new JSONArray(),loader);}}
        if(connectorAliases!=null)for(List<JSONObject> group:candidates.values())for(JSONObject row:group)addConnectorAliases(row,connectorAliases);
        Map<String,String> versions=new HashMap<>();versions.put("minecraft",instance.getString("minecraftVersion"));versions.put("java",Integer.toString(javaMajor));String loaderVersion=instance.optString("loaderVersion","UNKNOWN");if(loaderVersion.isEmpty())loaderVersion="UNKNOWN";if(loader.equals("fabric"))versions.put("fabricloader",loaderVersion);if(loader.equals("quilt")){versions.put("quilt_loader",loaderVersion);versions.put("fabricloader",instance.optString("fabricCompatibilityVersion","UNKNOWN"));}if(loader.equals("forge")||loader.equals("neoforge"))versions.put(loader,loaderVersion);
        if((connectorAliases!=null||!translated.isEmpty())&&Arrays.asList("forge","neoforge").contains(loader)&&!instance.optString("fabricCompatibilityVersion").isEmpty())versions.put("fabricloader",instance.getString("fabricCompatibilityVersion"));
        LinkedHashMap<String,JSONObject> mods=resolve(candidates,versions);
        for(Map.Entry<String,JSONObject> e:mods.entrySet()){versions.put(e.getKey(),e.getValue().optString("version","UNKNOWN"));JSONArray aliases=e.getValue().optJSONArray("provides");if(aliases!=null)for(int i=0;i<aliases.length();i++){if(aliases.opt(i) instanceof String)versions.put(aliases.getString(i),e.getValue().optString("version","UNKNOWN"));else if(aliases.optJSONObject(i)!=null){JSONObject provided=aliases.getJSONObject(i);versions.put(provided.getString("id"),provided.optString("version",e.getValue().optString("version","UNKNOWN")));}}}
        for(Map.Entry<String,JSONObject> e:mods.entrySet()){JSONObject mod=e.getValue();if(mod.optString("environment").equals("server"))throw conflict("INCOMPATIBLE: server-only mod "+e.getKey(),mod);JSONObject dependencies=mod.optJSONObject("depends");if(dependencies==null&&mod.optJSONArray("depends")!=null){dependencies=new JSONObject();JSONArray declared=mod.getJSONArray("depends");for(int i=0;i<declared.length();i++){Object d=declared.get(i);if(d instanceof String)dependencies.put((String)d,"*");else if(d instanceof JSONObject){JSONObject q=(JSONObject)d;if(q.optBoolean("optional"))continue;if(q.has("id"))dependencies.put(q.getString("id"),q.opt("versions")==null?"*":q.get("versions"));else throw new IOException("Quilt dependency group needs loader resolution: "+e.getKey());}}}if(dependencies==null)dependencies=new JSONObject();Iterator<String> ids=dependencies.keys();while(ids.hasNext()){String id=ids.next();if(!versions.containsKey(id))throw conflict("Required client dependency missing: "+e.getKey()+" needs "+id,mod);if(!matches(versions.get(id),dependencies.get(id)))throw conflict("Dependency version conflict: "+e.getKey()+" needs "+id+" "+dependencies.get(id)+", installed "+versions.get(id),mod,provider(mods,id));}
            JSONObject checkedOptional=mod.optJSONObject("_checkedOptional");if(checkedOptional!=null)for(Iterator<String> it=checkedOptional.keys();it.hasNext();){String id=it.next();if(versions.containsKey(id)&&!matches(versions.get(id),checkedOptional.get(id)))throw conflict("Optional dependency version conflict: "+e.getKey()+" and "+id,mod,provider(mods,id));}
            JSONObject breaks=mod.optJSONObject("breaks");if(breaks!=null)for(Iterator<String> it=breaks.keys();it.hasNext();){String id=it.next();if(versions.containsKey(id)&&matches(versions.get(id),breaks.get(id)))throw conflict("Incompatible mods: "+e.getKey()+" breaks "+id,mod,provider(mods,id));}
        }
    }
    private static void addConnectorAliases(JSONObject row,Map<String,String> configured)throws JSONException {
        if(!Arrays.asList("forge","neoforge").contains(row.optString("_format")))return;
        String id=row.getString("id");
        JSONArray aliases=row.optJSONArray("_connectorProvides");
        if(aliases==null)aliases=new JSONArray();
        if(id.contains("_"))aliases.put(id.replace('_','-'));
        if(configured.containsKey(id))aliases.put(configured.get(id));
        row.put("provides",aliases);
    }
    private static void loaderMatch(File jar,String loader)throws Exception{try(ZipFile zip=new ZipFile(jar)){boolean fabric=zip.getEntry("fabric.mod.json")!=null,quilt=zip.getEntry("quilt.mod.json")!=null,forge=zip.getEntry("META-INF/mods.toml")!=null,neo=zip.getEntry("META-INF/neoforge.mods.toml")!=null;if(fabric||quilt||forge||neo){boolean match=loader.equals("fabric")&&fabric||loader.equals("quilt")&&(quilt||fabric)||loader.equals("forge")&&forge||loader.equals("neoforge")&&(neo||forge&&!fabric&&!quilt);if(!match)throw new Conflict("Mod loader mismatch: "+jar.getName()+" cannot be loaded by "+loader,jar.getName());}}}
    private static JSONObject metadataJson(String source)throws Exception {
        StringBuilder out=new StringBuilder(source.length());boolean quoted=false,escaped=false;
        for(int i=0;i<source.length();i++){char c=source.charAt(i);if(quoted){if(escaped){out.append(c);escaped=false;continue;}if(c=='\\'){out.append(c);escaped=true;continue;}if(c=='"'){quoted=false;out.append(c);continue;}if(c<' '){out.append(String.format(Locale.ROOT,"\\u%04x",(int)c));continue;}}else if(c=='"')quoted=true;out.append(c);}return new JSONObject(out.toString());
    }
    private static void collect(InputStream input,int depth,long[] budget,Map<String,List<JSONObject>> candidates,String source,JSONArray parents,String loader)throws Exception {
        if(depth>4)throw new IOException("Mod dependency nesting exceeds limit.");Map<String,byte[]> entries=new HashMap<>();Map<String,File> jars=new HashMap<>();Set<String> names=new HashSet<>();
        boolean fml=loader.equals("forge")||loader.equals("neoforge");
        try {
        try(ZipInputStream zip=new ZipInputStream(input)){ZipEntry entry;while((entry=zip.getNextEntry())!=null){String name=entry.getName();if(!name.equals("fabric.mod.json")&&!name.equals("quilt.mod.json")&&!name.equals("META-INF/mods.toml")&&!name.equals("META-INF/neoforge.mods.toml")&&!name.equals("META-INF/MANIFEST.MF")&&!(fml&&name.equals("META-INF/jarjar/metadata.json"))&&!name.endsWith(".jar"))continue;
            if(!names.add(name)||names.size()>20000)throw new IOException("Duplicate/oversized mod archive.");
            boolean nested=name.endsWith(".jar");File spool=nested?File.createTempFile("spudzware-mod-scan-",".jar"):null;if(nested)jars.put(name,spool);
            ByteArrayOutputStream metadata=nested?null:new ByteArrayOutputStream();long length=0;
            try(OutputStream out=nested?new FileOutputStream(spool):metadata){byte[] buffer=new byte[16384];int n;while((n=zip.read(buffer))!=-1){budget[0]+=n;length+=n;if(length>(nested?64*1024*1024:2*1024*1024)||budget[0]>192L*1024*1024||Thread.currentThread().isInterrupted())throw new IOException("Dependency scan cancelled or oversized.");out.write(buffer,0,n);}}
            if(!nested)entries.put(name,metadata.toByteArray());}}
        String name=loader.equals("quilt")&&entries.containsKey("quilt.mod.json")?"quilt.mod.json":entries.containsKey("fabric.mod.json")?"fabric.mod.json":"quilt.mod.json";
        if(!entries.containsKey(name)){
            String toml=loader.equals("neoforge")&&entries.containsKey("META-INF/neoforge.mods.toml")?"META-INF/neoforge.mods.toml":"META-INF/mods.toml";
            JSONArray chain=parents;
            if(entries.containsKey(toml)){
                List<JSONObject> declared=forgeMetadata(new String(entries.get(toml),StandardCharsets.UTF_8),entries.get("META-INF/MANIFEST.MF"),toml.contains("neoforge")?"neoforge":"forge");
                for(JSONObject mod:declared){mod.put("_depth",depth).put("_source",source).put("_parents",parents);add(candidates,mod,source,depth);}
                chain=parentsWithMod(parents,declared.get(0));
            }
            byte[] jarJar=entries.get("META-INF/jarjar/metadata.json");
            if(jarJar!=null){
                JSONArray children=metadataJson(new String(jarJar,StandardCharsets.UTF_8)).getJSONArray("jars");
                if(children.length()>128)throw new IOException("Too many declared Forge dependency jars: "+source);
                for(int i=0;i<children.length();i++)
                    collectDependency(children.getJSONObject(i).getString("path"),jars,depth,budget,candidates,source,chain,loader);
            }
            byte[] manifest=entries.get("META-INF/MANIFEST.MF");
            if(fml&&manifest!=null&&!entries.containsKey(toml)){
                java.util.jar.Attributes attributes=new java.util.jar.Manifest(new ByteArrayInputStream(manifest)).getMainAttributes();
                String embedded=attributes.getValue("Embedded-Dependencies-Mod");
                if(embedded!=null&&"org.sinytra.connector".equals(attributes.getValue("Automatic-Module-Name")))
                    collectDependency(embedded,jars,depth,budget,candidates,source,chain,loader);
            }
            return;
        }
        JSONObject root=metadataJson(new String(entries.get(name),StandardCharsets.UTF_8));JSONObject value=root.optJSONObject("quilt_loader");if(value==null)value=root;if(name.startsWith("quilt")){normalizeQuilt(value,"depends");normalizeQuilt(value,"breaks");}
        value.put("_format",name.startsWith("quilt")?"quilt":"fabric").put("_depth",depth).put("_source",source).put("_parents",parents);String id=value.getString("id");add(candidates,value,source,depth);JSONArray declared=root.optJSONArray("jars");if(declared==null)declared=value.optJSONArray("jars");if(declared==null)return;if(declared.length()>64)throw new IOException("Too many nested dependency jars.");
        JSONArray chain=parentsWithMod(parents,value);
        for(int i=0;i<declared.length();i++){Object item=declared.get(i);String path=item instanceof String?(String)item:((JSONObject)item).getString("file");collectDependency(path,jars,depth,budget,candidates,source,chain,loader);}
        }finally{for(File f:jars.values())java.nio.file.Files.deleteIfExists(f.toPath());}
    }
    private static JSONArray parentsWithMod(JSONArray parents,JSONObject mod)throws JSONException {
        return new JSONArray(parents.toString()).put(new JSONObject().put("id",mod.getString("id")).put("version",mod.optString("version")));
    }
    private static void collectDependency(String path,Map<String,File> jars,int depth,long[] budget,Map<String,List<JSONObject>> candidates,String source,JSONArray parents,String loader)throws Exception {
        net.spudzware.nativecore.ContentPolicy.archivePath(path);
        File jar=jars.get(path);
        if(jar==null)throw new IOException("Declared nested dependency is missing: "+source+"!/"+path);
        try(InputStream in=new FileInputStream(jar)){collect(in,depth+1,budget,candidates,source+"!/"+path,parents,loader);}
    }
    private static void add(Map<String,List<JSONObject>> candidates,JSONObject row,String source,int depth)throws Exception {
        String id=row.getString("id");List<JSONObject> group=candidates.computeIfAbsent(id,key->new ArrayList<>());
        for(JSONObject old:group)if(depth==0&&old.optInt("_depth")==0&&!old.optString("_source").equals(source))throw new Conflict("MOD CONFLICT: "+id+" is included twice: "+old.getString("_source")+" and "+source,old.getString("_source"),source);
        group.add(row);
    }
    /** Dependency declarations only; no executable code or filename-based loader guesses. */
    private static List<JSONObject> forgeMetadata(String text,byte[] manifest,String loader)throws Exception {
        List<JSONObject> mods=new ArrayList<>(),dependencies=new ArrayList<>();JSONObject current=null;String owner="",multiline="";
        for(String raw:text.split("\\r?\\n")){
            String line=tomlLine(raw);if(!multiline.isEmpty()){if(line.contains(multiline))multiline="";continue;}
            int eq=line.indexOf('=');if(eq>=0){String value=line.substring(eq+1).trim();if(value.startsWith("\"\"\"")||value.startsWith("'''")){String quote=value.substring(0,3);if(value.indexOf(quote,3)<0)multiline=quote;continue;}}
            if(line.startsWith("[[")&&line.endsWith("]]")){String section=line.substring(2,line.length()-2).trim();current=null;owner="";if(section.equals("mods")){current=new JSONObject();mods.add(current);}else if(section.startsWith("dependencies.")){owner=section.substring(13).replace("\"","").replace("'","");current=new JSONObject().put("_owner",owner);dependencies.add(current);}continue;}
            if(current==null||eq<1)continue;String key=line.substring(0,eq).trim(),value=line.substring(eq+1).trim();
            if(key.equals("provides")&&value.startsWith("[")&&value.endsWith("]")){
                current.put("_connectorProvides",new JSONArray(value));
                continue;
            }
            if(!Arrays.asList("modId","version","mandatory","type","versionRange","side","displayName").contains(key))continue;
            Object parsed;if(value.startsWith("\"")){parsed=new JSONTokener(value).nextValue();if(!(parsed instanceof String))throw new IOException("Invalid mod dependency metadata.");}else if(value.startsWith("'")){int end=value.indexOf('\'',1);if(end<0)throw new IOException("Invalid mod dependency metadata.");parsed=value.substring(1,end);}else {value=value.split("#",2)[0].trim();if(value.equals("true")||value.equals("false"))parsed=Boolean.valueOf(value);else continue;}current.put(key,parsed);
        }
        String jarVersion="UNKNOWN";if(manifest!=null)try{jarVersion=new java.util.jar.Manifest(new ByteArrayInputStream(manifest)).getMainAttributes().getValue("Implementation-Version");}catch(Exception ignored){}if(jarVersion==null)jarVersion="UNKNOWN";
        for(JSONObject mod:mods){String id=mod.getString("modId"),version=mod.optString("version","UNKNOWN");if(version.equals("${file.jarVersion}"))version=jarVersion;mod.put("id",id).put("version",version).put("_format",loader).put("depends",new JSONObject()).put("_checkedOptional",new JSONObject()).put("breaks",new JSONObject()).put("conflicts",new JSONObject());
            for(JSONObject dep:dependencies){if(!id.equals(dep.optString("_owner"))||dep.optString("side","BOTH").equalsIgnoreCase("SERVER"))continue;String dependency=dep.getString("modId"),range=dep.optString("versionRange","*");String type=dep.optString("type",dep.optBoolean("mandatory",true)?"required":"optional").toLowerCase(Locale.ROOT);String field=type.equals("incompatible")?"breaks":type.equals("discouraged")?"conflicts":type.equals("optional")?"_checkedOptional":"depends";mod.getJSONObject(field).put(dependency,range);}
        }if(mods.isEmpty())throw new IOException("Mod metadata has no declared mods. Manual review is required.");return mods;
    }
    public static JSONArray describe(Collection<File> jars,String loader)throws Exception {
        JSONArray facts=new JSONArray();for(File jar:jars){Map<String,List<JSONObject>> rows=new LinkedHashMap<>();try(InputStream in=new FileInputStream(jar)){collect(in,0,new long[]{0},rows,jar.getName(),new JSONArray(),loader);}
            for(List<JSONObject> group:rows.values())for(JSONObject row:group){JSONObject fact=new JSONObject(row.toString());fact.put("file",jar.getName()).put("nested",row.optInt("_depth")>0).put("providedBy",row.optInt("_depth")>0?"Embedded in "+jar.getName():"Pack file");fact.remove("_parents");facts.put(fact);}
        }return facts;
    }
    private static boolean active(JSONObject row,Map<String,JSONObject> selected){JSONArray parents=row.optJSONArray("_parents");if(parents==null)return true;for(int i=0;i<parents.length();i++){JSONObject p=parents.optJSONObject(i),parent=selected.get(p.optString("id"));if(parent==null||!parent.optString("version").equals(p.optString("version")))return false;}return true;}
    private static boolean valid(Map<String,JSONObject> selected,Map<String,String> builtins,Set<String> available,boolean complete)throws Exception {
        Map<String,String> versions=new HashMap<>(builtins);for(Map.Entry<String,JSONObject> e:selected.entrySet())if(active(e.getValue(),selected)){JSONObject row=e.getValue();versions.put(e.getKey(),row.optString("version","UNKNOWN"));JSONArray aliases=row.optJSONArray("provides");if(aliases!=null)for(int i=0;i<aliases.length();i++){Object alias=aliases.get(i);String id=alias instanceof String?(String)alias:((JSONObject)alias).getString("id");versions.put(id,row.optString("version","UNKNOWN"));}}
        for(JSONObject row:selected.values())if(active(row,selected)){JSONObject deps=row.optJSONObject("depends");if(deps==null)continue;Iterator<String> ids=deps.keys();while(ids.hasNext()){String id=ids.next();if(versions.containsKey(id)){if(!matches(versions.get(id),deps.get(id)))return false;}else if(complete&&available.contains(id))return false;}}return true;
    }
    private static boolean search(int at,List<List<JSONObject>> choices,LinkedHashMap<String,JSONObject> selected,Map<String,String> builtins,Set<String> available,int[] budget)throws Exception {
        if(--budget[0]<0)return false;if(at==choices.size())return valid(selected,builtins,available,true);
        for(JSONObject row:choices.get(at)){String id=row.getString("id");selected.put(id,row);if(valid(selected,builtins,available,false)&&search(at+1,choices,selected,builtins,available,budget))return true;selected.remove(id);}return false;
    }
    private static LinkedHashMap<String,JSONObject> resolve(Map<String,List<JSONObject>> candidates,Map<String,String> builtins)throws Exception {
        LinkedHashMap<String,JSONObject> selected=new LinkedHashMap<>();List<List<JSONObject>> choices=new ArrayList<>();
        for(List<JSONObject> group:candidates.values()){JSONObject root=null;for(JSONObject row:group)if(row.optInt("_depth")==0){root=row;break;}if(root!=null){selected.put(root.getString("id"),root);continue;}group.sort((a,b)->-compareVersion(a.optString("version"),b.optString("version")));choices.add(group);}
        LinkedHashMap<String,JSONObject> roots=new LinkedHashMap<>(selected);if(!search(0,choices,selected,builtins,candidates.keySet(),new int[]{10000})){selected=roots;for(List<JSONObject> group:choices)if(!group.isEmpty())selected.put(group.get(0).getString("id"),group.get(0));}
        Map<String,JSONObject> all=new HashMap<>(selected);Iterator<Map.Entry<String,JSONObject>> rows=selected.entrySet().iterator();while(rows.hasNext())if(!active(rows.next().getValue(),all))rows.remove();return selected;
    }
    static boolean matches(String actual,Object requested){
        if(actual.equals("UNKNOWN")||actual.contains("${"))return true; // Unknown constraints stay explicitly unverified in the content UI.
        actual=actual.split("\\+",2)[0];
        if(requested instanceof JSONArray){JSONArray choices=(JSONArray)requested;for(int i=0;i<choices.length();i++)if(matches(actual,choices.opt(i)))return true;return false;}
        String rule=String.valueOf(requested).trim();if(rule.isEmpty()||rule.equals("*"))return true;
        if(rule.contains("||")){for(String choice:rule.split("\\|\\|"))if(matches(actual,choice))return true;return false;}
        if(rule.startsWith("[")||rule.startsWith("(")){java.util.regex.Matcher ranges=java.util.regex.Pattern.compile("([\\[\\(])([^\\]\\)]*)([\\]\\)])").matcher(rule);boolean found=false;while(ranges.find()){found=true;String[] limits=ranges.group(2).split(",",-1);if(limits.length==1){if(actual.equals(limits[0].trim()))return true;continue;}if(limits.length!=2)return false;String lo=limits[0].trim(),hi=limits[1].trim();int lower=lo.isEmpty()?1:compareVersion(actual,lo),upper=hi.isEmpty()?-1:compareVersion(actual,hi);if((lo.isEmpty()||lower>0||lower==0&&ranges.group(1).equals("["))&&(hi.isEmpty()||upper<0||upper==0&&ranges.group(3).equals("]")))return true;}return !found&&actual.equals(rule);}

        for(String part:rule.split("\\s+")){if(part.isEmpty())continue;String operator=part.startsWith(">=")||part.startsWith("<=")?part.substring(0,2):">=<~^".indexOf(part.charAt(0))>=0?part.substring(0,1):"=";String expected=operator.equals("=")&&!part.startsWith("=")?part:part.substring(operator.length());expected=expected.split("\\+",2)[0];if(expected.equals("*"))continue;
            if(expected.matches(".*(?:^|[.])(?:[xX]|[*])(?:[.]|$).*")){String prefix=expected.replaceAll("[.*xX]+$","");if(!actual.equals(prefix)&&!actual.startsWith(prefix+"."))return false;continue;}
            if(!actual.matches("[0-9]+(\\.[0-9]+)*(?:-[0-9A-Za-z.-]+)?")||!expected.matches("[0-9]+(\\.[0-9]+)*(?:-[0-9A-Za-z.-]+)?")){if(operator.equals("=")&&!actual.equals(expected))return false;continue;}
            int comparison=compareVersion(actual,expected);if(operator.equals("=")&&comparison!=0||operator.equals(">=")&&comparison<0||operator.equals("<=")&&comparison>0||operator.equals(">")&&comparison<=0||operator.equals("<")&&comparison>=0)return false;
            if(operator.equals("~")||operator.equals("^")){if(comparison<0)return false;String[] parts=expected.split("-",2)[0].split("\\.");int boundary=operator.equals("~")&&parts.length>1?1:0;if(operator.equals("^")){boundary=Math.max(0,parts.length-1);for(int i=0;i<parts.length;i++)if(Integer.parseInt(parts[i])!=0){boundary=i;break;}}int[] upper=new int[Math.max(parts.length,boundary+1)];for(int i=0;i<upper.length;i++)upper[i]=i<parts.length?Integer.parseInt(parts[i]):0;upper[boundary]++;for(int i=boundary+1;i<upper.length;i++)upper[i]=0;StringBuilder cap=new StringBuilder();for(int x:upper){if(cap.length()>0)cap.append('.');cap.append(x);}if(compareVersion(actual,cap.toString())>=0)return false;}
        }return true;
    }
    private static JSONObject provider(Map<String,JSONObject> mods,String id)throws Exception {
        JSONObject direct=mods.get(id);if(direct!=null)return direct;
        for(JSONObject row:mods.values()){JSONArray aliases=row.optJSONArray("provides");if(aliases==null)continue;
            for(int n=0;n<aliases.length();n++){Object alias=aliases.get(n);if(id.equals(alias instanceof String?(String)alias:((JSONObject)alias).optString("id")))return row;}}
        return null;
    }
    private static void normalizeQuilt(JSONObject value,String field)throws Exception {
        JSONArray declarations=value.optJSONArray(field);if(declarations==null)return;
        JSONObject normalized=new JSONObject(),optional=value.optJSONObject("recommends");if(optional==null)optional=new JSONObject();
        for(int n=0;n<declarations.length();n++){Object entry=declarations.get(n);String id;Object rule="*";boolean soft=false;
            if(entry instanceof String)id=(String)entry;
            else if(entry instanceof JSONObject){JSONObject row=(JSONObject)entry;if(!row.has("id")||row.has("unless"))throw new IOException("Quilt dependency group needs manual loader review.");id=row.getString("id");rule=row.has("versions")?row.get("versions"):"*";soft=row.optBoolean("optional");}
            else throw new IOException("Quilt dependency group needs manual loader review.");
            if(normalized.has(id)||optional.has(id))throw new IOException("Repeated Quilt dependency constraints need manual loader review.");
            if(soft&&field.equals("depends"))optional.put(id,rule);else normalized.put(id,rule);
        }
        value.put(field,normalized);if(field.equals("depends"))value.put("recommends",optional);
    }
    private static String tomlLine(String raw){char quote=0;boolean escaped=false;for(int n=0;n<raw.length();n++){char c=raw.charAt(n);if(quote!=0){if(escaped)escaped=false;else if(c=='\\'&&quote=='"')escaped=true;else if(c==quote)quote=0;}else if(c=='"'||c=='\'')quote=c;else if(c=='#')return raw.substring(0,n).trim();}return raw.trim();}
    private static int compareVersion(String a,String b){
        a=a.split("\\+",2)[0];b=b.split("\\+",2)[0];
        if(!a.matches("[0-9]+(\\.[0-9]+)*(?:-[0-9A-Za-z.-]+)?")||!b.matches("[0-9]+(\\.[0-9]+)*(?:-[0-9A-Za-z.-]+)?"))return net.spudzware.nativecore.runtime.loader.LoaderMetadata.compare(a,b);
        String[] x=a.split("-",2),y=b.split("-",2),left=x[0].split("\\."),right=y[0].split("\\.");
        for(int n=0;n<Math.max(left.length,right.length);n++){java.math.BigInteger l=new java.math.BigInteger(n<left.length?left[n]:"0"),r=new java.math.BigInteger(n<right.length?right[n]:"0");int c=l.compareTo(r);if(c!=0)return c;}
        if(x.length==1||y.length==1)return x.length==y.length?0:x.length==1?1:-1;
        left=x[1].split("\\.");right=y[1].split("\\.");for(int n=0;n<Math.min(left.length,right.length);n++){String l=left[n],r=right[n];boolean ln=l.matches("[0-9]+"),rn=r.matches("[0-9]+");int c=ln&&rn?new java.math.BigInteger(l).compareTo(new java.math.BigInteger(r)):ln!=rn?ln?-1:1:l.compareTo(r);if(c!=0)return c;}return Integer.compare(left.length,right.length);
    }
}
