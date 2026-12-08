package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.vr.SpudzwareVrRuntime;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Verify real bundled loading and preserve every previously confirmed Play tuple. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestRolloutPreservation4108Test {
    File root=new File(System.getProperty("spudzware.project.root"));
    byte[] asset(String name)throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open(name)){return in.readAllBytes();}}
    @Test public void sixPhysicalPinsAndTheirNormalPlayAdmissionRemainExact()throws Exception{
        JSONObject before;
        try(ZipFile apk=new ZipFile(new File(root,"Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk"))){
            assertArrayEquals(apk.getInputStream(apk.getEntry("assets/quest-confirmed-play.json")).readAllBytes(),asset("quest-confirmed-play.json"));
            before=new JSONObject(new String(apk.getInputStream(apk.getEntry("assets/quest-vr-profiles.json")).readAllBytes(),"UTF-8"));
        }
        QuestVersionManifest original=new QuestVersionManifest(before),current=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
        RuntimeManifest runtime=RuntimeManifest.load(RuntimeEnvironment.getApplication());JSONArray pins=new JSONObject(new String(asset("quest-confirmed-play.json"),"UTF-8")).getJSONArray("profiles");assertEquals(6,pins.length());
        for(int n=0;n<pins.length();n++){
            JSONObject pin=pins.getJSONObject(n);String game=pin.getString("minecraftVersion"),loader=pin.getString("loaderType");
            assertEquals(original.profile(game,loader).toString(),current.profile(game,loader).toString());assertTrue(QuestReleasePolicy.runtimeMatches(pin,runtime));
            JSONObject instance=NativeInstances.create("Preserved "+game,game,2048).put("loader",loader).put("loaderVersion",pin.getString("loaderVersion")).put("questStack",new JSONObject(pin.getJSONObject("recipe").toString())).put("vr",new JSONObject().put("enabled",true));
            assertTrue(game+" lost normal Play",QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),instance));
        }
    }
    @Test public void allPublishedRequestedPairsAreSelectableWithoutBorrowedPhysicalAcceptance()throws Exception{
        JSONObject inputs=RuntimeFiles.object(new File(root,"Reports/quest-legacy4108/LOADER_INPUTS.json"));JSONArray pairs=inputs.getJSONArray("pairs");QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());int found=0,unpublished=0;
        RuntimeManifest runtime=RuntimeManifest.load(RuntimeEnvironment.getApplication());new SpudzwareVrRuntime(RuntimeEnvironment.getApplication(),runtime,profiles);
        for(int n=0;n<pairs.length();n++){
            JSONObject item=pairs.getJSONObject(n);String game=item.getString("minecraftVersion"),loader=item.getString("loader");JSONObject profile=profiles.profile(game,loader);
            if(!item.getBoolean("published")){assertEquals("1.21.2",game);assertEquals("forge",loader);assertNull(profile);unpublished++;continue;}
            assertNotNull(game+"/"+loader,profile);assertEquals(item.getString("loaderVersion"),profile.getString("loaderVersion"));assertTrue(QuestVRCompatibilityResolver.selectable(profile));assertFalse(QuestVRCompatibilityResolver.verified(profile));assertFalse(QuestReleasePolicy.acceptedRecipe(RuntimeEnvironment.getApplication(),profile));found++;
            QuestRuntimeContract.validate(profile,runtime,RuntimeFiles.object(new File(root,"Reports/quest-legacy4108/MC_"+game+".json")));
            if(loader.equals("fabric")||loader.equals("quilt"))assertNotNull(QuestReviewedLoaderMetadata.reviewedSnapshot(profile));
        }
        assertEquals(39,found);assertEquals(1,unpublished);
    }
}
