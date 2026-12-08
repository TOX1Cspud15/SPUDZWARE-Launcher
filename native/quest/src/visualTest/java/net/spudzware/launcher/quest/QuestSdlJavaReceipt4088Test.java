package net.spudzware.launcher.quest;
import net.spudzware.nativecore.runtime.QuestSdlJavaReceipt;
import org.junit.*;
import org.json.*;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
public class QuestSdlJavaReceipt4088Test {
 private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 private static final class Fixture{
  final Path root,cache,oldFile,newFile;final JSONObject receipt,asset;
  Fixture()throws Exception{
   root=Files.createTempDirectory("quest-sdl-receipt-");cache=Files.createDirectories(root.resolve("minecraft-runtime-cache"));Path jars=Files.createDirectories(cache.resolve("java-assets"));
   byte[] old="old jar".getBytes(),next="new checked jar".getBytes();String before=hash(old),after=hash(next);oldFile=jars.resolve(before+".jar");newFile=jars.resolve(after+".jar");Files.write(oldFile,old);Files.write(newFile,next);
   String rel="minecraft-runtime-cache/java-assets/"+oldFile.getFileName();
   asset=new JSONObject().put("asset",QuestSdlJavaReceipt.ASSET).put("checksum",after).put("size",next.length);
   JSONObject oldAsset=new JSONObject().put("asset",QuestSdlJavaReceipt.ASSET).put("checksum",before).put("size",old.length).put("repairType","BUNDLED_ASSET");
   receipt=new JSONObject().put("profile",new JSONObject().put("quest",true)).put("nativeGeneration","ANDROID_LWJGL34").put("generation","old-generation")
    .put("classpath",new JSONArray().put("keep-first.jar").put(oldFile.toFile().getCanonicalPath()).put("keep-last.jar"))
    .put("repairSources",new JSONArray().put(new JSONObject().put("path",rel).put("artifact",oldAsset)))
    .put("files",new JSONArray().put(new JSONObject().put("path",rel).put("sha256",before).put("size",old.length)).put(new JSONObject().put("path","worlds/keep.dat").put("sha256","unchanged").put("size",9)));
  }
  void bind(JSONObject candidate)throws Exception{QuestSdlJavaReceipt.rebind(candidate,asset,newFile.toFile(),root.toFile(),cache.toFile(),System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
  void rejects()throws Exception{String before=receipt.toString();try{bind(receipt);fail("Expected rejection");}catch(IOException expected){}assertEquals(before,receipt.toString());assertTrue(Files.exists(oldFile));}
 }
 @Test public void candidateReplacesOnlyOwnedBridgeAndPreservesPreviousGeneration()throws Exception{
  Fixture f=new Fixture();String original=f.receipt.toString();JSONObject candidate=new JSONObject(original);f.bind(candidate);
  assertEquals(original,f.receipt.toString());assertEquals("keep-first.jar",candidate.getJSONArray("classpath").getString(0));assertEquals(f.newFile.toFile().getCanonicalPath(),candidate.getJSONArray("classpath").getString(1));assertEquals("keep-last.jar",candidate.getJSONArray("classpath").getString(2));
  assertTrue(Files.isRegularFile(f.oldFile));assertEquals(2,candidate.getJSONArray("files").length());assertEquals("worlds/keep.dat",candidate.getJSONArray("files").getJSONObject(0).getString("path"));assertEquals(f.asset.getString("checksum"),candidate.getString("questSdlJavaBridge"));
  assertEquals(1,candidate.getJSONArray("repairSources").length());assertFalse(candidate.getJSONArray("classpath").toString().contains(f.oldFile.getFileName().toString()));
 }
 @Test public void corruptReplacementCannotChangeReceipt()throws Exception{Fixture f=new Fixture();Files.write(f.newFile,"corrupt".getBytes());f.rejects();}
 @Test public void unprovenOwnershipCannotChangeReceipt()throws Exception{Fixture f=new Fixture();f.receipt.put("repairSources",new JSONArray());f.rejects();}
 @Test public void outsideCacheProofCannotChangeReceipt()throws Exception{Fixture f=new Fixture();f.receipt.getJSONArray("repairSources").getJSONObject(0).put("path","worlds/keep.dat");f.rejects();}
 @Test public void legacyAndPhoneRoutesCannotUseRebind()throws Exception{Fixture legacy=new Fixture();legacy.receipt.put("nativeGeneration","ANDROID_GLFW_LWJGL33");legacy.rejects();Fixture phone=new Fixture();phone.receipt.getJSONObject("profile").put("quest",false);phone.rejects();}
}
