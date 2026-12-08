package net.spudzware.nativecore.runtime;

import org.json.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class QuestRuntimeComponentUpgradeTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);

    @Test public void upgradesInheritedVrConfigAcrossVersionsAndLoaders() throws Exception {
        checkUpgrade(new Fixture("26.3","fabric",true));
        checkUpgrade(new Fixture("26.1.2","neoforge",true));
        checkUpgrade(new Fixture("1.19.2","fabric",true));
        checkUpgrade(new Fixture("1.21.11","forge",false));
    }

    @Test public void validationFailureRestoresOldComponentAndProof() throws Exception {
        Fixture f = new Fixture("26.3","fabric",true);
        byte[] oldProof = Files.readAllBytes(f.installed.toPath());
        String oldPin = RuntimeFiles.sha256(f.jar,deadline);
        IOException failed = assertThrows(IOException.class, () -> f.upgrade(candidate -> {
            f.verify(candidate);
            throw new IOException("Injected validation failure");
        }));
        assertEquals("Injected validation failure",failed.getMessage());
        assertArrayEquals(oldProof,Files.readAllBytes(f.installed.toPath()));
        assertEquals(oldPin,RuntimeFiles.sha256(f.jar,deadline));
        assertEquals(oldPin,RuntimeFiles.object(f.managed).getString(f.jar.getName()));
        assertFalse(new File(f.active,"quest-vr-runtime.json").exists());
        assertFalse(RuntimeFiles.object(f.pointer).has("transactionToken"));
        assertEquals("",InstanceTransaction.pendingToken(f.instance));
    }

    @Test public void rejectsStaleGenerationWithoutTouchingFiles() throws Exception {
        Fixture f = new Fixture("26.2","fabric",true);
        RuntimeFiles.write(f.pointer,new JSONObject().put("generation",UUID.randomUUID().toString()));
        String oldPin = RuntimeFiles.sha256(f.jar,deadline);
        assertThrows(IOException.class,() -> f.upgrade(candidate -> fail("Invalid generation reached validation")));
        assertEquals(oldPin,RuntimeFiles.sha256(f.jar,deadline));
        assertEquals("",InstanceTransaction.pendingToken(f.instance));
    }

    private void checkUpgrade(Fixture f) throws Exception {
        byte[] oldConfig = Files.readAllBytes(f.priorConfig.toPath());
        JSONObject next = f.upgrade(f::verify);
        f.verify(RuntimeFiles.object(f.installed));
        assertEquals(next.toString(),RuntimeFiles.object(new File(f.active,"receipt-recovery.json")).toString());
        assertEquals(RuntimeFiles.sha256(new File(f.active,"receipt-recovery.json"),deadline),
            RuntimeFiles.object(new File(f.active,"receipt-recovery-pin.json")).getString("sha256"));
        if (!f.priorConfig.getParentFile().equals(f.active))
            assertArrayEquals(oldConfig,Files.readAllBytes(f.priorConfig.toPath()));
        assertEquals("",InstanceTransaction.pendingToken(f.instance));
        assertTrue(RuntimeFiles.object(f.pointer).has("transactionToken"));
    }

    private final class Fixture {
        final File root, instance, active, priorConfig, installed, pointer, jar, managed, mobile;
        final JSONObject receipt;
        Fixture(String version,String loader,boolean inherited) throws Exception {
            root=temp.newFolder();
            instance=new File(root,"instance");
            String generation=UUID.randomUUID().toString();
            active=ManagedRuntimePaths.generation(instance,generation);
            File prior= inherited ? ManagedRuntimePaths.generation(instance,UUID.randomUUID().toString()) : active;
            priorConfig=new File(prior,"quest-vr-runtime.json");
            installed=new File(active,"installed.json");
            pointer=new File(ManagedRuntimePaths.runtimeBase(instance),"current.json");
            jar=new File(instance,"game/mods/Vivecraft-"+version+"-mobile.jar");
            managed=new File(active,"managed-mods.json");
            mobile=new File(root,"component.jar");
            RuntimeFiles.write(jar,new JSONObject().put("original",true));
            RuntimeFiles.write(mobile,new JSONObject().put("replacement",true));
            String pin=RuntimeFiles.sha256(jar,deadline);
            JSONObject vr=new JSONObject().put("runtimeConfig",priorConfig.getAbsolutePath())
                .put("vivecraftInstalledSha256",pin).put("vivecraftInstalledFile",jar.getName()).put("questSessionPatch","old");
            RuntimeFiles.write(priorConfig,vr);
            RuntimeFiles.write(managed,new JSONObject().put(jar.getName(),pin));
            receipt=new JSONObject().put("generation",generation).put("minecraftVersion",version).put("loader",loader).put("questVrRuntime",vr);
            JSONArray files=new JSONArray(),sources=new JSONArray();
            for(File f:new File[]{priorConfig,jar,managed}) {
                String path=RuntimeFiles.relative(root,f);
                files.put(new JSONObject().put("path",path).put("size",f.length()).put("sha256",RuntimeFiles.sha256(f,deadline)));
                if(f.equals(jar))sources.put(new JSONObject().put("path",path).put("artifact",new JSONObject().put("questSessionPatch","old")));
            }
            receipt.put("files",files).put("repairSources",sources);
            QuestReceiptRecovery.write(active,receipt);
            RuntimeFiles.write(pointer,new JSONObject().put("generation",generation));
        }
        JSONObject upgrade(QuestRuntimeComponentUpgrade.Validator validator) throws Exception {
            return QuestRuntimeComponentUpgrade.install(root,instance,receipt,mobile,"new",deadline,validator);
        }
        void verify(JSONObject candidate) throws Exception {
            JSONObject vr=candidate.getJSONObject("questVrRuntime");
            File config=new File(vr.getString("runtimeConfig"));
            assertEquals(new File(active,"quest-vr-runtime.json").getCanonicalFile(),config.getCanonicalFile());
            String pin=RuntimeFiles.sha256(jar,deadline);
            assertEquals(pin,RuntimeFiles.object(config).getString("vivecraftInstalledSha256"));
            assertEquals(pin,vr.getString("vivecraftInstalledSha256"));
            assertEquals(pin,RuntimeFiles.object(managed).getString(jar.getName()));
            JSONArray rows=candidate.getJSONArray("files"),sources=candidate.getJSONArray("repairSources");
            for(int i=0;i<rows.length();i++) {
                JSONObject row=rows.getJSONObject(i);
                File file=RuntimeFiles.safe(root,row.getString("path"));
                assertEquals(file.length(),row.getLong("size"));
                assertEquals(RuntimeFiles.sha256(file,deadline),row.getString("sha256"));
            }
            boolean sawConfig=false, sawJar=false;
            for(int i=0;i<sources.length();i++) {
                JSONObject row=sources.getJSONObject(i),artifact=row.getJSONObject("artifact");
                File file=RuntimeFiles.safe(root,row.getString("path"));
                if(file.equals(config.getCanonicalFile())) {
                    assertArrayEquals(Files.readAllBytes(config.toPath()),Base64.getDecoder().decode(artifact.getString("bytes")));
                    sawConfig=true;
                }
                if(file.equals(jar.getCanonicalFile())) {
                    assertEquals("new",artifact.getString("questSessionPatch"));
                    sawJar=true;
                }
            }
            assertTrue(sawConfig && sawJar);
        }
    }
}
