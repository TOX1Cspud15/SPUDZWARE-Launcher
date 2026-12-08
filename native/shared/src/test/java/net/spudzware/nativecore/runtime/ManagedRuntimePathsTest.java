package net.spudzware.nativecore.runtime;

import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Real filesystem aliases, not mocked canonical paths. Version labels exercise one shared algorithm. */
@RunWith(Parameterized.class)
public final class ManagedRuntimePathsTest {
    @Parameterized.Parameters(name="{0}-{1}-{2}") public static Collection<Object[]> cases(){List<Object[]> rows=new ArrayList<>();for(String pkg:new String[]{"net.spudzware.launcher.quest","net.spudzware.launcher.mobile"})for(String v:new String[]{"26.3","1.21.8","1.20.1","future-99.7"})for(String loader:new String[]{"vanilla","fabric","quilt","forge","neoforge"})rows.add(new Object[]{pkg,v,loader});return rows;}
    @Parameterized.Parameter(0) public String pkg;@Parameterized.Parameter(1) public String version;@Parameterized.Parameter(2) public String loader;
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static File text(File f,String s)throws Exception{f.getParentFile().mkdirs();Files.write(f.toPath(),s.getBytes("UTF-8"));return f;}
    @Test public void canonicalWriterAndConstrainedLegacyMigrationPreserveProofAndRejectEscapes()throws Exception {
        File data=new File(temp.getRoot(),"data"),actual=new File(data,"data/"+pkg+"/files"),alias=new File(data,"user/0/"+pkg+"/files");actual.mkdirs();alias.getParentFile().mkdirs();Files.createSymbolicLink(alias.toPath(),actual.toPath());
        String id=UUID.randomUUID().toString(),generation=UUID.randomUUID().toString();File instance=new File(alias,"native-content/"+id);
        File file=text(new File(actual,"native-content/"+id+"/runtime4010/generations/"+generation+"/version.json"),"{\"id\":\""+version+"\"}");
        String expected="native-content/"+id+"/runtime4010/generations/"+generation+"/version.json",broken=alias.toPath().relativize(file.getCanonicalFile().toPath()).toString();
        assertTrue(broken,broken.startsWith("../"));assertEquals(expected,RuntimeFiles.relative(alias,file));assertEquals(file.getCanonicalFile(),RuntimeFiles.safe(alias,expected));
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);String pin=RuntimeFiles.sha256(file,limit);
        JSONObject row=new JSONObject().put("path",broken).put("size",file.length()).put("sha256",pin);
        JSONObject receipt=new JSONObject().put("minecraftVersion",version).put("loader",loader).put("generation",generation).put("files",new JSONArray().put(row)).put("repairSources",new JSONArray().put(new JSONObject().put("path",broken).put("artifact",new JSONObject().put("checksum",pin))));
        assertEquals(2,ManagedRuntimePaths.migrateReceipt(alias,instance,receipt));assertEquals(expected,row.getString("path"));assertEquals(pin,row.getString("sha256"));assertEquals(expected,receipt.getJSONArray("repairSources").getJSONObject(0).getString("path"));assertEquals(0,ManagedRuntimePaths.migrateReceipt(alias,instance,receipt));
        RuntimeFiles.write(new File(actual,"receipt.json"),receipt);JSONObject reloaded=RuntimeFiles.object(new File(alias,"receipt.json"));assertEquals(pin,reloaded.getJSONArray("files").getJSONObject(0).getString("sha256"));assertEquals(file.getCanonicalFile(),RuntimeFiles.safe(alias,reloaded.getJSONArray("files").getJSONObject(0).getString("path")));
        // A canonical absolute legacy row is accepted only as migration input, then stored relative.
        row.put("path",file.getCanonicalPath());assertEquals(1,ManagedRuntimePaths.migrateReceipt(alias,instance,receipt));assertEquals(expected,row.getString("path"));
        try(RuntimeFiles files=new RuntimeFiles(new File(alias,"minecraft-runtime-cache/artifacts"),null)){files.recordRepairSource(file,new JSONObject().put("checksum",pin));assertEquals(expected,files.repairSources(alias).getJSONObject(0).getString("path"));}
        File outside=text(new File(temp.getRoot(),"outside/file"),"NO"),other=text(new File(actual,"native-content/"+UUID.randomUUID()+"/runtime4010/generations/"+generation+"/version.json"),"OTHER");
        for(File bad:new File[]{outside,other}){String old=alias.toPath().relativize(bad.toPath()).toString();row.put("path",old);IOException e=assertThrows(IOException.class,()->ManagedRuntimePaths.migrateReceipt(alias,instance,receipt));assertTrue(e.getMessage(),e.getMessage().contains("Runtime path escape"));assertEquals(old,row.getString("path"));}
        File link=new File(actual,"escape-link");Files.createSymbolicLink(link.toPath(),outside.getParentFile().toPath());IOException escape=assertThrows(IOException.class,()->RuntimeFiles.relative(alias,new File(link,"file")));assertTrue(escape.getMessage().contains("Runtime path escape"));
        assertThrows(IOException.class,()->RuntimeFiles.safe(alias,"../../../../outside-spudzware/file"));assertThrows(IOException.class,()->RuntimeFiles.safe(alias,file.getAbsolutePath()));
    }
}
