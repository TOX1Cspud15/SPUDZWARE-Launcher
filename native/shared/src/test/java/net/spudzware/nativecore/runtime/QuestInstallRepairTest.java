package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Managed repair and packaged-library refusal are file checks, with no execution claims. */
public final class QuestInstallRepairTest {
    private static long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(20);}
    private static byte[] elf(){byte[] b=new byte[64];b[0]=127;b[1]='E';b[2]='L';b[3]='F';b[4]=2;b[5]=1;b[18]=(byte)183;return b;}
    private static void write(File file,byte[] bytes)throws Exception{file.getParentFile().mkdirs();Files.write(file.toPath(),bytes);}
    private static JSONObject stamp(File root,File file)throws Exception{return new JSONObject().put("path",root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar,'/')).put("size",file.length()).put("sha256",RuntimeFiles.sha256(file,deadline()));}
    @Test public void apkOwnedRendererAndOpenxrDamageRequiresLauncherReinstallation()throws Exception {
        File apk=Files.createTempDirectory("quest-apk-native-fixture").toFile();
        for(String name:Arrays.asList("libmobileglues.so","libopenxr_loader.so","libspudzware_openxr.so"))write(new File(apk,name),elf());
        JSONObject nativeRow=new JSONObject().put("filename","libmobileglues.so").put("checksum",RuntimeFiles.sha256(new File(apk,"libmobileglues.so"),deadline()));
        RuntimeManifest manifest=new RuntimeManifest(new JSONObject().put("schemaVersion",1).put("verifiedProfiles",new JSONArray()).put("javaRuntimes",new JSONArray()).put("nativeLibraries",new JSONObject().put("arm64-v8a",new JSONArray().put(nativeRow))));
        NativeRuntimeResolver.verify(manifest,"arm64-v8a",apk,true,deadline());
        for(String name:Arrays.asList("libmobileglues.so","libopenxr_loader.so","libspudzware_openxr.so"))for(boolean missing:new boolean[]{false,true}){
            File file=new File(apk,name);if(missing)Files.delete(file.toPath());else write(file,new byte[]{1,2,3});
            IOException damaged=assertThrows(IOException.class,()->NativeRuntimeResolver.verify(manifest,"arm64-v8a",apk,true,deadline()));
            assertTrue(damaged.getMessage().contains(name));assertTrue(damaged.getMessage().contains("reinstall the launcher APK"));assertTrue(damaged.getMessage().contains("instance REPAIR cannot replace packaged libraries"));
            if(missing)assertFalse(file.exists());else assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(file.toPath()));write(file,elf());
        }
    }
    @Test public void nonFmlLoaderMetadataHasAnInlineImmutableRepairSource()throws Exception {
        File root=Files.createTempDirectory("quest-loader-repair").toFile(),cache=new File(root,"cache"),instance=new File(root,"instance"),stage=new File(instance,"runtime4010/generations/fixture");stage.mkdirs();
        JSONObject launch=new JSONObject().put("mainClass","net.fabricmc.loader.impl.launch.knot.KnotClient").put("libraries",new JSONArray());
        try(RuntimeFiles files=new RuntimeFiles(new File(cache,"artifacts"),null)){
            JSONArray rows=new JSONArray();LoaderMetadata metadata=new LoaderMetadata(files,new File(cache,"metadata"),deadline());
            LoaderInstaller.install(new ResolvedLoader("fabric","0.19.5",launch,null,null),new JSONObject().put("loaderChecksums",new JSONObject()),stage,new File(stage,"client.jar"),new File(cache,"java"),metadata,new JSONArray(),f->rows.put(stamp(root,f)),(job,home,m)->fail("Fabric must not run FML processors"),"arm64-v8a",null);
            File record=new File(stage,"loader.json");byte[] original=Files.readAllBytes(record.toPath());JSONObject receipt=new JSONObject().put("files",rows).put("repairSources",files.repairSources(root));
            assertEquals("INLINE_BYTES",receipt.getJSONArray("repairSources").getJSONObject(0).getJSONObject("artifact").getString("repairType"));
            for(boolean missing:new boolean[]{false,true}){
                if(missing)Files.delete(record.toPath());else write(record,new byte[]{1,2,3});
                JSONArray repairs=VrRepairPlanner.missing(receipt,root,cache,instance,deadline());assertEquals(1,repairs.length());
                VrRepairPlanner.restore(repairs.getJSONObject(0).getJSONObject("artifact"),record,files,cache,deadline());assertArrayEquals(original,Files.readAllBytes(record.toPath()));
            }
        }
    }
    @Test public void forgedReceiptCannotTakeOwnershipOfUserDirectoriesOrArbitraryMods()throws Exception {
        File root=Files.createTempDirectory("quest-protected-repair").toFile(),cache=new File(root,"cache"),instance=new File(root,"instance");
        for(String path:Arrays.asList("game/saves/world/level.dat","game/screenshots/shot.png","game/resourcepacks/user.zip","game/config/user.toml","game/options.txt","game/mods/user.jar")){
            File user=new File(instance,path);write(user,"original user content".getBytes("UTF-8"));JSONObject row=stamp(root,user);write(user,"edited user content".getBytes("UTF-8"));
            JSONObject receipt=new JSONObject().put("files",new JSONArray().put(row)).put("repairSources",new JSONArray().put(new JSONObject().put("path",row.getString("path")).put("artifact",new JSONObject().put("repairType","INLINE_BYTES").put("bytes",""))));
            VrRuntimeFailure protectedFile=assertThrows(VrRuntimeFailure.class,()->VrRepairPlanner.missing(receipt,root,cache,instance,deadline()));assertTrue(protectedFile.getMessage().contains("User file preserved"));assertEquals("edited user content",new String(Files.readAllBytes(user.toPath()),java.nio.charset.StandardCharsets.UTF_8));
        }
    }
}
