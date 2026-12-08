package net.spudzware.nativecore;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class InstanceConfigurationTest {
    @Test public void allFiveLoadersChangeTheDraftWithoutReplacingTheInstanceOrItsUserMetadata()throws Exception{
        JSONObject original=NativeInstances.create("Keep my world","1.20.1",2048);
        original.getJSONArray("mods").put(new JSONObject().put("name","User mod").put("enabled",true));original.getJSONObject("vr").put("turn","Smooth");
        for(String loader:ContentPolicy.LOADERS){JSONObject next=InstanceConfiguration.draft(original,"1.21.1",loader,loader.equals("vanilla")?"":"TEST-ONLY",null,21);
            assertEquals(original.getString("id"),next.getString("id"));assertEquals(original.getString("name"),next.getString("name"));assertEquals(loader,next.getString("loader"));assertEquals("1.21.1",next.getString("minecraftVersion"));assertEquals(2048,next.getInt("ramMb"));assertEquals(1,next.getJSONArray("mods").length());assertTrue(next.getJSONArray("mods").getJSONObject(0).getBoolean("enabled"));assertEquals("Smooth",next.getJSONObject("vr").getString("turn"));assertFalse(next.getJSONObject("validationState").getBoolean("filesVerified"));}
        assertEquals("vanilla",original.getString("loader"));assertEquals("1.20.1",original.getString("minecraftVersion"));
    }
    @Test public void loaderVersionIsExplicitAndVanillaClearsAnOldModLoaderVersion()throws Exception{
        JSONObject original=NativeInstances.create("One","1.20.1",2048).put("loader","fabric").put("loaderVersion","OLD");
        JSONObject vanilla=InstanceConfiguration.draft(original,"1.20.1","vanilla","IGNORED",null,17);assertEquals("",vanilla.getString("loaderVersion"));
        assertThrows(Exception.class,()->InstanceConfiguration.draft(original,"1.20.1","fabric","",null,17));
        assertThrows(Exception.class,()->InstanceConfiguration.draft(original,"1.20.1","unknown","1",null,17));
    }
    @Test public void mismatchedOrPendingQuestRecipesCannotBeAppliedAsAnotherLoader()throws Exception{
        JSONObject original=NativeInstances.create("VR","1.21.1",2048);
        JSONObject profile=new JSONObject().put("minecraftVersion","1.21.1").put("loaderType","fabric").put("loaderVersion","TEST-ONLY").put("status","EXPERIMENTAL");
        assertThrows(Exception.class,()->InstanceConfiguration.draft(original,"1.21.1","quilt","TEST-ONLY",profile,21));
        profile.put("status","PENDING");assertThrows(Exception.class,()->InstanceConfiguration.draft(original,"1.21.1","fabric","TEST-ONLY",profile,21));
        assertEquals("vanilla",original.getString("loader"));
    }
}
