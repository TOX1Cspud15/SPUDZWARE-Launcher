package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.NativeInstances;
import org.json.*;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.TimeUnit;
/** Rename first, atomically remove metadata, then remove only the selected tombstone. */
public final class InstanceDeletion {
 private static final String[] WORLD_PATHS={"game/saves","game/backups","game/simplebackups","game/ftbbackups","backups"};
 private InstanceDeletion(){}
 // Context.filesDir may have an Android app-root alias. Resolve that trusted ancestor
 // once, then still reject redirection of each managed child beneath it.
 private static File folder(File root,String name)throws IOException{File base=root.getCanonicalFile(),f=new File(base,name);if(!f.getCanonicalFile().equals(f.getAbsoluteFile())||!f.getCanonicalFile().getParentFile().equals(base))throw new IOException("Unsafe deletion directory; data preserved.");return f;}
 private static File instanceDirectory(NativeInstances s,String id)throws Exception{File requested=s.directory(id),content=folder(requested.getParentFile().getParentFile(),"native-content"),live=new File(content,id);if(!live.getCanonicalFile().equals(live.getAbsoluteFile()))throw new IOException("Unsafe instance directory; data preserved.");return live;}
 // Small atomic deletion records must remain possible below installation headroom.
 // An actual write failure still aborts safely; installation storage guards are unchanged.
 private static void record(File file,JSONObject state)throws IOException{
  byte[] bytes=state.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);if(bytes.length>65536)throw new IOException("Deletion record exceeds limit.");File parent=file.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Cannot write deletion record.");File partial=File.createTempFile("deletion-",".partial",parent);
  try{try(FileOutputStream out=new FileOutputStream(partial)){out.write(bytes);out.getFD().sync();}Files.move(partial.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(partial.toPath());}
 }
 private static long finish(File root,File trash,File journal,JSONObject state)throws Exception{
  long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2),retained=0;
  if(state.optBoolean("keepWorlds",false)){
   File archive=RuntimeFiles.safe(folder(root,"retained-instance-worlds"),state.getString("tombstone"));if(!archive.getCanonicalFile().equals(archive.getAbsoluteFile()))throw new IOException("Unsafe retained-world directory.");if(!archive.isDirectory()&&!archive.mkdirs())throw new IOException("Cannot retain worlds; cleanup deferred.");
   record(new File(archive,"retention.json"),new JSONObject(state.toString()).put("retentionNote","World/backup folders only; export before clearing app data. No automatic restore/undo."));
   for(String path:WORLD_PATHS){File from=RuntimeFiles.safe(trash,path),to=RuntimeFiles.safe(archive,path);if(from.exists()){RuntimeStorage.size(from,deadline);if(to.exists())throw new IOException("Both world copies exist; cleanup deferred without overwriting either.");if(!to.getParentFile().isDirectory()&&!to.getParentFile().mkdirs())throw new IOException("Cannot retain worlds; cleanup deferred.");Files.move(from.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE);}if(to.exists())retained+=RuntimeStorage.size(to,deadline);}
   state.put("retainedWorldsPath","retained-instance-worlds/"+state.getString("tombstone")).put("retainedWorldBytes",retained);
  }
  RuntimeStorage.deleteManagedTree(trash,deadline);Files.deleteIfExists(journal.toPath());return retained;
 }
 private static boolean contains(NativeInstances s,String id)throws Exception{JSONArray a=s.read();for(int i=0;i<a.length();i++)if(id.equals(a.getJSONObject(i).getString("id")))return true;return false;}
 public static JSONObject review(NativeInstances s,String id)throws Exception{JSONObject p=s.get(id);if(net.spudzware.nativecore.NativeOperations.activeInstance(id))throw new IOException("Instance installation is active. Stop it before deleting.");long size=RuntimeStorage.size(instanceDirectory(s,id),System.nanoTime()+TimeUnit.SECONDS.toNanos(30));return new JSONObject().put("instanceId",id).put("name",p.getString("name")).put("minecraftVersion",p.getString("minecraftVersion")).put("loader",p.getString("loader")).put("bytes",size).put("scope","Selected instance mods, config, screenshots, runtime and receipts only. Keep world/backup folders by default; deleting worlds is a separate explicit choice. Shared assets, Java, accounts and other instances remain.");}
 public static JSONObject delete(NativeInstances s,String id)throws Exception{return delete(s,id,true,()->false);}
 public static JSONObject delete(NativeInstances s,String id,java.util.function.BooleanSupplier cancel)throws Exception{return delete(s,id,true,cancel);}
 public static JSONObject delete(NativeInstances s,String id,boolean keepWorlds,java.util.function.BooleanSupplier cancel)throws Exception{
  UUID.fromString(id);if(cancel.getAsBoolean())throw new InterruptedIOException("Instance deletion cancelled; data preserved.");
  synchronized(s){try(RuntimeLease tx=RuntimeLease.acquire(folder(instanceDirectory(s,id).getParentFile().getParentFile(),"instance-deletions"))){
   JSONObject reviewed=review(s,id);File live=instanceDirectory(s,id),root=live.getParentFile().getParentFile(),journals=folder(root,"instance-deletions");journals.mkdirs();File journal=RuntimeFiles.safe(journals,id+".json");if(journal.exists())throw new IOException("A previous deletion needs recovery before retrying.");String token=id+"-"+UUID.randomUUID();File trashRoot=folder(root,"deleted-instance-data"),trash=RuntimeFiles.safe(trashRoot,token);trashRoot.mkdirs();
   JSONObject state=new JSONObject(reviewed.toString()).put("tombstone",token).put("phase","PREPARED").put("keepWorlds",keepWorlds);
   try(RuntimeLease owner=RuntimeLease.acquire(live)){
    RuntimeStorage.size(live,System.nanoTime()+TimeUnit.MINUTES.toNanos(2));if(cancel.getAsBoolean())throw new InterruptedIOException("Instance deletion cancelled; data preserved.");record(journal,state);Files.move(live.toPath(),trash.toPath(),StandardCopyOption.ATOMIC_MOVE);
    try{if(cancel.getAsBoolean())throw new InterruptedIOException("Instance deletion cancelled before commit; data restored.");s.remove(id);}catch(Exception e){if(contains(s,id)){Files.move(trash.toPath(),live.toPath(),StandardCopyOption.ATOMIC_MOVE);Files.deleteIfExists(journal.toPath());throw e;}}
    state.put("phase","COMMITTED");try{record(journal,state);}catch(IOException pending){/* Metadata membership determines commit after restart. */}
   }
   boolean pending=false;long retained=0;try{retained=finish(root,trash,journal,state);reviewed.put("retainedWorldsPath",state.optString("retainedWorldsPath")).put("retainedWorldBytes",retained);}catch(Exception cleanup){pending=true;reviewed.put("cleanupError",String.valueOf(cleanup.getMessage()));}
   return reviewed.put("keepWorlds",keepWorlds).put("deleted",true).put("cleanupPending",pending).put("bytesRemoved",pending?JSONObject.NULL:Math.max(0,reviewed.getLong("bytes")-retained));
  }}
 }
 public static JSONArray recover(NativeInstances s,File root)throws Exception{
  JSONArray pending=new JSONArray();File folder=folder(root,"instance-deletions");File[] files=folder.listFiles();if(files==null)return pending;RuntimeLease lease;try{lease=RuntimeLease.acquire(folder);}catch(IOException busy){return pending;}
  try(RuntimeLease held=lease){synchronized(s){for(File journal:files){if(!journal.getName().matches("[a-f0-9-]{36}\\.json"))continue;JSONObject state=RuntimeFiles.object(journal);String id=state.getString("instanceId");UUID.fromString(id);if(!journal.getName().equals(id+".json"))throw new IOException("Deletion record identity mismatch; data preserved.");String token=state.getString("tombstone");if(!token.matches(java.util.regex.Pattern.quote(id)+"-[a-f0-9-]{36}"))throw new IOException("Invalid deletion record; data preserved.");File live=instanceDirectory(s,id),trash=RuntimeFiles.safe(folder(root,"deleted-instance-data"),token);
   if(contains(s,id)){if(trash.exists()){if(live.exists())throw new IOException("Deletion recovery found both directories; data preserved.");Files.move(trash.toPath(),live.toPath(),StandardCopyOption.ATOMIC_MOVE);}Files.deleteIfExists(journal.toPath());}else if(trash.exists())pending.put(state);else Files.deleteIfExists(journal.toPath());
  }}}return pending;
 }
 public static void finishPending(NativeInstances s,File root)throws Exception{JSONArray pending=recover(s,root);for(int i=0;i<pending.length();i++){JSONObject p=pending.getJSONObject(i);String id=p.getString("instanceId");if(contains(s,id))throw new IOException("Instance restored; cleanup cancelled.");finish(root,RuntimeFiles.safe(folder(root,"deleted-instance-data"),p.getString("tombstone")),new File(root,"instance-deletions/"+id+".json"),p);}}
}
