package net.spudzware.launcher.mobile;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.launcher.mobile.hosting.*;
import org.json.*;
import java.io.*;
import java.net.URLEncoder;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/** Phone launcher content operations only. Does not configure or start a game/server. */
final class PhoneContentLibrary implements AutoCloseable {
    enum Kind {
        MODS("Mods"), PLUGINS("Plugins"), SHADERS("Shaders"), PACKS("Modpacks");
        final String label; Kind(String label){this.label=label;}
    }
    private final Context context;
    private final NativeInstances instances;
    private final HostRepository servers;
    private volatile CatalogHttp active;
    private volatile boolean closed;
    private final Set<File> imports=java.util.concurrent.ConcurrentHashMap.newKeySet();
    PhoneContentLibrary(Context context,NativeInstances instances){this.context=context;this.instances=instances;servers=new HostRepository(context,null);}
    private static String encode(String text)throws Exception{return URLEncoder.encode(text,"UTF-8");}
    JSONArray servers()throws Exception {
        JSONArray all=servers.list(),paper=new JSONArray();
        for(int i=0;i<all.length();i++)if(all.getJSONObject(i).getJSONObject("settings").optString("software").equals("paper"))paper.put(all.getJSONObject(i));
        return paper;
    }
    JSONObject server(String id)throws Exception {JSONObject row=servers.read(id);if(!row.getJSONObject("settings").optString("software").equals("paper"))throw new IOException("Choose a Paper server for plugins.");return row;}
    static String minecraft(Kind kind,JSONObject target){return target==null?"":kind==Kind.PLUGINS?target.optJSONObject("settings").optString("minecraftVersion"):target.optString("minecraftVersion");}
    JSONObject search(String text,Kind kind,JSONObject target,boolean matchVersion,String sort,int page)throws Exception {
        if(text.length()>120||page<0||page>800||!Arrays.asList("relevance","downloads","updated","newest").contains(sort))throw new IOException("Invalid search filters.");
        JSONArray facets=new JSONArray().put(new JSONArray().put("project_type:"+(kind==Kind.PACKS?"modpack":kind==Kind.SHADERS?"shader":"mod")));
        if(kind==Kind.PLUGINS)facets.put(new JSONArray().put("categories:paper"));
        else if(kind==Kind.MODS&&target!=null&&!target.optString("loader").equals("vanilla")){
            JSONArray loaders=new JSONArray().put("categories:"+target.optString("loader"));if(target.optString("loader").equals("quilt"))loaders.put("categories:fabric");facets.put(loaders);
        }
        if(matchVersion&&target!=null&&kind!=Kind.PACKS)facets.put(new JSONArray().put("versions:"+minecraft(kind,target)));
        try(CatalogHttp http=new CatalogHttp()){active=http;return (JSONObject)http.json("https://api.modrinth.com/v2/search?query="+encode(text)+"&facets="+encode(facets.toString())+"&limit=12&offset="+(page*12)+"&index="+sort);}finally{active=null;}
    }
    JSONObject plan(Kind kind,JSONObject target,String project)throws Exception {
        if(kind!=Kind.PLUGINS&&kind!=Kind.SHADERS)throw new IOException("Use the mod or modpack installer.");
        if(target==null)throw new IOException("Choose a destination first.");
        JSONArray files=new JSONArray();try(CatalogHttp http=new CatalogHttp()){active=http;resolve(http,kind,target,ContentPolicy.id(project),null,new HashMap<>(),files);}finally{active=null;}
        return new JSONObject().put("kind",kind.name()).put("targetId",target.getString("id")).put("minecraftVersion",minecraft(kind,target)).put("files",files);
    }
    private void resolve(CatalogHttp http,Kind kind,JSONObject target,String project,String versionId,Map<String,String> seen,JSONArray files)throws Exception {
        if(Thread.currentThread().isInterrupted()||seen.size()>=32)throw new IOException("Dependency request cancelled or too large.");
        String mc=minecraft(kind,target);
        JSONArray versions=versionId==null?(JSONArray)http.json("https://api.modrinth.com/v2/project/"+ContentPolicy.id(project)+"/version?game_versions="+encode(new JSONArray().put(mc).toString())+(kind==Kind.PLUGINS?"&loaders="+encode(new JSONArray().put("paper").toString()):"")):new JSONArray().put((JSONObject)http.json("https://api.modrinth.com/v2/version/"+ContentPolicy.id(versionId)));
        JSONObject chosen=null;
        for(int i=0;i<versions.length();i++){JSONObject v=versions.getJSONObject(i);if(!contains(v.optJSONArray("game_versions"),mc)||kind==Kind.PLUGINS&&!contains(v.optJSONArray("loaders"),"paper"))continue;if(chosen==null||v.optString("version_type").equals("release")&&!chosen.optString("version_type").equals("release")||v.optString("version_type").equals(chosen.optString("version_type"))&&v.optString("date_published").compareTo(chosen.optString("date_published"))>0)chosen=v;}
        if(chosen==null)throw new IOException("No release matches this Minecraft version and destination.");
        String id=ContentPolicy.id(chosen.getString("project_id"));if(project!=null&&!id.equals(project))throw new IOException("Dependency identity changed.");
        if(seen.containsKey(id)){if(!seen.get(id).equals(chosen.getString("id")))throw new IOException("Dependencies require different versions of the same project.");return;}
        seen.put(id,chosen.getString("id"));
        JSONObject details=(JSONObject)http.json("https://api.modrinth.com/v2/project/"+id);
        if(!details.optString("project_type").equals(kind==Kind.SHADERS?"shader":"mod"))throw new IOException("Project has the wrong content type.");
        JSONArray dependencies=chosen.optJSONArray("dependencies");
        if(dependencies!=null)for(int i=0;i<dependencies.length();i++){JSONObject dep=dependencies.getJSONObject(i);if(!dep.optString("dependency_type").equals("required"))continue;String p=dep.isNull("project_id")?null:dep.optString("project_id",null),v=dep.isNull("version_id")?null:dep.optString("version_id",null);if(p==null&&v==null)throw new IOException("A required dependency needs manual review.");resolve(http,kind,target,p,v,seen,files);}
        JSONArray downloads=chosen.getJSONArray("files");JSONObject file=null;for(int i=0;i<downloads.length();i++){JSONObject f=downloads.getJSONObject(i);if(file==null||f.optBoolean("primary"))file=f;if(f.optBoolean("primary"))break;}
        if(file==null)throw new IOException("This release has no downloadable file.");
        String name=ContentPolicy.fileName(file.getString("filename"));if(!name.endsWith(kind==Kind.SHADERS?".zip":".jar"))throw new IOException("This release has an unsupported file type.");
        ContentPolicy.url(file.getString("url"),true);String hash=file.getJSONObject("hashes").getString("sha512");if(!hash.matches("[a-f0-9]{128}"))throw new IOException("The release is missing its checksum.");
        files.put(new JSONObject().put("projectId",id).put("name",details.getString("title")).put("filename",name).put("version",chosen.getString("version_number")).put("url",file.getString("url")).put("sha512",hash).put("size",file.getLong("size")));
    }
    private static boolean contains(JSONArray rows,String value){if(rows!=null)for(int i=0;i<rows.length();i++)if(value.equals(rows.optString(i)))return true;return false;}
    JSONArray inventory(Kind kind,JSONObject target)throws Exception {
        if(target==null)return new JSONArray();
        if(kind==Kind.MODS){JSONObject current=instances.get(target.getString("id"));JSONArray mods=current.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject item=mods.getJSONObject(i);if(!item.optBoolean("enabled"))item.remove("actualPath");}JSONArray found=InstanceModInventory.scan(instances,current),installed=new JSONArray();for(int i=0;i<found.length();i++)if(!found.getJSONObject(i).optBoolean("removed"))installed.put(found.getJSONObject(i));return installed;}
        if(kind==Kind.PACKS){JSONArray found=new JSONArray(),mods=instances.get(target.getString("id")).optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++)if(mods.getJSONObject(i).optBoolean("pack"))found.put(mods.getJSONObject(i));return found;}
        File folder=folder(kind,target);File[] list=folder.listFiles();JSONArray rows=new JSONArray();if(list==null)return rows;if(list.length>2048)throw new IOException("Too many content files to list.");Arrays.sort(list,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        for(File f:list){String suffix=kind==Kind.SHADERS?".zip":".jar";if(!f.isFile()||!(f.getName().endsWith(suffix)||f.getName().endsWith(suffix+".disabled")))continue;File safe=HostFiles.child(folder,f.getName());rows.put(new JSONObject().put("name",f.getName().replaceFirst("\\.disabled$","")).put("filename",f.getName()).put("enabled",!f.getName().endsWith(".disabled")).put("sha256",RuntimeFiles.sha256(safe,deadline)).put("size",f.length()).put("contentKind",kind.name()));}
        return rows;
    }
    private File folder(Kind kind,JSONObject target)throws Exception {
        if(kind==Kind.PLUGINS){server(target.getString("id"));return HostFiles.child(servers.directory(target.getString("id")),"plugins");}
        if(kind==Kind.SHADERS)return HostFiles.child(instances.gameDirectory(target.getString("id")),"shaderpacks");
        throw new IOException("Unsupported content folder.");
    }
    private AutoCloseable lease(Kind kind,JSONObject target)throws Exception{return kind==Kind.PLUGINS?ServerWorkspace.lock(servers.directory(target.getString("id"))):RuntimeLease.acquire(instances.directory(target.getString("id")));}
    void change(Kind kind,JSONObject target,JSONObject item,boolean remove)throws Exception {
        if(kind==Kind.MODS||kind==Kind.PACKS)throw new IOException("Use the reviewed mod manager.");
        try(AutoCloseable held=lease(kind,target)){File parent=folder(kind,target),source=HostFiles.child(parent,InstanceModInventory.localFileName(item.getString("filename")));String hash=RuntimeFiles.sha256(source,System.nanoTime()+TimeUnit.MINUTES.toNanos(2));if(!hash.equals(item.getString("sha256")))throw new IOException("This file changed. Refresh installed content before changing it.");
            if(remove)Files.delete(source.toPath());else {String name=source.getName();File next=HostFiles.child(parent,name.endsWith(".disabled")?name.substring(0,name.length()-9):name+".disabled");if(next.exists())throw new IOException("The destination already exists; both files were preserved.");Files.move(source.toPath(),next.toPath(),StandardCopyOption.ATOMIC_MOVE);}}
    }
    File stage(Uri uri)throws Exception {
        if(closed||!"content".equals(uri.getScheme()))throw new IOException("Choose a document with the Android file picker.");
        String name="";try(android.database.Cursor cursor=context.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}
        name=InstanceModInventory.localFileName(name);File dir=new File(context.getCacheDir(),"phone-content-imports");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Import storage unavailable.");File file=new File(dir,UUID.randomUUID()+"-"+name);imports.add(file);
        try(InputStream in=context.getContentResolver().openInputStream(uri);OutputStream out=StorageGuard.output(file)){if(in==null)throw new IOException("Cannot read this document.");long count=0;byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){if(closed||Thread.currentThread().isInterrupted()||(count+=n)>128L*1024*1024)throw new IOException("Import cancelled or exceeds 128 MB.");out.write(buffer,0,n);}if(closed)throw new IOException("Import cancelled.");return file;}catch(Exception e){Files.deleteIfExists(file.toPath());imports.remove(file);throw e;}
    }
    static void inspect(File file,Kind kind)throws Exception {
        if(kind==Kind.PACKS)throw new IOException("Install modpacks from the Modpacks browser.");
        if(file.length()==0||file.length()>128L*1024*1024)throw new IOException("The content file is empty or too large.");
        if(kind==Kind.MODS){MobileModPolicy.inspect(file);return;}
        boolean supported=false;int count=0;long total=0;
        try(ZipFile zip=new ZipFile(file)){Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){ZipEntry entry=entries.nextElement();ContentPolicy.archivePath(entry.getName());if(++count>10000)throw new IOException("Archive has too many entries.");if(entry.isDirectory())continue;long size=entry.getSize();if(size<0||size>64L*1024*1024||(total+=size)>256L*1024*1024)throw new IOException("Archive exceeds content limits.");supported|=kind==Kind.SHADERS?entry.getName().startsWith("shaders/"):entry.getName().equals("plugin.yml")||entry.getName().equals("paper-plugin.yml");}}
        if(!supported)throw new IOException(kind==Kind.SHADERS?"Choose a shader ZIP containing a shaders folder.":"Choose a Paper/Bukkit plugin JAR. Client mods belong in Mods.");
    }
    void importFile(Kind kind,JSONObject target,File source,String filename)throws Exception {
        inspect(source,kind);filename=InstanceModInventory.localFileName(filename);
        if(!filename.endsWith(kind==Kind.SHADERS?".zip":".jar"))throw new IOException("The filename has the wrong extension.");
        if(kind==Kind.MODS){importMod(target,source,filename);return;}
        LinkedHashMap<String,File> files=new LinkedHashMap<>();files.put(filename,source);installFiles(kind,target,files);
    }
    private void installFiles(Kind kind,JSONObject target,LinkedHashMap<String,File> files)throws Exception {
        try(AutoCloseable held=lease(kind,target)){
            File dir=folder(kind,target);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Content storage unavailable.");
            LinkedHashMap<File,File> staged=new LinkedHashMap<>();List<File> created=new ArrayList<>();long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
            try{
                for(Map.Entry<String,File> entry:files.entrySet()){
                    inspect(entry.getValue(),kind);File to=HostFiles.child(dir,InstanceModInventory.localFileName(entry.getKey()));
                    if(to.exists()){if(RuntimeFiles.sha256(to,deadline).equals(RuntimeFiles.sha256(entry.getValue(),deadline)))continue;throw new IOException("A different "+to.getName()+" is installed. Remove it first to replace it.");}
                    StorageGuard.require(to,entry.getValue().length());File part=HostFiles.child(dir,".import-"+UUID.randomUUID());staged.put(to,part);RuntimeFiles.copy(entry.getValue(),part);
                }
                for(Map.Entry<File,File> entry:staged.entrySet()){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Installation cancelled.");Files.move(entry.getValue().toPath(),entry.getKey().toPath(),StandardCopyOption.ATOMIC_MOVE);created.add(entry.getKey());}
            }catch(Exception e){for(File f:created)Files.deleteIfExists(f.toPath());throw e;}
            finally{for(File part:staged.values())Files.deleteIfExists(part.toPath());}
        }
    }
    private void importMod(JSONObject target,File source,String name)throws Exception {
        String id=target.getString("id");File root=instances.directory(id);long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        try(RuntimeLease held=RuntimeLease.acquire(root)){JSONObject current=instances.get(id);if(!SpudzwareMinecraftRuntime.selectionFingerprint(current).equals(SpudzwareMinecraftRuntime.selectionFingerprint(target)))throw new IOException("The instance changed; import again into the intended version.");File to=HostFiles.child(instances.gameDirectory(id),"mods/"+name);if(to.exists()||InstanceModInventory.required(root).contains(name))throw new IOException("This mod is already installed or belongs to the runtime. Manage the existing entry instead.");JSONArray existing=current.optJSONArray("mods");if(existing!=null)for(int i=0;i<existing.length();i++)if(name.equals(existing.getJSONObject(i).optString("filename")))throw new IOException("This mod already has an installed entry. Enable or remove it first.");
            List<File> jars=new ArrayList<>();File[] live=to.getParentFile().listFiles();if(live!=null)for(File f:live)if(f.getName().endsWith(".jar"))jars.add(f);jars.add(source);int javaMajor=21;File pointer=new File(root,"runtime4010/current.json");if(pointer.isFile()){JSONObject receipt=RuntimeFiles.object(new File(ManagedRuntimePaths.generation(root,RuntimeFiles.object(pointer).getString("generation")),"installed.json"));javaMajor=receipt.getJSONObject("profile").getInt("javaMajor");}ModDependencyGraph.validate(jars,current,javaMajor);
            String hash=RuntimeFiles.sha256(source,deadline);try(InstanceTransaction tx=new InstanceTransaction(root,"content",deadline)){String retained="content/mods/import-"+hash+".jar";tx.put(retained,source,false,null);tx.put("game/mods/"+name,source,false,null);JSONObject next=new JSONObject(current.toString());JSONArray rows=next.optJSONArray("mods");if(rows==null)rows=new JSONArray();rows.put(new JSONObject().put("projectId","manual:"+name).put("filename",name).put("name",name).put("version","Imported").put("manual",true).put("enabled",true).put("sha512",CatalogHttp.hash(source)).put("sourcePath",retained).put("actualPath","game/mods/"+name));next.put("mods",rows).put("contentRevision",tx.token);instances.replace(id,next);tx.commit();}}
    }
    void install(JSONObject plan)throws Exception {
        Kind kind=Kind.valueOf(plan.getString("kind"));JSONObject target=kind==Kind.PLUGINS?server(plan.getString("targetId")):instances.get(plan.getString("targetId"));if(!minecraft(kind,target).equals(plan.getString("minecraftVersion")))throw new IOException("The target version changed. Review again.");
        File temporary=new File(context.getCacheDir(),"phone-content-"+UUID.randomUUID());temporary.mkdirs();
        try(CatalogHttp http=new CatalogHttp()){active=http;JSONArray files=plan.getJSONArray("files");LinkedHashMap<String,File> staged=new LinkedHashMap<>();for(int i=0;i<files.length();i++){JSONObject row=files.getJSONObject(i);String name=ContentPolicy.fileName(row.getString("filename"));if(staged.containsKey(name))throw new IOException("Dependencies use the same filename; review them separately.");File file=new File(temporary,name);http.download(row.getString("url"),file,row.getString("sha512"));if(file.length()!=row.getLong("size"))throw new IOException("Download size changed.");staged.put(name,file);}installFiles(kind,target,staged);}finally{active=null;File[] files=temporary.listFiles();if(files!=null)for(File f:files)Files.deleteIfExists(f.toPath());Files.deleteIfExists(temporary.toPath());}
    }
    void cancel(){CatalogHttp http=active;if(http!=null)http.cancel();}
    @Override public void close(){closed=true;cancel();for(File file:imports)try{Files.deleteIfExists(file.toPath());}catch(IOException ignored){}imports.clear();}
}
