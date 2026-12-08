package net.spudzware.nativecore;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.spudzware.nativecore.runtime.*;

/** Host checks exercise actual persistent metadata and file proof. Bitmap/UI acceptance needs a device. */
public class PosttestArtworkTest {
    @Test public void formatsAndByteLimitRejectHtmlSvgAndOversize()throws Exception {
        assertEquals("png",InstanceArtwork.format(new byte[]{(byte)137,80,78,71,13,10,26,10}));
        assertEquals("jpeg",InstanceArtwork.format(new byte[]{(byte)255,(byte)216,(byte)255}));
        assertEquals("webp",InstanceArtwork.format("RIFF0000WEBP".getBytes("US-ASCII")));
        for(String invalid:new String[]{"<svg/>","<html>error</html>"})try{InstanceArtwork.format(invalid.getBytes());fail();}catch(IOException expected){}
        try{InstanceArtwork.bounded(new ByteArrayInputStream(new byte[InstanceArtwork.MAX_BYTES+1]));fail();}catch(IOException expected){}
    }
    @Test public void hashAssociationsAndManagedCopiesSurviveAColdReadWithoutAProvider()throws Exception {
        File root=Files.createTempDirectory("posttest-images").toFile();NativeInstances store=new NativeInstances(root);String id=UUID.randomUUID().toString();
        byte[] png=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aL1sAAAAASUVORK5CYII=");
        String image=InstanceArtwork.pinPng(store,id,png);assertTrue(new File(store.directory(id),"artwork/"+image).isFile());
        JSONObject item=new JSONObject().put("sha512",String.join("",Collections.nCopies(128,"a")));
        InstanceArtwork.associate(store,id,item,new JSONObject().put("projectId","realProject").put("versionId","realVersion").put("iconUrl","https://cdn.modrinth.com/data/icon.png"),null);
        JSONObject reopened=InstanceArtwork.association(new NativeInstances(root),id,item);assertEquals("realProject",reopened.getString("projectId"));assertEquals("realVersion",reopened.getString("versionId"));
        assertArrayEquals(png,Files.readAllBytes(new File(store.directory(id),"artwork/"+image).toPath()));
    }
    @Test public void installedImageLookupUsesFileHashAndRejectsChangedSources()throws Exception {
        File root=Files.createTempDirectory("posttest-image-proof").toFile();NativeInstances store=new NativeInstances(root);String id=UUID.randomUUID().toString();File f=new File(store.directory(id),"content/mods/a.jar");f.getParentFile().mkdirs();Files.write(f.toPath(),new byte[]{1,2,3});
        JSONObject item=new JSONObject().put("filename","a.jar").put("sha512",RuntimeFiles.digest(f,"SHA-512",Long.MAX_VALUE));assertEquals(f.getCanonicalFile(),InstanceArtwork.verifiedSource(store,id,item).getCanonicalFile());
        Files.write(f.toPath(),new byte[]{4});try{InstanceArtwork.verifiedSource(store,id,item);fail();}catch(IOException expected){}
        item.put("sourcePath","../../outside.jar");try{InstanceArtwork.verifiedSource(store,id,item);fail();}catch(IOException expected){}
    }
    @Test public void resourceShaderGalleryAndImageMetadataDoNotChangeRuntimeSelection()throws Exception {
        JSONObject instance=new JSONObject().put("id",UUID.randomUUID().toString()).put("minecraftVersion","1.20.1").put("loader","forge").put("loaderVersion","47.4.10").put("mods",new JSONArray());
        String before=SpudzwareMinecraftRuntime.selectionFingerprint(instance);instance.put("profileImage","custom").put("contentItems",new JSONArray().put(new JSONObject().put("contentKind","Shader pack")).put(new JSONObject().put("contentKind","Resource pack")));
        assertEquals(before,SpudzwareMinecraftRuntime.selectionFingerprint(instance));assertEquals(2,NativeInstances.content(instance).length());
    }
}
