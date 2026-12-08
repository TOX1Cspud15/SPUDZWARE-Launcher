package net.spudzware.nativecore;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Bounded app-private cache of public Mojang/Modrinth metadata, never credentials. */
public final class PublicMetadataCache {
    private static final int MAGIC=0x53504d44,MAX_FILE=4*1024*1024;private final File root;
    private final Map<String,Long> retryAt=new HashMap<>();private final Map<String,Integer> failures=new HashMap<>();
    public synchronized long retryAt(String url){return retryAt.getOrDefault(url,0L);}
    public synchronized void succeeded(String url){retryAt.remove(url);failures.remove(url);}
    public synchronized void failed(String url,long now,long serverDelay){int count=Math.min(6,failures.getOrDefault(url,0)+1);failures.put(url,count);long delay=Math.min(3600000,Math.max(serverDelay,15000L*(1L<<(count-1))));retryAt.put(url,now+delay);}
    public PublicMetadataCache(File root){this.root=root;}
    private File file(String url) throws Exception {
        ContentPolicy.url(url,false);byte[] hash=MessageDigest.getInstance("SHA-256").digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder key=new StringBuilder();for(byte b:hash)key.append(String.format(Locale.ROOT,"%02x",b&255));return new File(root,key+".cache");
    }
    public synchronized byte[] read(String url,long now,long maxAge) throws Exception {
        File cached=file(url);if(!cached.isFile())return null;
        try(DataInputStream input=new DataInputStream(new BufferedInputStream(new FileInputStream(cached)))){
            if(cached.length()>MAX_FILE+16||input.readInt()!=MAGIC)return null;long saved=input.readLong();int length=input.readInt();
            if(saved>now||now-saved>maxAge||length<1||length>MAX_FILE||cached.length()!=length+16)return null;byte[] data=new byte[length];input.readFully(data);return data;
        }catch(IOException e){return null;}
    }
    public synchronized void write(String url,byte[] data,long now) throws Exception {
        if(data.length<1||data.length>MAX_FILE)throw new IOException("Public metadata exceeds cache limit.");File destination=file(url);if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Metadata cache unavailable.");
        File[] files=root.listFiles((dir,name)->name.matches("[a-f0-9]{64}\\.cache"));if(files!=null){Arrays.sort(files,Comparator.comparingLong(File::lastModified));long bytes=0;for(File f:files)bytes+=f.length();int count=files.length;for(File f:files){if(bytes+data.length<=16L*1024*1024&&count<32)break;if(!f.equals(destination)&&f.delete()){bytes-=f.length();count--;}}if(bytes+data.length>20L*1024*1024)throw new IOException("Metadata cache full.");}
        File partial=File.createTempFile("metadata-",".partial",root);try{try(DataOutputStream output=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(partial)))){output.writeInt(MAGIC);output.writeLong(now);output.writeInt(data.length);output.write(data);}Files.move(partial.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(partial.toPath());}
    }
}
