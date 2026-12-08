package net.spudzware.nativecore.runtime.vr;

import org.json.JSONObject;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class SpudzwareVrCatalogTest {
    @Test public void productionReaderAcceptsCurrentBundledCatalog() throws Exception {
        File catalog = new File(System.getProperty("spudzware.project.root"),
            "native/shared/src/main/assets/quest-vivecraft-components.json");
        assertTrue("Regression fixture must exceed the former reader limit", catalog.length() > 1024 * 1024);
        JSONObject parsed = SpudzwareVrRuntime.readCatalog(new FileInputStream(catalog));
        assertTrue(parsed.getJSONArray("components").length() > 0);
    }

    @Test public void metadataBudgetStillRejectsOversizedCatalogAndClosesSource() throws Exception {
        final boolean[] closed = {false};
        InputStream input = new ByteArrayInputStream(new byte[SpudzwareVrRuntime.MAX_CATALOG_BYTES + 1]) {
            @Override public void close() throws IOException { closed[0] = true; super.close(); }
        };
        IOException error = assertThrows(IOException.class, () -> SpudzwareVrRuntime.readCatalog(input));
        assertEquals("VR component catalog too large", error.getMessage());
        assertTrue(closed[0]);
    }

    @Test public void malformedCatalogIsNotAccepted() {
        assertThrows(org.json.JSONException.class, () -> SpudzwareVrRuntime.readCatalog(
            new ByteArrayInputStream("invalid-json".getBytes(StandardCharsets.UTF_8))));
    }
}
