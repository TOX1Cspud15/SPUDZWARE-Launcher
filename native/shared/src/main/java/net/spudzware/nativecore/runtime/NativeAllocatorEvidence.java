package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** Decode bounded text records; never interpret heap contents or replay pointers. */
public final class NativeAllocatorEvidence {
 private NativeAllocatorEvidence(){}
 public static String read(File file,int expectedPid)throws IOException{
  if(!file.isFile())return "Native allocator development recorder was not enabled for this attempt.\n";
  if(file.length()!=4096L+64L*16384L)throw new IOException("Unexpected native allocator ring size");
  try(RandomAccessFile input=new RandomAccessFile(file,"r")){
   byte[] data=new byte[4096];input.readFully(data);String header=text(data);if(!header.startsWith("SPUDZWARE_STARTUP_ALLOCATOR_TRACE_V1\n")||!Arrays.asList(header.split("\n")).contains("pid="+expectedPid))throw new IOException("Native allocator trace PID/schema does not match this launch");
   List<String> records=new ArrayList<>();data=new byte[16384];for(int i=0;i<64;i++){input.readFully(data);String value=text(data);if(value.startsWith("STATE=ENTERED  \n")||value.startsWith("STATE=COMPLETED\n"))records.add(value);}
   records.sort((a,b)->{boolean first=a.startsWith("STATE=ENTERED"),second=b.startsWith("STATE=ENTERED");if(first!=second)return first?-1:1;return Long.compare(sequence(b),sequence(a));});
   StringBuilder result=new StringBuilder(header).append("\nThese are real allocator-entry stacks collected in normal execution, not a signal-context unwind.\nAn ENTERED record identifies an operation without an observed return; it is not alone proof that its thread caused SIGABRT.\nOnly compare allocationKnown/tagChanged observations from this same process. No heap pointer argument was retagged or modified by the recorder.\n\n");for(String value:records)result.append(value).append('\n');return result.toString();
  }
 }
 private static String text(byte[] bytes){int count=0;while(count<bytes.length&&bytes[count]!=0)count++;return new String(bytes,0,count,StandardCharsets.UTF_8);}
 private static long sequence(String value){for(String line:value.split("\n"))if(line.startsWith("sequence="))try{return Long.parseLong(line.substring(9));}catch(NumberFormatException ignored){return -1;}return -1;}
}
