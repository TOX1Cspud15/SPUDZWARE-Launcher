package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

/** Reproduce the real Fabric rejection with real JARs; no Minecraft/JNI/VR execution. */
public class QuestClasspath4109Test {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    File root=new File(System.getProperty("spudzware.project.root"));
    JSONObject object(String path)throws Exception{return new JSONObject(new String(Files.readAllBytes(new File(root,path).toPath()),"UTF-8"));}
    JSONObject inputs()throws Exception{return object("Reports/quest-classpath4109/FIXTURE_INPUTS.json").getJSONObject("witnesses");}
    File fixtureFile(String path){String normalized=path.replace('\\','/');String previous="C:/SPUDZWARE/New/";return normalized.startsWith(previous)?new File(root,normalized.substring(previous.length())):new File(path);}
    File artifact(String name)throws Exception{return fixtureFile(inputs().getJSONObject(name).getString("path"));}
    static String identity(String name){String[] p=name.split(":");return p[0]+":"+p[1]+(p.length>3?":"+p[3]:"");}
    static boolean usable(JSONObject row)throws Exception{return MinecraftMetadata.allowed(row,"arm64-v8a")&&!MinecraftMetadata.replacement(row.getString("name"))&&!MinecraftMetadata.desktopNative(row.getString("name"));}
    JSONArray classpath(JSONObject mc,JSONObject loader,File cache)throws Exception {
        JSONArray result=new JSONArray().put(new File(temp.getRoot(),"preserved-mobile-bridge.jar").getAbsolutePath());
        JSONArray base=mc.getJSONArray("libraries");for(int i=0;i<base.length();i++){JSONObject row=base.getJSONObject(i);if(!usable(row))continue;JSONObject a=row.getJSONObject("downloads").getJSONObject("artifact");result.put(new File(cache,"artifacts/"+a.getString("sha1")).getCanonicalPath());}
        JSONArray selected=loader.getJSONArray("libraries");for(int i=0;i<selected.length();i++){JSONObject row=selected.getJSONObject(i);if(usable(row))result.put(new File(loader.getString("spudzwareLibraryRoot"),LoaderLibraries.path(row.getString("name"))).getCanonicalPath());}
        return result.put(new File(temp.getRoot(),"game-client.jar").getAbsolutePath());
    }
    @Test public void realFabricLoaderRejectsOriginalTwoAsmJarsAndAcceptsMergedClasspath()throws Exception {
        File old=artifact("asmOld"),selected=artifact("asmSelected"),fabric=artifact("fabricLoader");
        try(URLClassLoader duplicate=new URLClassLoader(new URL[]{fabric.toURI().toURL(),old.toURI().toURL(),selected.toURI().toURL()},null)){
            InvocationTargetException error=assertThrows(InvocationTargetException.class,()->Class.forName("net.fabricmc.loader.impl.util.LoaderUtil",true,duplicate).getMethod("verifyClasspath").invoke(null));
            assertTrue(error.getCause().toString(),error.getCause().toString().contains("duplicate ASM classes found on classpath"));
        }
        JSONObject receipt=object("Reports/quest-classpath4109/FAILING_RECEIPT.json"),mc=object("Reports/quest-classpath4109/FAILING_METADATA.json"),loader=receipt.getJSONObject("loaderMetadata");
        File cache=new File(temp.getRoot(),"minecraft-runtime-cache"),libraries=new File(temp.getRoot(),"generation/libraries");loader.put("spudzwareLibraryRoot",libraries.getAbsolutePath());
        JSONArray original=classpath(mc,loader,cache);List<String> merged=QuestLoaderClasspath.resolve(original,mc,loader,cache,"arm64-v8a");
        String oldPath=new File(cache,"artifacts/aa205cf0a06dbd8e04ece91c0b37c3f5d567546a").getCanonicalPath();String selectedPath=new File(libraries,"org/ow2/asm/asm/9.10.1/asm-9.10.1.jar").getCanonicalPath();
        assertTrue(original.toString().contains(oldPath.replace("\\","\\\\")));assertFalse(merged.contains(oldPath));assertTrue(merged.contains(selectedPath));
        try(URLClassLoader corrected=new URLClassLoader(new URL[]{fabric.toURI().toURL(),selected.toURI().toURL()},null)){
            Class.forName("net.fabricmc.loader.impl.util.LoaderUtil",true,corrected).getMethod("verifyClasspath").invoke(null);
            assertEquals(1,Collections.list(corrected.getResources("org/objectweb/asm/ClassReader.class")).size());
        }
    }
    @Test public void all39PublishedPairsMergeInheritedLibrariesUsingActualGameAndLoaderMetadata()throws Exception {
        JSONArray recipes=object("Reports/quest-legacy4108/RESOLVED_PROFILES.json").getJSONArray("profiles"),audit=new JSONArray();int checked=0,asmConflicts=0;
        for(int n=0;n<recipes.length();n++){
            JSONObject recipe=recipes.getJSONObject(n);String game=recipe.getString("minecraftVersion");JSONObject mc=object("Reports/quest-legacy4108/MC_"+game+".json"),loader=new JSONObject(recipe.getJSONObject("resolvedLoaderMetadata").toString());File cache=new File(temp.getRoot(),game+"/cache");loader.put("spudzwareLibraryRoot",new File(temp.getRoot(),game+"/libraries").getAbsolutePath());JSONArray cp=classpath(mc,loader,cache);String cpBefore=cp.toString(),mcBefore=mc.toString(),loaderBefore=loader.toString();
            List<String> merged=QuestLoaderClasspath.resolve(cp,mc,loader,cache,"arm64-v8a");Set<String> selected=new HashSet<>();JSONArray rows=loader.getJSONArray("libraries");
            for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(!usable(row))continue;selected.add(identity(row.getString("name")));String path=new File(loader.getString("spudzwareLibraryRoot"),LoaderLibraries.path(row.getString("name"))).getCanonicalPath();assertEquals(game+"/"+recipe.getString("loaderType")+" duplicate selected library "+path,1,Collections.frequency(merged,path));}
            rows=mc.getJSONArray("libraries");for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(!usable(row)||!selected.contains(identity(row.getString("name"))))continue;String path=new File(cache,"artifacts/"+row.getJSONObject("downloads").getJSONObject("artifact").getString("sha1")).getCanonicalPath();assertFalse(game+" inherited override retained: "+row.getString("name"),merged.contains(path));if(row.getString("name").startsWith("org.ow2.asm:asm:"))asmConflicts++;}
            assertEquals(cpBefore,cp.toString());assertEquals(mcBefore,mc.toString());assertEquals(loaderBefore,loader.toString());audit.put(new JSONObject().put("minecraftVersion",game).put("loader",recipe.getString("loaderType")).put("originalEntries",cp.length()).put("mergedEntries",merged.size()).put("passed",true));checked++;
        }
        assertEquals(39,checked);assertEquals(35,asmConflicts);RuntimeFiles.write(new File(root,"Reports/quest-classpath4109/CLASSPATH_MATRIX.json"),new JSONObject().put("scope","Real metadata final-classpath checks only; no game/VR execution").put("rows",audit));
    }
    @Test public void allSixConfirmedFabricClasspathsRemainExactlyUnchanged()throws Exception {
        JSONArray confirmed=object("native/quest/src/main/assets/quest-confirmed-play.json").getJSONArray("profiles");assertEquals(6,confirmed.length());
        for(int n=0;n<confirmed.length();n++){
            JSONObject pin=confirmed.getJSONObject(n);String game=pin.getString("minecraftVersion");JSONObject mc=new JSONObject(new String(Files.readAllBytes(fixtureFile(inputs().getJSONObject(game).getString("path")).toPath()),"UTF-8")),loader=new JSONObject(pin.getJSONObject("recipe").getJSONObject("resolvedLoaderMetadata").toString());File cache=new File(temp.getRoot(),game+"/cache");loader.put("spudzwareLibraryRoot",new File(temp.getRoot(),game+"/libraries").getAbsolutePath());JSONArray cp=classpath(mc,loader,cache);List<String> expected=new ArrayList<>();for(int i=0;i<cp.length();i++)expected.add(cp.getString(i));assertEquals(game,expected,QuestLoaderClasspath.resolve(cp,mc,loader,cache,"arm64-v8a"));
        }
    }
    private MinecraftSession session()throws Exception {
        Constructor<MinecraftSession> c=MinecraftSession.class.getDeclaredConstructor(JSONObject.class);c.setAccessible(true);return c.newInstance(new JSONObject().put("username","QuestTester").put("uuid","0".repeat(32)).put("minecraft","fixture-only").put("expiresAt",System.currentTimeMillis()+60000));
    }
    @Test public void actualLaunchPlanCorrectsExistingReceiptWhilePhoneAndReceiptStayUnchanged()throws Exception {
        JSONObject receipt=object("Reports/quest-classpath4109/FAILING_RECEIPT.json"),mc=object("Reports/quest-classpath4109/FAILING_METADATA.json");NativeInstances instances=new NativeInstances(temp.getRoot());JSONObject instance=NativeInstances.create("Existing receipt","1.21.10",2048).put("loader","fabric").put("loaderVersion","0.19.5");File metadata=new File(temp.getRoot(),"metadata.json"),cache=new File(temp.getRoot(),"cache"),libraries=new File(temp.getRoot(),"libraries"),natives=new File(temp.getRoot(),"native");RuntimeFiles.write(metadata,mc);receipt.put("metadataPath",metadata.getAbsolutePath());receipt.getJSONObject("loaderMetadata").put("spudzwareLibraryRoot",libraries.getAbsolutePath());JSONArray cp=classpath(mc,receipt.getJSONObject("loaderMetadata"),cache);receipt.put("classpath",cp);String before=receipt.toString();
        RuntimeLaunchPlan quest=new RuntimeLaunchPlan(instance,receipt,instances,natives,session(),1680,1760,null,cache,"net.spudzware.launcher.quest");List<String> args=Arrays.asList(quest.arguments);String actual=args.get(args.indexOf("-cp")+1);assertFalse(actual.contains("aa205cf0a06dbd8e04ece91c0b37c3f5d567546a"));assertTrue(actual.contains("asm-9.10.1.jar"));assertEquals(before,receipt.toString());
        receipt.getJSONObject("profile").put("quest",false);receipt.remove("questVrRuntime");RuntimeLaunchPlan phone=new RuntimeLaunchPlan(instance,receipt,instances,natives,session(),1680,1760,null,cache,"net.spudzware.launcher.mobile");args=Arrays.asList(phone.arguments);assertTrue(args.get(args.indexOf("-cp")+1).contains("aa205cf0a06dbd8e04ece91c0b37c3f5d567546a"));
    }
    @Test public void missingSelectedReplacementFailsWithoutDroppingTheOnlyLibrary()throws Exception {
        JSONObject receipt=object("Reports/quest-classpath4109/FAILING_RECEIPT.json"),mc=object("Reports/quest-classpath4109/FAILING_METADATA.json"),loader=receipt.getJSONObject("loaderMetadata");File cache=new File(temp.getRoot(),"cache");loader.put("spudzwareLibraryRoot",new File(temp.getRoot(),"libraries").getAbsolutePath());JSONArray cp=classpath(mc,loader,cache),missing=new JSONArray();for(int i=0;i<cp.length();i++)if(!cp.getString(i).endsWith("asm-9.10.1.jar"))missing.put(cp.getString(i));String before=missing.toString();assertThrows(IOException.class,()->QuestLoaderClasspath.resolve(missing,mc,loader,cache,"arm64-v8a"));assertEquals(before,missing.toString());
    }
    @Test public void unrelatedModJarAndClassifierAreNeverRemovedByAsmNameGuessing()throws Exception {
        JSONObject receipt=object("Reports/quest-classpath4109/FAILING_RECEIPT.json"),mc=object("Reports/quest-classpath4109/FAILING_METADATA.json"),loader=receipt.getJSONObject("loaderMetadata");File cache=new File(temp.getRoot(),"cache");loader.put("spudzwareLibraryRoot",new File(temp.getRoot(),"libraries").getAbsolutePath());JSONArray cp=classpath(mc,loader,cache);String mod=new File(temp.getRoot(),"mods/asm-custom-user-mod.jar").getAbsolutePath();cp.put(mod);JSONObject classifier=new JSONObject().put("name","org.ow2.asm:asm:9.6:tests").put("downloads",new JSONObject().put("artifact",new JSONObject().put("sha1","f".repeat(40))));mc.getJSONArray("libraries").put(classifier);String testJar=new File(cache,"artifacts/"+"f".repeat(40)).getCanonicalPath();cp.put(testJar);List<String> actual=QuestLoaderClasspath.resolve(cp,mc,loader,cache,"arm64-v8a");assertTrue(actual.contains(mod));assertTrue(actual.contains(testJar));
    }
}

