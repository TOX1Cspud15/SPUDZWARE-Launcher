package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.channels.*;
/** Locks are released by Android when the isolated game process exits. */
public final class RuntimeLease implements AutoCloseable {
    private final RandomAccessFile file;private final FileLock lock;
    private RuntimeLease(File path)throws IOException {path.getParentFile().mkdirs();file=new RandomAccessFile(path,"rw");FileLock found=null;try{found=file.getChannel().tryLock();}catch(OverlappingFileLockException ignored){}if(found==null){file.close();throw new IOException("This runtime is in use. Stop the game or other preparation first.");}lock=found;}
    public static RuntimeLease acquire(File root)throws IOException{return new RuntimeLease(new File(root,"runtime.lock"));}
    public void close()throws IOException {try{lock.release();}finally{file.close();}}
}
