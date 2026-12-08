package net.spudzware.nativecore.runtime.loader;

import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class LoaderInstallerForgePatchPinTest {
    private static final String PATCHER = "net.minecraftforge.binarypatcher.ConsoleTool";
    private static final String PIN = "4d8a9a63dc16a45d7fc5c54c627234f601d0cc17";
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void pinsOnlyTheDeclaredPatchedClientOutput() throws Exception {
        File patched = temp.newFile("patched.jar").getCanonicalFile();
        File other = temp.newFile("other.jar").getCanonicalFile();
        Map<String,String> data = new HashMap<>();
        data.put("PATCHED", patched.getPath());
        data.put("PATCHED_SHA", PIN);
        Properties job = new Properties();
        job.setProperty("step.args.count", "2");
        job.setProperty("step.arg.0", "--output");
        job.setProperty("step.arg.1", other.getPath());
        assertEquals(0, LoaderInstaller.addForgePatchPin(job, "step.", 0, PATCHER, data, Collections.singleton(patched)));
        assertNull(job.getProperty("step.hash.0"));
        job.setProperty("step.arg.1", patched.getPath());
        assertEquals(0, LoaderInstaller.addForgePatchPin(job, "step.", 0, "other.Processor", data, Collections.singleton(patched)));
        assertEquals(0, LoaderInstaller.addForgePatchPin(job, "step.", 0, PATCHER, data, Collections.singleton(other)));
        assertEquals(1, LoaderInstaller.addForgePatchPin(job, "step.", 0, PATCHER, data, Collections.singleton(patched)));
        assertEquals(PIN, job.getProperty("step.hash.0"));
        assertEquals(patched.getPath(), job.getProperty("step.output.0"));
        assertEquals(1, LoaderInstaller.addForgePatchPin(job, "step.", 1, PATCHER, data, Collections.singleton(patched)));
        assertNull(job.getProperty("step.hash.1"));
    }
}
