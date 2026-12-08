package net.spudzware.nativecore.runtime;

import org.json.*;
import org.junit.*;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class PhoneSdlJavaReceiptTest {
    private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static final class Fixture {
        final Path root, cache, oldFile, newFile;
        final JSONObject receipt, asset;
        Fixture()throws Exception {
            root=Files.createTempDirectory("phone-sdl-receipt-");
            cache=Files.createDirectories(root.resolve("minecraft-runtime-cache"));
            Path jars=Files.createDirectories(cache.resolve("java-assets"));
            byte[] old="original phone bridge".getBytes(), next="corrected phone bridge".getBytes();
            String before=hash(old), after=hash(next);
            oldFile=jars.resolve(before+".jar");newFile=jars.resolve(after+".jar");
            Files.write(oldFile,old);Files.write(newFile,next);
            String rel="minecraft-runtime-cache/java-assets/"+oldFile.getFileName();
            asset=new JSONObject().put("asset",QuestSdlJavaReceipt.ASSET).put("checksum",after).put("size",next.length);
            JSONObject oldAsset=new JSONObject().put("asset",QuestSdlJavaReceipt.ASSET).put("checksum",before).put("size",old.length).put("repairType","BUNDLED_ASSET");
            receipt=new JSONObject().put("profile",new JSONObject().put("quest",false)).put("nativeGeneration","ANDROID_LWJGL34").put("generation","old-generation")
                .put("classpath",new JSONArray().put("keep-first.jar").put(oldFile.toFile().getCanonicalPath()).put("keep-last.jar"))
                .put("repairSources",new JSONArray().put(new JSONObject().put("path",rel).put("artifact",oldAsset)))
                .put("files",new JSONArray().put(new JSONObject().put("path",rel).put("sha256",before).put("size",old.length)).put(new JSONObject().put("path","worlds/keep.dat").put("sha256","unchanged").put("size",9)));
        }
        void bind(JSONObject candidate)throws Exception {
            QuestSdlJavaReceipt.rebindPhone(candidate,asset,newFile.toFile(),root.toFile(),cache.toFile(),System.nanoTime()+TimeUnit.SECONDS.toNanos(15));
        }
        void rejects()throws Exception {
            String before=receipt.toString();
            try{bind(receipt);fail("Expected rejection");}catch(IOException expected){}
            assertEquals(before,receipt.toString());assertTrue(Files.exists(oldFile));
        }
    }
    @Test public void onlyOwnedBridgeChangesInCandidateAndOldBytesRemain()throws Exception {
        Fixture f=new Fixture();String original=f.receipt.toString();JSONObject candidate=new JSONObject(original);f.bind(candidate);
        assertEquals(original,f.receipt.toString());assertTrue(Files.isRegularFile(f.oldFile));
        assertEquals("keep-first.jar",candidate.getJSONArray("classpath").getString(0));
        assertEquals(f.newFile.toFile().getCanonicalPath(),candidate.getJSONArray("classpath").getString(1));
        assertEquals("keep-last.jar",candidate.getJSONArray("classpath").getString(2));
        assertEquals(2,candidate.getJSONArray("files").length());
        assertEquals("worlds/keep.dat",candidate.getJSONArray("files").getJSONObject(0).getString("path"));
        assertEquals(f.asset.getString("checksum"),candidate.getString("phoneSdlJavaBridge"));
        assertFalse(candidate.has("questSdlJavaBridge"));assertEquals(1,candidate.getJSONArray("repairSources").length());
        String once=candidate.toString();f.bind(candidate);assertEquals(once,candidate.toString());
    }
    @Test public void rejectsCorruptReplacementWithoutChangingReceipt()throws Exception {Fixture f=new Fixture();Files.write(f.newFile,"bad".getBytes());f.rejects();}
    @Test public void rejectsMissingOwnershipProof()throws Exception {Fixture f=new Fixture();f.receipt.put("repairSources",new JSONArray());f.rejects();}
    @Test public void rejectsWorldPathAsBridgeProof()throws Exception {Fixture f=new Fixture();f.receipt.getJSONArray("repairSources").getJSONObject(0).put("path","worlds/keep.dat");f.rejects();}
    @Test public void rejectsQuestAndLegacyGeneration()throws Exception {
        Fixture quest=new Fixture();quest.receipt.getJSONObject("profile").put("quest",true);quest.rejects();
        Fixture legacy=new Fixture();legacy.receipt.put("nativeGeneration","ANDROID_GLFW_LWJGL33");legacy.rejects();
    }
    @Test public void questEntryStillRejectsPhoneReceipt()throws Exception {
        Fixture f=new Fixture();String before=f.receipt.toString();
        try{QuestSdlJavaReceipt.rebind(f.receipt,f.asset,f.newFile.toFile(),f.root.toFile(),f.cache.toFile(),System.nanoTime()+TimeUnit.SECONDS.toNanos(15));fail();}catch(IOException expected){}
        assertEquals(before,f.receipt.toString());
    }
    @Test public void phoneCacheAliasIsReplacedByCanonicalVerifiedPath()throws Exception {
        Fixture f=new Fixture();Path alias=f.root.resolve("app-data-alias");Files.createSymbolicLink(alias,f.oldFile.getParent());
        f.receipt.getJSONArray("classpath").put(1,alias.resolve(f.oldFile.getFileName()).toString());
        f.bind(f.receipt);
        assertEquals(f.newFile.toFile().getCanonicalPath(),f.receipt.getJSONArray("classpath").getString(1));
        assertTrue(Files.exists(f.oldFile));
    }
    @Test public void duplicateAliasOrDifferentTargetCannotManufactureOwnership()throws Exception {
        Fixture duplicate=new Fixture();Path alias=duplicate.root.resolve("alias");Files.createSymbolicLink(alias,duplicate.oldFile.getParent());
        duplicate.receipt.getJSONArray("classpath").put(alias.resolve(duplicate.oldFile.getFileName()).toString());duplicate.rejects();
        Fixture wrong=new Fixture();Path outside=Files.createDirectories(wrong.root.resolve("other"));
        Files.write(outside.resolve(wrong.oldFile.getFileName()),Files.readAllBytes(wrong.oldFile));
        wrong.receipt.getJSONArray("classpath").put(1,outside.resolve(wrong.oldFile.getFileName()).toString());wrong.rejects();
    }
}
