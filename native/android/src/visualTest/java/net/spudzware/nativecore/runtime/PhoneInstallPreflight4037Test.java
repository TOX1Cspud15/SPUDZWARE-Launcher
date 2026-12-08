package net.spudzware.nativecore.runtime;

import android.content.Context;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.spudzware.nativecore.NativeInstances;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Production preflight with recorded public metadata; no account, native JVM or game launch. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class PhoneInstallPreflight4037Test {
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private JSONObject object(String path)throws Exception{return RuntimeFiles.object(new File(root(),path));}
    private final class OfflineRuntime extends SpudzwareMinecraftRuntime {
        final JSONObject inputs;final Map<String,File> official=new HashMap<>();
        OfflineRuntime(Context c,NativeInstances instances)throws Exception {
            super(c,instances,false,new RuntimeDevice("arm64-v8a",35,0x30002,8192),RuntimeManifest.load(c),new File(c.getCacheDir(),"native-fixture"));
            inputs=object("Reports/mobile-runtime4037/INSTALL_INPUTS.json");
            JSONArray rows=new JSONArray(new String(Files.readAllBytes(new File(root(),"Reports/mobile-versions4036/OFFICIAL_VERSIONS.json").toPath()),java.nio.charset.StandardCharsets.UTF_8));
            for(int n=0;n<rows.length();n++){JSONObject row=rows.getJSONObject(n);if(row.getString("minecraft").startsWith("26."))official.put(row.getString("metadataSha1"),new File(root(),"Reports/mobile-versions4036/"+row.getString("minecraft")+"-version.json"));}
        }
        @Override protected RuntimeFiles downloader(RuntimeFiles.Progress p) {
            return new RuntimeFiles(new File(cache,"artifacts"),p,path->context.getAssets().open(path)) {
                @Override public File fetch(JSONObject artifact,long deadline)throws Exception {
                    File source=official.get(artifact.optString("checksum"));
                    if(source==null)throw new IOException("Unexpected offline preflight artifact");
                    assertEquals(artifact.getString("checksum"),RuntimeFiles.hash(source,artifact.getString("checksum"),deadline));return source;
                }
                @Override public byte[] read(String url,int max,long deadline)throws Exception {
                    JSONObject input=inputs.optJSONObject(url);if(input==null)throw new IOException("Unexpected offline preflight URL: "+url);
                    File source=new File(root(),input.getString("file"));assertEquals(input.getString("sha256"),RuntimeFiles.sha256(source,deadline));
                    byte[] bytes=Files.readAllBytes(source.toPath());assertTrue(bytes.length<=max);return bytes;
                }
            };
        }
    }
    @Test public void allFivePhoneVersionsPassRealPreflightWithBothFabricSelections()throws Exception {
        Context c=RuntimeEnvironment.getApplication();NativeInstances model=new NativeInstances(c);
        JSONArray rows=new JSONArray(new String(Files.readAllBytes(new File(root(),"Reports/mobile-versions4036/OFFICIAL_VERSIONS.json").toPath()),java.nio.charset.StandardCharsets.UTF_8));int checked=0;
        try(OfflineRuntime runtime=new OfflineRuntime(c,model)) {
            for(int n=0;n<rows.length();n++){JSONObject row=rows.getJSONObject(n);String game=row.getString("minecraft");if(!game.startsWith("26."))continue;
                for(String loader:new String[]{"0.19.5","0.20.1"}) {
                    JSONObject instance=NativeInstances.create("Preflight "+game,game,1536).put("loader","fabric").put("loaderVersion",loader);model.add(instance);
                    JSONObject entry=new JSONObject().put("id",game).put("url",row.getString("url")).put("sha1",row.getString("metadataSha1"));
                    JSONObject space=runtime.preflight(instance,entry,null);assertTrue(game,space.getLong("requiredBytesUpperBound")>0);
                    JSONObject profile=RuntimeFiles.object(new File(model.directory(instance.getString("id")),"runtime4010/available/profile.json"));
                    assertTrue(game+" / "+loader+": "+profile.optJSONArray("missingComponents"),profile.getBoolean("complete"));assertEquals(loader,profile.getString("loaderVersion"));assertFalse(profile.getBoolean("gameStartupVerified"));checked++;
                }
            }
        }
        assertEquals(10,checked);
    }
}
