package net.spudzware.nativecore.runtime;
import java.io.*;
/** Check the volume containing the intended write, including during streams. */
public final class StorageGuard {
 public static final long HEADROOM=64L*1024*1024;
 interface Probe {long available(File target)throws IOException;}
 private static final ThreadLocal<Probe> TEST_PROBE=new ThreadLocal<>();
 private StorageGuard(){}
 static void testProbe(Probe p){if(p==null)TEST_PROBE.remove();else TEST_PROBE.set(p);}
 public static long available(File target)throws IOException{File volume=target.getCanonicalFile();while(!volume.exists()&&volume.getParentFile()!=null)volume=volume.getParentFile();Probe p=TEST_PROBE.get();long free=p==null?volume.getUsableSpace():p.available(volume);if(free<0)throw new IOException("Cannot measure available storage on the installation volume.");return free;}
 public static void require(File target,long additional)throws IOException{long needed;try{needed=Math.addExact(Math.max(0,additional),HEADROOM);}catch(ArithmeticException e){throw new IOException("Installation size exceeds the storage limit.",e);}long free=available(target);if(free<needed)throw new InsufficientStorage(needed,free);}
 public static final class InsufficientStorage extends IOException{
  public final long requiredBytes,availableBytes;
  InsufficientStorage(long required,long available){super("INSUFFICIENT STORAGE — this write needs "+RuntimeStorage.bytes(required)+" including safety space; available storage: "+RuntimeStorage.bytes(available)+". Free at least "+RuntimeStorage.bytes(Math.max(0,required-available))+". Manage Instances or clean reviewed unused downloads, then Retry.");requiredBytes=required;availableBytes=available;}
 }
 private static IOException describe(IOException e,File target,long additional){String m=String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);if(m.contains("enospc")||m.contains("no space left")){try{long free=available(target);InsufficientStorage s=new InsufficientStorage(Math.max(HEADROOM+additional,free+additional),free);s.initCause(e);return s;}catch(IOException measure){return new IOException("INSUFFICIENT STORAGE — filesystem rejected the write; previous verified files remain.",e);}}if(m.contains("edquot")||m.contains("quota"))return new IOException("INSUFFICIENT STORAGE — app storage quota rejected this write; previous verified files remain.",e);return e;}
 public static OutputStream output(File target)throws IOException{return output(target,false);}
 public static OutputStream output(File target,boolean append)throws IOException{require(target,0);return new FilterOutputStream(new FileOutputStream(target,append)){
  @Override public void write(byte[] b,int off,int len)throws IOException{require(target,len);try{out.write(b,off,len);}catch(IOException e){throw describe(e,target,len);}}
  @Override public void write(int v)throws IOException{require(target,1);try{out.write(v);}catch(IOException e){throw describe(e,target,1);}}
 };}
}
