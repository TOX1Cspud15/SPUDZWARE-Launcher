package net.spudzware.nativecore;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContentPresentationTest {
    @Test public void resolverObjectsNeverBecomeNormalContent()throws Exception {
        JSONArray rows=new JSONArray();for(int i=0;i<100;i++)rows.put(new JSONObject().put("title","Sodium").put("detail","Two top-level versions detected.").put("internalResolverObject",i));
        String publicText=ContentPresentation.issue(rows.toString());assertEquals("Sodium: Two top-level versions detected.",publicText);assertFalse(publicText.contains("internalResolverObject"));
    }
    @Test public void actionableMessagesStayBriefAndMalformedDataGoesToDetails() {
        assertEquals("Two top-level versions of Sodium detected.",ContentPresentation.issue("Two top-level versions of Sodium detected."));
        assertTrue(ContentPresentation.issue("conflicting versions "+"x".repeat(5000)).length()<=280);
        assertEquals("Modpack needs attention. View technical details.",ContentPresentation.issue("[{malformed"));
    }
    @Test public void nestedObjectsAndCredentialsStayOutOfNormalErrors()throws Exception {
        assertEquals("Modpack needs attention. View technical details.",ContentPresentation.issue(new JSONObject().put("title",new JSONObject().put("internalResolverObject",123)).toString()));
        assertFalse(ContentPresentation.issue("Authorization: Bearer PRIVATE_TOKEN").contains("PRIVATE_TOKEN"));
    }
    @Test public void contentProgressUsesTheActiveOperationPhase()throws Exception {
        java.nio.file.Path root=java.nio.file.Files.createTempDirectory("spudz-content-stage-");
        try {
            NativeOperations.run(root.toFile(),new JSONObject().put("pack",true),null,()->{},progress->{progress.update("Reading official Minecraft version metadata",0,0);assertEquals("Installing modpack…",NativeOperations.publicStage());return true;});
            assertEquals("Preparing installation…",NativeOperations.publicStage());
        } finally {try(java.util.stream.Stream<java.nio.file.Path> rows=java.nio.file.Files.walk(root)){for(java.nio.file.Path p:rows.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.delete(p);}}
    }
}
