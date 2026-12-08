package net.spudzware.nativecore.runtime;
import org.junit.Test;import static org.junit.Assert.*;
public final class RuntimeRedactionRecoveredTest {
 @Test public void technicalDetailsMaskStructuredAndHeaderSecrets(){for(String raw:new String[]{"{\"accessToken\":\"SECRET\",\"refresh_token\":\"REFRESH\"}","Authorization: Bearer SECRET","Bearer SECRET","https://example.test/?access_token=SECRET&x=1","{\"authorization\":\"Bearer SECRET\",\"password\":\"REFRESH\"}"}){String masked=RuntimeLog.safe(raw);assertFalse(masked,masked.contains("SECRET"));assertFalse(masked,masked.contains("REFRESH"));}assertEquals("",RuntimeLog.safe(null));}
}
