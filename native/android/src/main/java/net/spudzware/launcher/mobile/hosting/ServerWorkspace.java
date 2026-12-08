package net.spudzware.launcher.mobile.hosting;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

/** Offline world/file changes take a cross-process lock, with rollback and retained snapshots. */
public final class ServerWorkspace {
    public static final class Lease implements AutoCloseable {
        private final RandomAccessFile file;private final FileLock lock;private RandomAccessFile childFile;private FileLock childLock;
        private Lease(File directory,boolean service) throws IOException{directory.mkdirs();file=new RandomAccessFile(new File(directory,"spudzware-world.lock"),"rw");FileLock held;try{held=file.getChannel().tryLock();}catch(OverlappingFileLockException e){held=null;}if(held==null){file.close();throw new IOException("Stop the server before changing worlds or files.");}lock=held;
            try{childFile=new RandomAccessFile(new File(directory,"spudzware-child.lock"),"rw");try{childLock=childFile.getChannel().tryLock();}catch(OverlappingFileLockException e){childLock=null;}if(childLock==null)throw new IOException("A server child process is still running. Use Start/Stop to recover it before changing worlds.");if(service){childLock.release();childLock=null;childFile.close();childFile=null;}}
            catch(IOException e){close();throw e;}
        }
        public void close() throws IOException{try{if(childLock!=null)childLock.release();if(childFile!=null)childFile.close();}finally{lock.release();file.close();}}
    }
    public static Lease lock(File server) throws IOException{return new Lease(server,false);}
    public static Lease lockForService(File server) throws IOException{return new Lease(server,true);}
    public static void restoreWorld(File server,InputStream archive) throws Exception {
        try(Lease lease=lock(server)){
            File stage=new File(server,"world-import-"+UUID.randomUUID());HostFiles.stageWorld(archive,stage);File previous=new File(server,"backups/restore-original-"+System.currentTimeMillis());previous.mkdirs();List<String> moved=new ArrayList<>(),installed=new ArrayList<>();
            try{for(String name:new String[]{"world","world_nether","world_the_end"}){File old=new File(server,name);if(old.exists()){Files.move(old.toPath(),new File(previous,name).toPath());moved.add(name);}File incoming=new File(stage,name);if(incoming.exists()){Files.move(incoming.toPath(),old.toPath());installed.add(name);}}}
            catch(Exception e){for(String name:installed)HostFiles.deleteTree(new File(server,name));for(String name:moved)Files.move(new File(previous,name).toPath(),new File(server,name).toPath());throw e;}
            finally{HostFiles.deleteTree(stage);}
        }
    }
}
