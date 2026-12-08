package net.spudzware.nativecore.runtime;
import org.json.*;
import org.junit.Test;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
public class PhoneVersionReceipt4036Test {
    private static class Fixture {
        final Path root=Files.createTempDirectory("phone-version4036"),cache=Files.createDirectories(root.resolve("minecraft-runtime-cache")),jars=Files.createDirectories(cache.resolve("java-assets"));
        final byte[] before="working default phone bridge".getBytes(),after="version-scoped phone bridge".getBytes();
        final String oldPin=hash(before),newPin=hash(after);final Path old=jars.resolve(oldPin+".jar"),replacement=jars.resolve(newPin+".jar");final JSONObject receipt,asset;
        Fixture()throws Exception {
            Files.write(old,before);Files.write(replacement,after);String relative="minecraft-runtime-cache/java-assets/"+old.getFileName();
            JSONObject original=new JSONObject().put("asset",QuestSdlJavaReceipt.ASSET).put("checksum",oldPin).put("size",before.length).put("repairType","BUNDLED_ASSET");
            receipt=new JSONObject().put("minecraftVersion","26.1").put("profile",new JSONObject().put("quest",false).put("windowSystem","GLFW")).put("nativeGeneration","ANDROID_LWJGL34")
                .put("classpath",new JSONArray().put(old.toFile().getCanonicalPath()).put("keep-game.jar"))
                .put("repairSources",new JSONArray().put(new JSONObject().put("path",relative).put("artifact",original)))
                .put("files",new JSONArray().put(new JSONObject().put("path",relative).put("sha256",oldPin).put("size",before.length)).put(new JSONObject().put("path","game/saves/keep/level.dat").put("sha256","untouched").put("size",9)));
            asset=new JSONObject().put("asset","runtime/lwjgl34/compat/phone-26.1-input.jar").put("replacesAsset",QuestSdlJavaReceipt.ASSET).put("minecraftVersion","26.1").put("windowSystem","GLFW").put("checksum",newPin).put("size",after.length);
        }
        void bind()throws Exception {QuestSdlJavaReceipt.rebindPhone(receipt,asset,replacement.toFile(),root.toFile(),cache.toFile(),System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
    }
    static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    @Test public void existingInstalledVersionCanRefreshOnlyItsOwnedBridgeWithoutRepairOrWorldChanges()throws Exception {
        Fixture f=new Fixture();f.bind();assertEquals(f.replacement.toFile().getCanonicalPath(),f.receipt.getJSONArray("classpath").getString(0));assertEquals("keep-game.jar",f.receipt.getJSONArray("classpath").getString(1));assertTrue(Files.exists(f.old));assertEquals("untouched",f.receipt.getJSONArray("files").getJSONObject(0).getString("sha256"));String once=f.receipt.toString();f.bind();assertEquals(once,f.receipt.toString());
    }
    @Test public void wrongMinecraftOrWindowCannotBorrowAVersionBridge()throws Exception {
        for(String key:new String[]{"minecraftVersion","windowSystem"}){Fixture f=new Fixture();f.asset.put(key,"different");String before=f.receipt.toString();assertThrows(IOException.class,f::bind);assertEquals(before,f.receipt.toString());}
    }
    @Test public void questAndUnownedOrCorruptBridgeReplacementsRemainRejected()throws Exception {
        Fixture quest=new Fixture();quest.receipt.getJSONObject("profile").put("quest",true);assertThrows(IOException.class,quest::bind);
        Fixture missing=new Fixture();missing.receipt.put("repairSources",new JSONArray());assertThrows(IOException.class,missing::bind);
        Fixture bad=new Fixture();Files.write(bad.replacement,"bad".getBytes());assertThrows(IOException.class,bad::bind);
        Fixture alien=new Fixture();alien.asset.put("asset","runtime/lwjgl34/compat/quest-26.1.jar");assertThrows(IOException.class,alien::bind);
    }
    @Test public void duplicateOwnedProofOrAnOldBridgeFromAnotherVersionCannotBeRebound()throws Exception {
        Fixture duplicate=new Fixture();JSONArray proofs=duplicate.receipt.getJSONArray("repairSources");proofs.put(new JSONObject(proofs.getJSONObject(0).toString()));assertThrows(IOException.class,duplicate::bind);
        Fixture mixed=new Fixture();JSONObject old=mixed.receipt.getJSONArray("repairSources").getJSONObject(0).getJSONObject("artifact");old.put("asset","runtime/lwjgl34/compat/phone-26.2-input.jar").put("replacesAsset",QuestSdlJavaReceipt.ASSET).put("minecraftVersion","26.2").put("windowSystem","GLFW");assertThrows(IOException.class,mixed::bind);
    }
}
