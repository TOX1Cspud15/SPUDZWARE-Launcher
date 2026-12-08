package net.spudzware.nativecore.runtime;
import org.junit.*;import static org.junit.Assert.*;import java.io.*;import java.nio.charset.StandardCharsets;import org.json.*;
public class NativeCrashTraceTest {
 private static byte[] cat(byte[]... values)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();for(byte[] value:values)out.write(value);return out.toByteArray();}
 private static byte[] var(long value){ByteArrayOutputStream out=new ByteArrayOutputStream();do{int b=(int)(value&127);value>>>=7;out.write(b|(value!=0?128:0));}while(value!=0);return out.toByteArray();}
 private static byte[] num(int field,long value)throws Exception{return cat(var((long)field<<3),var(value));}
 private static byte[] msg(int field,byte[] value)throws Exception{return cat(var(((long)field<<3)|2),var(value.length),value);}
 private static byte[] str(int field,String value)throws Exception{return msg(field,value.getBytes(StandardCharsets.UTF_8));}
 static byte[] fixture(int pid,String process)throws Exception{
  byte[] frame=cat(num(1,0x16a8),num(2,0xb400007947167bc0L),str(4,"fixture_free_caller"),num(5,12),str(6,"/fixture/libjvm.so"),str(8,"fixture-build-id"));
  byte[] thread=cat(num(1,9429),str(2,"fixture-JavaMain"),msg(4,frame),msg(5,str(4,"PRIVATE_MEMORY_MUST_NOT_BE_EXPORTED")),msg(3,str(1,"PRIVATE_REGISTER_MUST_NOT_BE_EXPORTED")));
  return cat(num(5,pid),num(6,9429),str(9,process),msg(10,cat(num(1,6),str(2,"SIGABRT"),num(3,-6),str(4,"SI_TKILL"))),str(14,"Pointer tag for 0x7947167bc0 was truncated (SYNTHETIC PARSER FIXTURE)"),msg(16,cat(msg(2,thread),num(1,9429))),msg(18,str(1,"PRIVATE_LOG_BUFFER_MUST_NOT_BE_EXPORTED")),msg(1000,str(1,"UNKNOWN_OEM_FIELD")));
 }
 private JSONObject read(byte[] bytes)throws Exception{return NativeCrashTrace.read(new ByteArrayInputStream(bytes),9287,"net.fixture:minecraft");}
 @Test public void decodesOriginalThreadAndPreservesUnsigned64BitPc()throws Exception{JSONObject trace=read(fixture(9287,"net.fixture:minecraft"));assertEquals(9429,trace.getInt("tid"));assertEquals(6,trace.getJSONObject("signal").getInt("number"));assertEquals("0xb400007947167bc0",trace.getJSONArray("frames").getJSONObject(0).getString("pc"));assertTrue(NativeCrashTrace.text(trace).contains("fixture_free_caller+12"));assertTrue(NativeCrashTrace.text(trace).contains("fixture-build-id"));}
 @Test public void unknownMemoryAndLogFieldsAreOmittedWithoutLosingAbort()throws Exception{JSONObject trace=read(fixture(9287,"net.fixture:minecraft"));assertFalse(trace.toString().contains("PRIVATE_"));assertFalse(trace.toString().contains("UNKNOWN_OEM"));assertTrue(trace.getString("abortMessage").startsWith("Pointer tag"));}
 @Test public void wrongPidAndProcessAreRejected()throws Exception{for(byte[] bytes:new byte[][]{fixture(99,"net.fixture:minecraft"),fixture(9287,"another:minecraft")})try{read(bytes);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("PID/process"));}}
 @Test public void absentCrashThreadIsReportedExplicitly()throws Exception{JSONObject trace=read(cat(num(5,9287),num(6,99),str(9,"net.fixture:minecraft")));assertEquals(0,trace.getJSONArray("frames").length());assertEquals("unavailable",trace.getString("threadName"));}
 @Test public void malformedAndTruncatedProtobufFailBoundedly()throws Exception{for(byte[] bytes:new byte[][]{new byte[]{0},new byte[]{(byte)0x80},new byte[]{0x2a,100,1},new byte[]{0x2f},new byte[]{0x28,(byte)255,(byte)255,(byte)255,(byte)255,(byte)255,(byte)255,(byte)255,(byte)255,(byte)255,2}})try{read(bytes);fail();}catch(IOException expected){assertFalse(expected.getMessage().isEmpty());}}
 @Test public void oversizedAndNonProgressingStreamsFailBoundedly()throws Exception{try{read(new byte[NativeCrashTrace.MAX_BYTES+1]);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("4 MiB"));}try{NativeCrashTrace.read(new InputStream(){public int read(){return 0;}public int read(byte[] b,int at,int length){return 0;}},9287,"net.fixture:minecraft");fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("no progress"));}}
}
