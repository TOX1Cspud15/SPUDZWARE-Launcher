package net.spudzware.nativecore;
import net.spudzware.nativecore.runtime.*;
import org.json.*;import org.junit.*;import org.junit.rules.TemporaryFolder;
import java.io.*;import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
/** Concrete argv false-positive and generation-safe exit evidence regressions. */
public class QuestRuntimeEvidenceTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 @Test public void argvAndErrorFileAreNeverExceptions(){
  String command="SPUDZWARE 4014 · 26.3 · fabric\n-Xmx1536M -Xms512M -XX:ErrorFile=/dev/null -XX:-HeapDumpOnOutOfMemoryError -Djava.library.path=/data/user/0/runtime\nRuntime environment LD_LIBRARY_PATH=/data/error files\nJVM arguments: java.lang.IllegalStateException: not an exception\nLaunch command: Error: fabricated metadata\nCalling JLI_Launch\n";
  assertEquals("No Java exception was captured before JVM exit 1.",RuntimeDiagnostics.excerpt(command,1));
  assertEquals("No Java exception was captured.",RuntimeDiagnostics.excerpt(command));
 }
 @Test public void actualFirstErrorExcludesPreviousArgv(){
  String s=RuntimeDiagnostics.excerpt("-XX:ErrorFile=/dev/null\nRuntime environment JAVA_HOME=/private/path\nError: Could not find or load main class missing.Main\nCaused by: java.lang.ClassNotFoundException: missing.Main\n",1);
  assertTrue(s.contains("Could not find or load main class"));assertTrue(s.contains("Caused by:"));assertFalse(s.contains("ErrorFile"));assertFalse(s.contains("JAVA_HOME"));
 }
 @Test public void realThrowableAndFabricPrefixesAreRecognized(){
  for(String line:new String[]{"Exception in thread \"main\" java.lang.IllegalStateException: broken","java.lang.UnsatisfiedLinkError: missing.so","[20:39:41] [main/ERROR] net.fabricmc.loader.impl.FormattedException: Incompatible mods found!","Caused by: java.lang.ClassNotFoundException: missing.Main","Error occurred during initialization of VM","Unrecognized VM option 'fixture'","[main/FATAL] Incompatible mods found!"})assertTrue(line,RuntimeDiagnostics.excerpt(line).startsWith("First error / exception excerpt:"));
 }
 @Test public void absenceUsesActualExitCodeAndNeverBlamesAMod(){assertEquals("No Java exception was captured before JVM exit 7.",RuntimeDiagnostics.excerpt("Calling JLI_Launch\n",7));assertFalse(RuntimeDiagnostics.excerpt("").contains("mod"));}
 private File directory()throws Exception{File dir=temp.newFolder();RuntimeFiles.write(new File(dir,"last-run.json"),new JSONObject().put("pid",8682).put("startedAt",1000).put("stage","JLI_STARTING"));return dir;}
 private JSONObject exit()throws Exception{return new JSONObject().put("schema",1).put("source","JVM_EXIT_HOOK").put("pid",8682).put("javaExitCode",1).put("finishedAt",2000).put("outputDrained",true);}
 @Test public void matchingNativeExitRecoversCorrectCodeAndFirstException()throws Exception{File dir=directory();RuntimeFiles.write(new File(dir,"native-exit.json"),exit());java.nio.file.Files.write(new File(dir,"runtime.log").toPath(),"-XX:ErrorFile=/dev/null\njava.lang.UnsatisfiedLinkError: fixture.so\n".getBytes(StandardCharsets.UTF_8));JSONObject e=RuntimeExitEvidence.read(dir);assertNotNull(e);RuntimeExitEvidence.recover(dir,e);JSONObject record=RuntimeFiles.object(new File(dir,"last-run.json"));assertEquals("JAVA_EXIT",record.getString("exitKind"));assertEquals(1,record.getInt("javaExitCode"));assertEquals("CRASHED",record.getString("stage"));assertTrue(RuntimeExitEvidence.message(dir,e).contains("UnsatisfiedLinkError"));assertFalse(RuntimeExitEvidence.message(dir,e).contains("ErrorFile"));}
 @Test public void staleWrongPidOrPriorRunCannotOverwriteCurrentRun()throws Exception{File dir=directory();for(JSONObject e:new JSONObject[]{exit().put("pid",12),exit().put("finishedAt",999),exit().put("schema",2),exit().put("source","ANDROID_KILL"),exit().put("javaExitCode",JSONObject.NULL)}){RuntimeFiles.write(new File(dir,"native-exit.json"),e);assertNull(RuntimeExitEvidence.read(dir));}assertFalse(RuntimeFiles.object(new File(dir,"last-run.json")).has("javaExitCode"));}
 @Test public void missingOutputReportsExactAbsenceWithoutLaunchArguments()throws Exception{File dir=directory();assertEquals("The JVM exit hook reported 1.\n\nNo Java exception was captured before JVM exit 1.",RuntimeExitEvidence.message(dir,exit()));assertTrue(RuntimeExitEvidence.message(dir,exit().put("outputDrained",false)).contains("did not drain"));}
 @Test public void zeroExitIsNotReportedAsCrash()throws Exception{File dir=directory();JSONObject e=exit().put("javaExitCode",0);RuntimeFiles.write(new File(dir,"native-exit.json"),e);RuntimeExitEvidence.recover(dir,e);assertEquals("STOPPED",RuntimeFiles.object(new File(dir,"last-run.json")).getString("stage"));}
}
