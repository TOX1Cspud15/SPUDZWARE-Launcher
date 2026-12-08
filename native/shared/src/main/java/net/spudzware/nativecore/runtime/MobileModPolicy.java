package net.spudzware.nativecore.runtime;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import net.spudzware.nativecore.ContentPolicy;

/** Client/version/loader metadata is eligibility, not proof of phone or headset gameplay. */
public final class MobileModPolicy {
    private static final long MIB=1024L*1024;
    private static final long RUNTIME_ARCHIVE_LIMIT=128*MIB;
    private static final long NESTED_ENTRY_LIMIT=64*MIB;
    private static final long CONTENT_ENTRY_LIMIT=128*MIB;
    private static final long RUNTIME_EXPANSION_LIMIT=256*MIB;
    private static final long CONTENT_EXPANSION_LIMIT=1024*MIB;
    static final class NativeReviewRequired extends IOException {
        NativeReviewRequired(String message){super(message);}
    }
    private MobileModPolicy() {}
    public static String compatibility(JSONObject item,boolean quest) {
        if("unsupported".equals(item.optString("clientSide")))return "INCOMPATIBLE: server-only project";
        if(quest&&"wGoQDPN5".equals(item.optString("projectId")))return "INCOMPATIBLE: desktop Vivecraft uses desktop VR; use the pinned Quest OpenXR component";
        return "UNKNOWN: exact game/loader/client match; Android/Quest gameplay not verified";
    }
    public static void inspect(File archive)throws Exception {
        RuntimeValidation.at("Vivecraft recursive archive safety inspection",archive);
        if(archive.length()>RUNTIME_ARCHIVE_LIMIT)throw new IOException("Mod archive exceeds limit.");
        try(InputStream in=new FileInputStream(archive)){
            scan(in,0,new long[2],NESTED_ENTRY_LIMIT,RUNTIME_EXPANSION_LIMIT,Long.MAX_VALUE);
        }
    }
    public static void inspectContent(File archive,String name,long deadline)throws Exception {
        if(archive.length()>RuntimeFiles.MAX_ARTIFACT_BYTES)
            throw new IOException(name+" exceeds the 512 MiB mod download limit.");
        try(InputStream in=new FileInputStream(archive)){
            scan(in,0,new long[2],CONTENT_ENTRY_LIMIT,CONTENT_EXPANSION_LIMIT,deadline);
        }catch(NativeReviewRequired blocked){throw new NativeReviewRequired(name+": "+blocked.getMessage());}
        catch(InterruptedIOException cancelled){throw cancelled;}
        catch(IOException invalid){throw new IOException(name+": "+invalid.getMessage(),invalid);}
    }
    private static void scan(InputStream input,int depth,long[] budget,long entryLimit,long expansionLimit,long deadline)throws Exception {
        if(depth>3)throw new IOException("Nested mod depth exceeds limit.");
        byte[] buffer=new byte[16384];
        Set<String> names=new HashSet<>();try(ZipInputStream zip=new ZipInputStream(input)){ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){checkScan(deadline);ContentPolicy.archivePath(entry.getName());if(!names.add(entry.getName())||++budget[1]>20000)throw new IOException("Duplicate path or too many mod entries.");String lower=entry.getName().toLowerCase(Locale.ROOT);
                if(lower.endsWith(".dll")||lower.endsWith(".dylib")||lower.endsWith(".so")||lower.endsWith(".exe"))throw new NativeReviewRequired("INCOMPATIBLE / native review required: mod contains platform binaries ("+entry.getName()+"). Use a reviewed Android/Quest port.");
                File nested=lower.endsWith(".jar")?File.createTempFile("spudzware-native-scan-",".jar"):null;
                long length=0,limit=nested==null?entryLimit:NESTED_ENTRY_LIMIT;int n;
                try{try(OutputStream out=nested==null?null:StorageGuard.output(nested)){
                    while((n=zip.read(buffer))!=-1){checkScan(deadline);length+=n;budget[0]+=n;
                        if(length>limit)throw new IOException("Mod entry exceeds the "+(limit/MIB)+" MiB decompression limit ("+entry.getName()+").");
                        if(budget[0]>expansionLimit)throw new IOException("Mod archive exceeds the "+(expansionLimit/MIB)+" MiB total decompression limit.");
                        if(out!=null)out.write(buffer,0,n);
                    }}
                    if(nested!=null)try(InputStream in=new FileInputStream(nested)){
                        scan(in,depth+1,budget,NESTED_ENTRY_LIMIT,expansionLimit,deadline);
                    }
                }finally{if(nested!=null)java.nio.file.Files.deleteIfExists(nested.toPath());}
            }
        }
    }
    private static void checkScan(long deadline)throws IOException {
        RuntimeValidation.check();
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Mod inspection cancelled.");
        if(deadline!=Long.MAX_VALUE&&System.nanoTime()-deadline>=0)throw new InterruptedIOException("Mod inspection reached its time limit.");
    }
}
