package net.spudzware.nativecore;

import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.zip.*;

/** Metadata and archive checks, not a claim of Android/VR runtime compatibility. */
public final class ContentPolicy {
    public static final String[] LOADERS={"vanilla","fabric","forge","neoforge","quilt"};
    public static String id(String value) throws IOException {
        if(value==null||!value.matches("[A-Za-z0-9_-]{1,96}"))throw new IOException("Invalid provider identity.");return value;
    }
    /** Official Minecraft identifiers include dots and occasional spaces. Not a filesystem path. */
    public static String minecraftId(String value) throws IOException {
        if(value==null||!value.matches("[A-Za-z0-9][A-Za-z0-9 ._-]{0,95}")||value.contains(".."))throw new IOException("Invalid Minecraft version identity.");return value;
    }
    public static String fileName(String value) throws IOException {
        if(value==null||!value.matches("[A-Za-z0-9][A-Za-z0-9._+-]{0,159}")||value.contains(".."))throw new IOException("Unsafe download filename.");return value;
    }
    public static URI url(String value,boolean download) throws IOException {
        try{URI uri=new URI(value);String host=uri.getHost();
            if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||uri.getFragment()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||
                !(download?"cdn.modrinth.com".equals(host):Arrays.asList("api.modrinth.com","piston-meta.mojang.com","launchermeta.mojang.com","launcher.mojang.com").contains(host)))throw new Exception();return uri;
        }catch(Exception e){throw new IOException("Untrusted content endpoint.");}
    }
    public static int javaMajor(int declared){if(declared<8||declared>99)throw new IllegalArgumentException("Invalid Java requirement.");return declared;}
    public static String compatibility(String platform,String loader,int java,int ramMb) {
        if(!Arrays.asList(LOADERS).contains(loader))return "Unsupported loader";
        if(java>25)return "Unsupported: managed Java runtime unavailable";
        if(ramMb<512)return "Unsupported: insufficient configured memory";
        return platform.equals("quest")?"Resolve matching standalone OpenXR/loader profile":"Implemented resolver; check selected Java/native/renderer family";
    }
    public static void archivePath(String name) throws IOException {
        if(name.isEmpty()||name.startsWith("/")||name.contains("\\")||name.contains(":")||name.length()>512)throw new IOException("Unsafe archive path.");
        for(String part:name.split("/"))if(part.equals("..")||part.equals("."))throw new IOException("Archive traversal rejected.");
    }
    /** Reads entries without extracting anything. Native/nested mod code needs explicit review. */
    public static void inspect(File archive,boolean modpack) throws Exception {
        if(archive.length()>128L*1024*1024)throw new IOException("Archive exceeds download limit.");
        long total=0;int count=0;Set<String> names=new HashSet<>();boolean index=false;
        try(ZipFile zip=new ZipFile(archive)){
            Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()){
                ZipEntry entry=entries.nextElement();String name=entry.getName();archivePath(name);
                if(++count>10000||!names.add(name))throw new IOException("Archive entry count or duplicate-path limit exceeded.");
                if(name.equals("modrinth.index.json"))index=true;
                if(entry.isDirectory())continue;
                String lower=name.toLowerCase(Locale.ROOT);
                if(!modpack&&(lower.endsWith(".dll")||lower.endsWith(".so")||lower.endsWith(".dylib")||lower.endsWith(".jar")))throw new IOException("Native or nested libraries require Android/VR compatibility review before staging.");
                long length=0;byte[] buffer=new byte[8192];
                try(InputStream in=zip.getInputStream(entry)){int n;while((n=in.read(buffer))!=-1){length+=n;total+=n;if(length>64L*1024*1024||total>256L*1024*1024||Thread.currentThread().isInterrupted())throw new IOException("Archive decompression limit exceeded or cancelled.");}}
                if(length>1024*1024&&entry.getCompressedSize()>0&&length>entry.getCompressedSize()*100)throw new IOException("Excessive archive compression ratio.");
            }
        }
        if(modpack&&!index)throw new IOException("Missing Modrinth modpack index.");
    }
}
