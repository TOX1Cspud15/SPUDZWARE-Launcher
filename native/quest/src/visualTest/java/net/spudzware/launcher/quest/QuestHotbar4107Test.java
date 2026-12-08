package net.spudzware.launcher.quest;
import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.runtime.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.Files;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestHotbar4107Test {
    @Test public void headHudChangesOnlyTheSupportedHudAnchor()throws Exception {
        JSONObject original=new JSONObject().put("vrHudLockMode","WRIST").put("hudDistance","1.25").put("reverseHands","true").put("thirdPersonItems","true");
        JSONObject clear=QuestHotbarLayout.merge(original,QuestHotbarLayout.CLEAR);assertEquals("HEAD",clear.getString("vrHudLockMode"));clear.put("vrHudLockMode","WRIST");assertEquals(original.toString(),clear.toString());
    }
    @Test public void oneTimeMigrationPreservesLaterInGameCustomizationAndCanBeReversed()throws Exception {
        NativeInstances store=new NativeInstances(Files.createTempDirectory("hotbar4107").toFile());JSONObject i=NativeInstances.create("Hotbar","26.3",2048);store.add(i);
        File config=new File(store.gameDirectory(i.getString("id")),"config/vivecraft-client-config.json");QuestHotbarLayout.applyDefault(store,i);assertEquals("WRIST",RuntimeFiles.object(config).getString("vrHudLockMode"));
        JSONObject user=RuntimeFiles.object(config).put("vrHudLockMode","HEAD");RuntimeFiles.write(config,user);QuestHotbarLayout.applyDefault(store,store.get(i.getString("id")));assertEquals("HEAD",RuntimeFiles.object(config).getString("vrHudLockMode"));
        QuestHotbarLayout.save(store,i,QuestHotbarLayout.WRIST);assertEquals("WRIST",RuntimeFiles.object(config).getString("vrHudLockMode"));
    }
    @Test public void upgradesOldLauncherDefaultButPreservesInGameOverride()throws Exception {
        for(String original:new String[]{"HEAD","HAND"}) {
            NativeInstances store=new NativeInstances(Files.createTempDirectory("hotbar4117").toFile());
            JSONObject i=NativeInstances.create("Hotbar","1.21.9",2048);
            i.getJSONObject("vr").put("hotbarLayout","HEAD").put("hotbarLayoutApplied","HEAD");
            store.add(i);
            File config=new File(store.gameDirectory(i.getString("id")),"config/vivecraft-client-config.json");
            RuntimeFiles.write(config,new JSONObject().put("vrHudLockMode",original));
            QuestHotbarLayout.applyDefault(store,i);
            assertEquals(original.equals("HEAD")?"WRIST":"HAND",RuntimeFiles.object(config).getString("vrHudLockMode"));
        }
    }
    @Test public void runningGameAndUnknownLayoutCannotHaveSettingsRewritten()throws Exception {
        NativeInstances store=new NativeInstances(Files.createTempDirectory("hotbar-guard4107").toFile());JSONObject i=NativeInstances.create("Hotbar","26.3",2048);store.add(i);
        try(RuntimeLease lease=RuntimeLease.acquire(store.directory(i.getString("id")))){assertThrows(IOException.class,()->QuestHotbarLayout.save(store,i,QuestHotbarLayout.CLEAR));}
        assertThrows(IOException.class,()->QuestHotbarLayout.save(store,i,"unknown"));assertFalse(new File(store.gameDirectory(i.getString("id")),"config/vivecraft-client-config.json").exists());
    }
}
