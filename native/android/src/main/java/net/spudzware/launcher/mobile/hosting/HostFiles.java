package net.spudzware.launcher.mobile.hosting;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** World operations stage first; backup callers must freeze saves or hold the offline lease. */
public final class HostFiles {
    public static final long MAX_BYTES=4L*1024*1024*1024;
    private static void deadline(long end) throws IOException {if(Thread.currentThread().isInterrupted()||System.nanoTime()>end)throw new IOException("World file operation cancelled or timed out.");}
    public static File child(File root,String relative) throws IOException {
        if(relative==null||relative.isEmpty()||relative.startsWith("/")||relative.contains("\\")||relative.contains(":"))throw new IOException("Unsafe file path.");
        for(String part:relative.split("/"))if(part.equals("..")||part.equals("."))throw new IOException("Unsafe file path.");
        File cursor=root;for(String part:relative.split("/")){cursor=new File(cursor,part);if(Files.isSymbolicLink(cursor.toPath()))throw new IOException("Symbolic links are not permitted in server paths.");}
        File result=new File(root,relative).getCanonicalFile();String prefix=root.getCanonicalPath()+File.separator;
        if(!result.getPath().startsWith(prefix))throw new IOException("File path leaves server storage.");return result;
    }
    public static synchronized void atomic(File file,byte[] data) throws IOException {
        File parent=file.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Storage directory unavailable.");
        File temporary=new File(parent,file.getName()+".tmp");try(FileOutputStream out=new FileOutputStream(temporary)){out.write(data);out.getFD().sync();}
        Files.move(temporary.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    public static void deleteTree(File file) throws IOException {
        if(Files.isSymbolicLink(file.toPath()))throw new IOException("Symbolic links are not permitted.");
        if(file.isDirectory()){File[] list=file.listFiles();if(list==null)throw new IOException("Storage could not be read.");for(File child:list)deleteTree(child);}
        Files.deleteIfExists(file.toPath());
    }
    public static void backup(File server,File destination) throws IOException {
        File staged=new File(destination.getPath()+".partial");long[] budget={0,0,System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(10)};
        try(ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(staged)))) {
            for(String name:new String[]{"world","world_nether","world_the_end","server.properties","whitelist.json","ops.json"}){
                File file=new File(server,name);if(file.exists())zip(server,file,out,budget);
            }
        }catch(IOException e){Files.deleteIfExists(staged.toPath());throw e;}
        Files.move(staged.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE);
    }
    private static void zip(File root,File file,ZipOutputStream out,long[] budget) throws IOException {
        deadline(budget[2]);
        if(Files.isSymbolicLink(file.toPath()))throw new IOException("Backup refused a symbolic link.");
        if(++budget[0]>100000)throw new IOException("Backup file count exceeds limit.");
        if(file.isDirectory()){File[] entries=file.listFiles();if(entries==null)throw new IOException("World directory unreadable.");for(File child:entries)zip(root,child,out,budget);return;}
        if((budget[1]+=file.length())>MAX_BYTES)throw new IOException("Backup exceeds 4 GB limit.");
        String name=root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar,'/');out.putNextEntry(new ZipEntry(name));try(InputStream in=new FileInputStream(file)){byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){deadline(budget[2]);out.write(buffer,0,n);}}out.closeEntry();
    }
    public static void stageWorld(InputStream input,File stage) throws IOException {
        if(stage.exists())throw new IOException("Import staging already exists.");if(!stage.mkdirs())throw new IOException("Storage unavailable.");
        long bytes=0,end=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(10);int files=0;Set<String> names=new HashSet<>();
        try(ZipInputStream archive=new ZipInputStream(new BufferedInputStream(input))) {
            ZipEntry item;byte[] buffer=new byte[65536];while((item=archive.getNextEntry())!=null){
                deadline(end);String name=item.getName();if(++files>100000 || !names.add(name))throw new IOException("Archive count/duplicate limit exceeded.");
                boolean metadata=name.equals("server.properties")||name.equals("whitelist.json")||name.equals("ops.json");
                if(!(metadata||name.equals("world/")||name.startsWith("world/")||name.startsWith("world_nether/")||name.startsWith("world_the_end/")))throw new IOException("Import must contain world folders, optionally with backup metadata.");
                File target=child(stage,name);if(item.isDirectory()){if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Storage unavailable.");continue;}
                if(!target.getParentFile().isDirectory()&&!target.getParentFile().mkdirs())throw new IOException("Storage unavailable.");long entry=0;
                try(OutputStream out=new FileOutputStream(target)){int n;while((n=archive.read(buffer))!=-1){deadline(end);bytes+=n;entry+=n;if(bytes>MAX_BYTES||entry>1024L*1024*1024)throw new IOException("Archive decompression exceeds limit.");out.write(buffer,0,n);}}
                if(item.getCompressedSize()>0&&entry>item.getCompressedSize()*200L)throw new IOException("Archive compression ratio exceeds limit.");
                // Backups include these for reference. Restoring worlds never overwrites permissions/settings.
                if(metadata)Files.deleteIfExists(target.toPath());
            }
            if(!new File(stage,"world/level.dat").isFile())throw new IOException("Import is missing world/level.dat.");
        }catch(IOException error){deleteTree(stage);throw error;}
    }
}
