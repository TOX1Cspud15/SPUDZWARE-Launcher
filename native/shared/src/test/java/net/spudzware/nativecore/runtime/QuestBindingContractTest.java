package net.spudzware.nativecore.runtime;

import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Binding-placement contracts, with synthetic class bytes; not OpenXR execution. */
public final class QuestBindingContractTest {
    private static String hash(byte[] b)throws Exception{return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static File jar(Map<String,byte[]> rows)throws Exception{
        File file=Files.createTempFile("quest-binding-contract",".jar").toFile();
        try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(file))){for(Map.Entry<String,byte[]> row:rows.entrySet()){z.putNextEntry(new ZipEntry(row.getKey()));z.write(row.getValue());z.closeEntry();}}return file;
    }
    private static Map<String,byte[]> classes(){Map<String,byte[]> rows=new LinkedHashMap<>();rows.put("org/vivecraft/util/VLoader.class",new byte[]{1,2});rows.put("org/lwjgl/openxr/XR.class",new byte[]{3,4});rows.put("org/lwjgl/openxr/XRCapabilities.class",new byte[]{5,6});return rows;}
    private static JSONObject contract(Map<String,byte[]> rows)throws Exception{
        JSONObject binding=new JSONObject();for(Map.Entry<String,byte[]> row:rows.entrySet())if(row.getKey().startsWith("org/lwjgl/openxr/"))binding.put(row.getKey(),hash(row.getValue()));
        return new JSONObject().put("bindingMode","ROOT_SHADED").put("classes",new JSONObject().put("org/vivecraft/util/VLoader.class",hash(rows.get("org/vivecraft/util/VLoader.class")))).put("bindingClasses",binding);
    }
    @Test public void rootShadedRequiresEveryApprovedBindingAtRuntimeClasspathRoot()throws Exception{
        Map<String,byte[]> rows=classes();JSONObject approved=contract(rows);QuestPublicProfileResolver.contract(jar(rows),approved);
        rows.remove("org/lwjgl/openxr/XRCapabilities.class");rows.put("META-INF/jars/lwjgl-openxr-evidence.jar",new byte[]{5,6});assertThrows(IOException.class,()->QuestPublicProfileResolver.contract(jar(rows),approved));
    }
    @Test public void rootShadedRejectsChangedAndAdditionalBindingClasses()throws Exception{
        Map<String,byte[]> rows=classes();JSONObject approved=contract(rows);rows.put("org/lwjgl/openxr/XR.class",new byte[]{7});assertThrows(IOException.class,()->QuestPublicProfileResolver.contract(jar(rows),approved));
        Map<String,byte[]> extra=classes();extra.put("org/lwjgl/openxr/Unapproved.class",new byte[]{9});assertThrows(IOException.class,()->QuestPublicProfileResolver.contract(jar(extra),approved));
    }
    @Test public void unknownAndIncompleteBindingModesFailClosed()throws Exception{
        Map<String,byte[]> rows=classes();JSONObject approved=contract(rows);File archive=jar(rows);
        approved.put("bindingMode","UNKNOWN");assertThrows(IOException.class,()->QuestPublicProfileResolver.contract(archive,approved));
        approved.put("bindingMode","ROOT_SHADED").put("bindingClasses",new JSONObject());assertThrows(IOException.class,()->QuestPublicProfileResolver.contract(archive,approved));
    }
}
