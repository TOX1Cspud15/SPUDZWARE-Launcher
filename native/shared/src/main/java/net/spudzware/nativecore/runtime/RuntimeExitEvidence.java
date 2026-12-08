package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
/** Read on an IO worker after :minecraft naturally exits. Never infers code 1. */
public final class RuntimeExitEvidence {
 private RuntimeExitEvidence(){}
 public static JSONObject read(File directory)throws Exception{
  File journal=new File(directory,"native-exit.json"),last=new File(directory,"last-run.json");
  if(!journal.isFile()||!last.isFile()||journal.length()>4096||last.length()>65536)return null;
  JSONObject exit=RuntimeFiles.object(journal),run=RuntimeFiles.object(last);
  if(exit.optInt("schema")!=1||!exit.optString("source").equals("JVM_EXIT_HOOK")||!(exit.opt("javaExitCode") instanceof Number)||exit.optInt("pid",-1)!=run.optInt("pid",-2)||exit.optLong("finishedAt")<run.optLong("startedAt",Long.MAX_VALUE))return null;
  return exit;
 }
 public static String key(JSONObject exit){return exit.optInt("pid")+":"+exit.optLong("finishedAt");}
 public static String message(File directory,JSONObject exit)throws Exception{
  int code=exit.getInt("javaExitCode");File output=new File(directory,"runtime.log");String text="";
  if(output.isFile()&&output.length()<=4*1024*1024+65536)text=new String(java.nio.file.Files.readAllBytes(output.toPath()),StandardCharsets.UTF_8);
  return "The JVM exit hook reported "+code+".\n\n"+RuntimeDiagnostics.excerpt(text,code)+(!exit.optBoolean("outputDrained")?"\nOutput capture did not drain within its deadline; the excerpt may be incomplete.":"");
 }
 public static void recover(File directory,JSONObject exit)throws Exception{
  JSONObject current=read(directory);if(current==null||!key(current).equals(key(exit)))return;exit=current;
  File last=new File(directory,"last-run.json");JSONObject run=RuntimeFiles.object(last);int code=exit.getInt("javaExitCode");
  run.put("exitKind","JAVA_EXIT").put("exitSource","JVM_EXIT_HOOK").put("javaExitCode",code).put("exitCode",code).put("signal",false).put("finishedAt",exit.getLong("finishedAt")).put("stage",code==0?"STOPPED":"CRASHED");RuntimeFiles.write(last,run);
 }
}
