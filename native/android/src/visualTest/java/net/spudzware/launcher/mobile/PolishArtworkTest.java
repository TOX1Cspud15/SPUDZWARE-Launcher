package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.graphics.Bitmap;
import net.spudzware.nativecore.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

/** Real Android bitmap decoding and persistence under Robolectric, not a device claim. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28) @LooperMode(LooperMode.Mode.PAUSED)
public class PolishArtworkTest {
    private Activity activity; private NativeInstances instances; private JSONObject item;
    @Before public void setup() throws Exception {
        activity=Robolectric.buildActivity(Activity.class).setup().get();instances=new NativeInstances(activity);
        item=NativeInstances.create("Existing world","1.20.1",1536);instances.add(item);
    }
    @After public void finish(){activity.finish();}
    @Test public void allBundledCoversDecodeAndSelectionSurvivesRestart() throws Exception {
        String id=item.getString("id"),before=instances.get(id).toString();
        File world=new File(instances.directory(id),"game/saves/world.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),new byte[]{1,2,3});
        for(String choice:BuiltinArtwork.IDS){
            InstanceArtwork.mode(instances,id,"builtin:"+choice);NativeInstances reopened=new NativeInstances(activity);
            assertEquals("builtin:"+choice,InstanceArtwork.selectedMode(reopened,item));
            Bitmap cover=InstanceArtwork.profile(activity,reopened,item);
            assertNotNull(cover);assertEquals(768,cover.getWidth());assertEquals(432,cover.getHeight());
            assertFalse(InstanceArtwork.needsPack(reopened,item));
        }
        assertEquals(before,instances.get(id).toString());assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(world.toPath()));
    }
    @Test public void invalidSelectionDoesNotReplaceChoiceAndCorruptCustomImageFallsBack() throws Exception {
        String id=item.getString("id");InstanceArtwork.mode(instances,id,"builtin:frost");
        try{InstanceArtwork.mode(instances,id,"builtin:../../outside");fail();}catch(java.io.IOException expected){}
        assertEquals("builtin:frost",InstanceArtwork.selectedMode(instances,item));
        File folder=new File(instances.directory(id),"artwork");folder.mkdirs();String name=new String(new char[64]).replace('\0','a')+".png";
        Files.write(new File(folder,name).toPath(),new byte[]{1,2,3});
        Files.write(new File(folder,"images.json").toPath(),new JSONObject().put("mode","custom").put("custom",name).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNotNull(InstanceArtwork.profile(activity,instances,item));assertEquals("custom",InstanceArtwork.selectedMode(instances,item));
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(new File(folder,name).toPath()));
        InstanceArtwork.mode(instances,id,"default");assertNotNull(InstanceArtwork.profile(activity,instances,item));
    }
}
