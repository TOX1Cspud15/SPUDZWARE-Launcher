package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.runtime.vr.QuestControllerBindings;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.lang.reflect.Constructor;
import java.util.*;
import static org.junit.Assert.*;

/** Real launch-plan/placeholder and controller JSON contracts. No JNI or headset execution. */
public final class MinecraftLaunchArgumentsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    @Test public void ordinaryArgumentsExpandRepeatedAndAdjacentParameters() throws Exception {
        Map<String,String> values=new HashMap<>();values.put("name","Quest");values.put("version","26.3");
        assertEquals("QuestQuest (26.3)",MinecraftMetadata.expand("${name}${name} (${version})",values));
        assertEquals("--username",MinecraftMetadata.expand("--username",Collections.emptyMap()));
    }
    @Test public void replacementPathsAndRegexCharactersStayLiteralAndAreNotRescanned() throws Exception {
        for(String value:Arrays.asList("/data/user/0/net.spudzware.launcher.quest/files/game (VR) {a}/$1\\mods", "{} [] () .*+?^$|\\", "${unexpanded}", " left\t right "))
            assertEquals(value,MinecraftMetadata.expand("${value}",Collections.singletonMap("value",value)));
    }
    @Test public void literalBracesParenthesesWhitespaceAndJsonArePreserved() throws Exception {
        String literal=" { \"binding (left)\" : [\"/user/hand/left\", \".*+?^$|\\\\\"] }\t ";
        assertEquals(literal,MinecraftMetadata.expand(literal,Collections.emptyMap()));
        assertEquals("{(VR) value}",MinecraftMetadata.expand("{(VR) ${key}}",Collections.singletonMap("key","value")));
    }
    @Test public void emptyArgumentAndPresentEmptyOptionalValuesAreValid() throws Exception {
        assertEquals("",MinecraftMetadata.expand("",Collections.emptyMap()));
        assertEquals("",MinecraftMetadata.expand("${clientid}",Collections.singletonMap("clientid","")));
    }
    @Test public void missingOptionalOrRequiredValueFailsWithItsParameterName() {
        for(String key:Arrays.asList("auth_player_name","auth_xuid","future_parameter")) {
            IOException error=assertThrows(IOException.class,()->MinecraftMetadata.expand("${"+key+"}",Collections.emptyMap()));
            assertTrue(error.getMessage(),error.getMessage().contains(key));
        }
    }
    @Test public void malformedAndUnclosedPlaceholdersProduceControlledOffsetErrors() {
        for(String input:Arrays.asList("${}","prefix ${", "${name", "${outer${inner}}")) {
            IOException error=assertThrows(IOException.class,()->MinecraftMetadata.expand(input,Collections.emptyMap()));
            assertTrue(error.getMessage(),error.getMessage().contains("offset"));
        }
        assertThrows(IOException.class,()->MinecraftMetadata.expand(null,Collections.emptyMap()));
        assertThrows(IOException.class,()->MinecraftMetadata.expand("value",null));
    }
    @Test public void invalidControlsCannotEnterArgumentsThroughInputOrReplacement() {
        for(String value:Arrays.asList("bad\0argument","bad\nargument","bad\rargument")) {
            assertThrows(IOException.class,()->MinecraftMetadata.expand(value,Collections.emptyMap()));
            assertThrows(IOException.class,()->MinecraftMetadata.expand("${key}",Collections.singletonMap("key",value)));
        }
    }
    @Test public void lengthLimitsApplyToBothRawAndExpandedArguments() throws Exception {
        assertEquals(65536,MinecraftMetadata.expand("x".repeat(65536),Collections.emptyMap()).length());
        assertThrows(IOException.class,()->MinecraftMetadata.expand("x".repeat(65537),Collections.emptyMap()));
        assertThrows(IOException.class,()->MinecraftMetadata.expand("${v}${v}",Collections.singletonMap("v","x".repeat(40000))));
        assertThrows(IOException.class,()->MinecraftMetadata.expand("${v}"+"x".repeat(65530),Collections.singletonMap("v","1234567")));
    }
    private static JSONObject bindings() throws Exception {
        return new JSONObject("{\"provider\":\"Vivecraft XRBindings\",\"interactionProfile\":\"/interaction_profiles/oculus/touch_controller\",\"paths\":[\"/user/hand/left\",\"/user/hand/right\"]}");
    }
    @Test public void openXrQuestBindingsUseStructuredJsonWithLiteralSpecialValues() throws Exception {
        JSONObject normal=bindings();assertTrue(QuestControllerBindings.complete(normal));
        normal.put("optionalLabel","Quest Touch (left) {right} [] .*+?^$|\\").put("optionalValue","");
        assertTrue(QuestControllerBindings.complete(new JSONObject(normal.toString())));
        assertTrue(QuestControllerBindings.complete(new JSONObject(" \n"+normal.toString()+"\t ")));
    }
    @Test public void malformedOrMissingControllerBindingsFailClosed() throws Exception {
        assertFalse(QuestControllerBindings.complete(null));assertFalse(QuestControllerBindings.complete(new JSONObject()));
        assertFalse(QuestControllerBindings.complete(bindings().put("paths",new JSONArray().put("/user/hand/left"))));
        assertFalse(QuestControllerBindings.complete(bindings().put("interactionProfile","/interaction_profiles/oculus/touch_controller(.*)")));
        assertThrows(JSONException.class,()->new JSONObject("{\"paths\":["));
    }
    private static MinecraftSession session() throws Exception {
        // Fake in-memory test session; production ownership/authentication stays unchanged.
        Constructor<MinecraftSession> constructor=MinecraftSession.class.getDeclaredConstructor(JSONObject.class);constructor.setAccessible(true);
        return constructor.newInstance(new JSONObject().put("username","QuestTester").put("uuid","0".repeat(32)).put("minecraft","fixture-token$1\\").put("expiresAt",System.currentTimeMillis()+60000));
    }
    @Test public void productionQuestLaunchPlanExpandsAllVersionAndLoaderFamilies() throws Exception {
        NativeInstances instances=new NativeInstances(temp.getRoot());MinecraftSession session=session();
        for(String version:Arrays.asList("26.3","1.21.8","1.20.1","1.19.2","27.1"))for(String loader:Arrays.asList("vanilla","fabric","quilt","forge","neoforge")) {
            JSONObject instance=NativeInstances.create("VR (test) {all}",version,2048).put("loader",loader).put("loaderVersion",loader.equals("vanilla")?"":"fixture");
            File dir=instances.directory(instance.getString("id")),metadata=new File(dir,"version.json"),natives=new File(dir,"natives (ARM64) {OpenXR}");
            RuntimeFiles.write(metadata,new JSONObject().put("arguments",new JSONObject().put("game",new JSONArray().put("--username").put("${auth_player_name}").put("--version").put("${version_name}").put("--gameDir").put("${game_directory}").put("--accessToken").put("${auth_access_token}").put("--clientId").put("${clientid}"))));
            JSONObject vr=new JSONObject().put("minecraftVersion",version).put("loaderType",loader).put("loaderVersion",instance.getString("loaderVersion")).put("complete",true).put("standalone",true).put("desktopVrRequired",false).put("runtimeConfig",new File(dir,"runtime.json").getAbsolutePath()).put("controllerConfig",new File(dir,"controllers (Touch).json").getAbsolutePath());
            JSONObject receipt=new JSONObject().put("javaHome",new File(dir,"java").getAbsolutePath()).put("metadataPath",metadata.getAbsolutePath()).put("profile",new JSONObject().put("quest",true).put("abi","arm64-v8a").put("javaMajor",21)).put("classpath",new JSONArray().put(new File(dir,"client.jar").getAbsolutePath())).put("mainClass","net.minecraft.client.main.Main").put("assetRoot",new File(dir,"assets").getAbsolutePath()).put("assetIndex","test").put("questVrRuntime",vr);
            if(!loader.equals("vanilla"))receipt.put("loaderMetadata",new JSONObject().put("arguments",new JSONObject().put("jvm",new JSONArray().put("-Dloader.fixture=${version_name}")).put("game",new JSONArray().put("--loaderVersion").put("${version_name}"))));
            List<String> args=Arrays.asList(new RuntimeLaunchPlan(instance,receipt,instances,natives,session,1440,1600).arguments);
            assertEquals(version,args.get(args.indexOf("--version")+1));assertEquals(session.accessToken,args.get(args.indexOf("--accessToken")+1));
            assertEquals(instances.gameDirectory(instance.getString("id")).getAbsolutePath(),args.get(args.indexOf("--gameDir")+1));
            assertEquals("",args.get(args.indexOf("--clientId")+1));
            assertTrue(args.contains("-Dorg.lwjgl.openxr.libname="+natives.getAbsolutePath()+"/libspudzware_openxr.so"));
            assertTrue(args.contains("-Dspudzware.vr.controllers="+vr.getString("controllerConfig")));
            if(!loader.equals("vanilla"))assertTrue(args.contains("-Dloader.fixture="+version));
        }
    }
    @Test public void malformedLaunchMetadataFailsBeforeNativeStartup() throws Exception {
        JSONObject meta=new JSONObject().put("arguments",new JSONObject().put("game",new JSONArray().put("${missing")));
        IOException error=assertThrows(IOException.class,()->{
            for(String arg:MinecraftMetadata.arguments(meta,"game","arm64-v8a"))MinecraftMetadata.expand(arg,Collections.emptyMap());
        });assertTrue(error.getMessage().contains("Unclosed Minecraft launch parameter"));
    }
}
