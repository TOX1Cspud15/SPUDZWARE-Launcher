package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Live host-only composition audit, not installation, ARM64 execution or headset acceptance. */
public class QuestVersionTarget4083Test {
 @Test(timeout=240000) public void auditInitial26_3FabricTargetWithoutChangingAnyExistingInstance()throws Exception {
  File root=new File(System.getProperty("spudzware.project.root")),assets=new File(root,"native/shared/src/main/assets"),output=new File(root,"Reports/version-support4083");
  RuntimeManifest runtime=new RuntimeManifest(RuntimeFiles.object(new File(assets,"spudzware-runtime.json")));
  QuestVersionManifest profiles=new QuestVersionManifest(RuntimeFiles.object(new File(assets,"quest-vr-profiles.json")));
  JSONObject mc=RuntimeFiles.object(new File(output,"upstream/mc-26.3.json")),catalog=RuntimeFiles.object(new File(assets,"quest-vivecraft-components.json"));
  assertEquals(25,MinecraftMetadata.javaMajor(mc));assertEquals("SDL3_LWJGL34",new MinecraftVersionFamily(mc).id);assertEquals("arm64-v8a",runtime.java(25,"arm64-v8a").getString("abi"));
  JSONObject result=new JSONObject().put("minecraftVersion","26.3").put("loader","fabric").put("runtimeGenerated",false).put("installationPassed",false).put("arm64ExecutionPassed",false).put("physicalQuestVerified",false);
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(180);
  try(RuntimeFiles files=new RuntimeFiles(new File(root,"Build/version4083/composition-cache"),null,path->new FileInputStream(RuntimeFiles.safe(assets,path)))) {
   LoaderMetadata metadata=new LoaderMetadata(files,new File(root,"Build/version4083/public-loader-cache"),deadline);
   try {
    ResolvedLoader loader=new LoaderRegistry().resolve("fabric","26.3","",metadata);
    JSONObject selected=new JSONObject().put("minecraftVersion","26.3").put("loader","fabric").put("loaderVersion",loader.version);String original=selected.toString();
    QuestVrRuntimeProfile composition=new SpudzwareVrRuntime(runtime,profiles,catalog).resolve(selected,mc,loader,metadata);
    QuestRuntimeContract.validate(composition.recipe,runtime,mc);assertEquals(original,selected.toString());assertFalse(QuestVRCompatibilityResolver.verified(composition.recipe));
    assertEquals(25,composition.value.getInt("javaVersion"));assertEquals("26.3",composition.value.getString("minecraftVersion"));
    result.put("runtimeGenerated",true).put("loaderVersion",loader.version).put("javaMajor",composition.value.getInt("javaVersion")).put("vivecraftVersion",composition.value.getString("vivecraftVersion")).put("renderer",composition.value.getJSONObject("renderer")).put("status","UNTESTED").put("remaining","Full installation, ARM64 execution and physical menu/world/gameplay/controllers/tracking/exit/relaunch remain unverified");
    RuntimeFiles.write(new File(output,"26.3-FABRIC-RESOLVED-PROFILE.json"),composition.recipe);
   }catch(Exception unavailable){result.put("status","UNTESTED").put("blocker",unavailable.getClass().getSimpleName()+": "+unavailable.getMessage());}
  }finally{RuntimeFiles.write(new File(output,"26.3-FABRIC-COMPOSITION-AUDIT.json"),result);}
  assertFalse(result.getBoolean("physicalQuestVerified"));assertFalse(result.getBoolean("installationPassed"));
 }
}
