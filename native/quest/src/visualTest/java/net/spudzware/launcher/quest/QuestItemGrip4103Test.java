package net.spudzware.launcher.quest;
import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.runtime.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.Files;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestItemGrip4103Test {
    NativeInstances instances; JSONObject selected; File config;
    @Before public void setup()throws Exception {
        instances=new NativeInstances(Files.createTempDirectory("quest-grip4103").toFile());
        selected=NativeInstances.create("Grip", "26.3",2048);selected.getJSONObject("vr").put("enabled",true);
        instances.add(selected);config=new File(instances.gameDirectory(selected.getString("id")),"config/vivecraft-client-config.json");
    }
    @Test public void uprightChangesOnlySupportedItemPoseOption()throws Exception {
        JSONObject old=new JSONObject().put("thirdPersonItems","false").put("thirdPersonItemsCustom","false").put("seated",false).put("worldScale","1.5").put("stereoProviderPluginID","OPENXR");
        JSONObject merged=QuestItemGrip.merge(old,QuestItemGrip.UPRIGHT);
        assertEquals("true",merged.getString("thirdPersonItems"));assertEquals("false",old.getString("thirdPersonItems"));
        merged.put("thirdPersonItems","false");assertEquals(old.toString(),merged.toString());
    }
    @Test public void initialMigrationKeepsWorldModsTrackingAndIdentity()throws Exception {
        File world=new File(instances.gameDirectory(selected.getString("id")),"saves/Keep/level.dat");RuntimeFiles.write(world,new JSONObject().put("keep",true));
        String identity=SpudzwareMinecraftRuntime.selectionFingerprint(selected);
        QuestItemGrip.applyDefault(instances,selected);
        assertEquals("false",RuntimeFiles.object(config).getString("thirdPersonItems"));assertTrue(world.isFile());
        assertEquals(identity,SpudzwareMinecraftRuntime.selectionFingerprint(instances.get(selected.getString("id"))));assertTrue(selected.getJSONObject("vr").getBoolean("enabled"));
    }
    @Test public void nextLaunchDoesNotOverwriteInGameChoice()throws Exception {
        QuestItemGrip.applyDefault(instances,selected);
        JSONObject user=RuntimeFiles.object(config).put("thirdPersonItems","true").put("custom","saved");RuntimeFiles.write(config,user);
        QuestItemGrip.applyDefault(instances,instances.get(selected.getString("id")));
        assertEquals(user.toString(),RuntimeFiles.object(config).toString());
    }
    @Test public void migratesThePriorLauncherPose()throws Exception {
        selected.getJSONObject("vr").put("itemGrip","UPRIGHT").put("itemGripApplied","UPRIGHT");
        instances.replace(selected.getString("id"),selected);
        RuntimeFiles.write(config,new JSONObject().put("thirdPersonItems","true").put("reverseHands","true"));
        QuestItemGrip.applyDefault(instances,selected);
        assertEquals("false",RuntimeFiles.object(config).getString("thirdPersonItems"));
        assertEquals("true",RuntimeFiles.object(config).getString("reverseHands"));
    }
    @Test public void explicitOriginalAndUprightAreReversible()throws Exception {
        QuestItemGrip.save(instances,selected,QuestItemGrip.ORIGINAL);assertEquals("false",RuntimeFiles.object(config).getString("thirdPersonItems"));
        QuestItemGrip.save(instances,selected,QuestItemGrip.UPRIGHT);assertEquals("true",RuntimeFiles.object(config).getString("thirdPersonItems"));assertFalse(QuestItemGrip.pending(instances.get(selected.getString("id"))));
    }
    @Test public void runningRuntimeCannotHaveItsOptionsEdited()throws Exception {
        try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(selected.getString("id")))) {
            try{QuestItemGrip.save(instances,selected,QuestItemGrip.UPRIGHT);fail("Expected active runtime guard");}catch(IOException expected){assertTrue(expected.getMessage().contains("in use"));}
        }
        assertFalse(config.exists());assertTrue(QuestItemGrip.pending(selected));
    }
    @Test public void invalidStyleIsRejectedWithoutTouchingOptions()throws Exception {
        try{QuestItemGrip.save(instances,selected,"INVALID");fail("Expected unknown grip guard");}catch(IOException expected){assertTrue(expected.getMessage().contains("Unknown"));}
        assertFalse(config.exists());assertTrue(QuestItemGrip.pending(selected));
    }
}
