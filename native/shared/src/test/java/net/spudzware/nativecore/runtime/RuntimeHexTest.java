package net.spudzware.nativecore.runtime;
import org.junit.Test;
import static org.junit.Assert.*;
import java.security.MessageDigest;
import java.util.*;
public final class RuntimeHexTest {
    @Test public void everyUnsignedByteMatchesOriginalFormatting(){byte[] bytes=new byte[256];StringBuilder expected=new StringBuilder();for(int i=0;i<256;i++){bytes[i]=(byte)i;expected.append(String.format(Locale.ROOT,"%02x",i));}assertEquals(expected.toString(),RuntimeFiles.hex(bytes));}
    @Test public void checksumLengthsAndRandomDigestsStayByteIdentical()throws Exception{Random random=new Random(4023);for(int size:new int[]{0,1,20,32,64,127})for(int n=0;n<25;n++){byte[] bytes=new byte[size];random.nextBytes(bytes);assertEquals(java.util.HexFormat.of().formatHex(bytes),RuntimeFiles.hex(bytes));}assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(new byte[0])));}
}
