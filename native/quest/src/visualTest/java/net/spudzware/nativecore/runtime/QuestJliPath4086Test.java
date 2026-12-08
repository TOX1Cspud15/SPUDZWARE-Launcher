package net.spudzware.nativecore.runtime;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class QuestJliPath4086Test {
 @Rule public TemporaryFolder temporary=new TemporaryFolder();
 private File jvm,natives;private String existing;private Map<String,File> installed=new HashMap<>();
 // Android uses POSIX path lists; Windows drive letters/backslashes must not enter this model.
 private File posix(String path){return new File(path){@Override public String getParent(){return path.substring(0,path.lastIndexOf('/'));}@Override public String toString(){return path;}};}
 @Before public void installation()throws Exception {jvm=posix("/data/app/java25/lib/server/libjvm.so");natives=posix("/data/app/lwjgl34");installed.put(jvm.getParent(),temporary.newFile("libjvm.so"));existing=jvm.getParent()+":/data/app/java25/lib:/apk/lib/arm64";}
 /** Models OpenJDK25 java_md.c RequiresSetenv and ContainsLibJVM, not a real JVM launch. */
 private boolean requiresReexec(String path){
  if(path==null||path.startsWith(jvm.getParent()))return false;
  if(!path.contains("lib/client")&&!path.contains("lib/server"))return false;
  for(String part:path.split(":"))if((part.contains("lib/client")||part.contains("lib/server"))&&installed.containsKey(part)&&installed.get(part).isFile())return true;
  return false;
 }
 @Test public void capturedSdlPrefixReproducesUpstreamReexecConditionButCorrectedQuestOrderDoesNot(){
  String old=natives+":"+existing;assertTrue("Old recorded structure triggers upstream RequiresSetenv",requiresReexec(old));
  assertFalse("Selected JVM must remain first to avoid re-exec",requiresReexec(RuntimeNativeBridge.sdlLibraryPath(true,jvm,natives,existing)));
 }
 @Test public void phoneSdlOrderingNowAlsoPreservesTheSelectedJvm(){assertEquals(jvm.getParent()+":"+natives+":"+existing,RuntimeNativeBridge.sdlLibraryPath(false,jvm,natives,existing));assertFalse(requiresReexec(RuntimeNativeBridge.sdlLibraryPath(false,jvm,natives,existing)));}
 @Test public void questRetainsEveryNativeSearchEntryAndItsPreviousRelativeOrder(){
  String corrected=RuntimeNativeBridge.sdlLibraryPath(true,jvm,natives,existing);
  assertEquals(jvm.getParent(),corrected.split(":")[0]);assertEquals(natives+":"+existing,corrected.substring(corrected.indexOf(':')+1));
 }
 @Test public void differentSelectedJavaInstallationCannotReuseAnotherJvmPrefix()throws Exception {
  File other=posix("/data/app/other-java/lib/server");String wrong=other+":"+natives+":"+existing;assertTrue(requiresReexec(wrong));assertFalse(requiresReexec(RuntimeNativeBridge.sdlLibraryPath(true,jvm,natives,wrong)));
 }
}
