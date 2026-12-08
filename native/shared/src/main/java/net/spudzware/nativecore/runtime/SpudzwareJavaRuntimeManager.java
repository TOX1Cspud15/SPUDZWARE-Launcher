package net.spudzware.nativecore.runtime;

import org.json.*;
import org.apache.commons.compress.archivers.tar.*;
import org.tukaani.xz.XZInputStream;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Android Bionic JREs coexist by major, ABI and artifact pin; no desktop JVM substitution. */
public final class SpudzwareJavaRuntimeManager {
    public boolean reused;
    private final File root;
    public SpudzwareJavaRuntimeManager(File root){this.root=root;}
    public File install(JSONObject artifact,RuntimeFiles files,long deadline)throws Exception {
        int major=artifact.getInt("majorVersion");String abi=artifact.getString("abi"),pin=artifact.getString("checksum");
        File home=RuntimeFiles.safe(root,"java"+major+"-"+abi+"-"+pin.substring(0,16));File backup=new File(home+".previous");if(!home.exists()&&backup.exists())RuntimeFiles.move(backup,home);File receipt=new File(home,"spudzware-java-receipt.json");
        if(home.isDirectory())try{verify(home,major,abi,pin,deadline);reused=true;return home;}catch(Exception e){files.check(deadline);}
        File archive=files.fetch(artifact,deadline);File staging=new File(home+".partial");delete(staging);staging.mkdirs();
        try {extract(archive,staging,artifact.getString("url").endsWith(".zip"),files,deadline);File release=find(staging,"release"),jvm=find(staging,"libjvm.so");if(release==null||jvm==null)throw new IOException("Java runtime is incomplete.");
            File actual=release.getParentFile();validate(actual,major,abi);JSONObject stamp=new JSONObject().put("majorVersion",major).put("abi",abi).put("artifactSha256",pin);JSONArray entries=new JSONArray();
            for(File f:all(actual)){files.check(deadline);if(f.isFile())entries.put(new JSONObject().put("path",RuntimeFiles.relative(actual,f)).put("size",f.length()).put("sha256",RuntimeFiles.sha256(f,deadline)));}
            stamp.put("files",entries);RuntimeFiles.write(new File(actual,"spudzware-java-receipt.json"),stamp);
            // Repair this same immutable JRE in place, copying only missing/corrupt files.
            // Other installed Java generations and user game directories are never touched.
            if(home.isDirectory()){
                for(File f:all(actual)){files.check(deadline);if(!f.isFile())continue;String relative=RuntimeFiles.relative(actual,f);File target=RuntimeFiles.safe(home,relative);
                    if(!target.isFile()||target.length()!=f.length()||!RuntimeFiles.sha256(target,deadline).equals(RuntimeFiles.sha256(f,deadline)))RuntimeFiles.copy(f,target);
                }
                verify(home,major,abi,pin,deadline);return home;
            }
            // Only this pin's app-managed JRE directory can be repaired. Worlds/configs are elsewhere.
            verify(actual,major,abi,pin,deadline);files.check(deadline);delete(backup);boolean moved=false;if(home.exists()){RuntimeFiles.move(home,backup);moved=true;}try{RuntimeFiles.move(actual,home);}catch(Exception failure){if(moved)RuntimeFiles.move(backup,home);throw failure;}delete(backup);if(!actual.equals(staging))delete(staging);return home;
        } finally {delete(staging);}
    }
    public static void verify(File home,int major,String abi,String pin,long deadline)throws Exception {validate(home,major,abi);JSONObject receipt=RuntimeFiles.object(new File(home,"spudzware-java-receipt.json"));if(receipt.getInt("majorVersion")!=major||!receipt.getString("abi").equals(abi)||!receipt.getString("artifactSha256").equals(pin))throw new IOException("Java receipt does not match selected runtime.");JSONArray files=receipt.getJSONArray("files");if(files.length()==0||files.length()>6000)throw new IOException("Invalid Java receipt.");for(int i=0;i<files.length();i++){JSONObject a=files.getJSONObject(i);File f=RuntimeFiles.safe(home,a.getString("path"));if(!f.isFile()||f.length()!=a.getLong("size")||!RuntimeFiles.sha256(f,deadline).equals(a.getString("sha256")))throw new IOException("Managed Java component needs repair: "+f.getAbsolutePath());}}
    public static void validate(File home,int major,String abi)throws Exception {File release=new File(home,"release"),jvm=find(home,"libjvm.so"),jli=find(home,"libjli.so");if(!release.isFile()||release.length()>65536||jvm==null||jli==null||!elf(jvm,abi)||!elf(jli,abi))throw new IOException("Wrong Java native architecture.");Properties p=new Properties();try(Reader in=new InputStreamReader(new FileInputStream(release),StandardCharsets.UTF_8)){p.load(in);}String v=p.getProperty("JAVA_VERSION","").replace("\"","");int detected;try{detected=v.startsWith("1.")?Integer.parseInt(v.split("\\.")[1]):Integer.parseInt(v.split("[.\\-+]")[0]);}catch(Exception e){throw new IOException("Java version unavailable.");}if(detected!=major)throw new IOException("Java major does not match Minecraft requirements.");}
    public static boolean elf(File file,String abi)throws IOException {byte[] b=new byte[20];try(InputStream in=new FileInputStream(file)){if(in.read(b)!=b.length)return false;}int machine=(b[18]&255)|((b[19]&255)<<8);return b[0]==127&&b[1]=='E'&&b[2]=='L'&&b[3]=='F'&&b[4]==2&&b[5]==1&&machine==(abi.equals("arm64-v8a")?183:abi.equals("x86_64")?62:-1);}
    public static File find(File root,String name)throws IOException {for(File f:all(root))if(f.isFile()&&f.getName().equals(name))return f;return null;}
    private static List<File> all(File root)throws IOException {List<File> out=new ArrayList<>();ArrayDeque<File> todo=new ArrayDeque<>();todo.add(root);while(!todo.isEmpty()){RuntimeValidation.check();File d=todo.remove();File[] children=d.listFiles();if(children==null){if(d.isDirectory())throw new IOException("Cannot read Java runtime directory: "+d.getAbsolutePath());continue;}for(File f:children){RuntimeValidation.check();if(Files.isSymbolicLink(f.toPath()))throw new IOException("Unexpected Java filesystem link.");out.add(f);if(out.size()>6000)throw new IOException("Java file count exceeds limit.");if(f.isDirectory())todo.add(f);}}return out;}
    private static void extract(File archive,File root,boolean zip,RuntimeFiles files,long deadline)throws Exception {
        long[] total={0};int count=0;LinkedHashMap<File,File> links=new LinkedHashMap<>();
        if(zip){try(ZipInputStream in=new ZipInputStream(new FileInputStream(archive))){ZipEntry e;while((e=in.getNextEntry())!=null){files.check(deadline);if(++count>6000)throw new IOException("Java archive count exceeds limit.");File target=RuntimeFiles.safe(root,e.getName());if(e.isDirectory())target.mkdirs();else writeEntry(in,target,total,files,deadline);}}}
        else try(TarArchiveInputStream in=new TarArchiveInputStream(new XZInputStream(new FileInputStream(archive)))){TarArchiveEntry e;while((e=in.getNextEntry())!=null){files.check(deadline);if(++count>6000)throw new IOException("Java archive count exceeds limit.");String name=e.getName();while(name.startsWith("./"))name=name.substring(2);if(name.isEmpty())continue;File target=RuntimeFiles.safe(root,name);
            if(e.isDirectory())target.mkdirs();else if(e.isSymbolicLink()||e.isLink()){String link=e.getLinkName();if(new File(link).isAbsolute())throw new IOException("External Java link.");File source=e.isLink()?RuntimeFiles.safe(root,link):new File(target.getParentFile(),link).getCanonicalFile();if(!source.getPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException("Java link escapes runtime.");links.put(target,source);}else if(e.isFile()){writeEntry(in,target,total,files,deadline);if((e.getMode()&0111)!=0)target.setExecutable(true,true);}else throw new IOException("Unsupported Java archive entry.");}}
        // Java 8 man/ja is a directory symlink; modern JRE legal entries are file links.
        // Materialize internal links, resolving chains after regular entries, without real symlinks.
        for(int pass=0;!links.isEmpty()&&pass<=count;pass++){boolean changed=false;Iterator<Map.Entry<File,File>> it=links.entrySet().iterator();while(it.hasNext()){files.check(deadline);Map.Entry<File,File> e=it.next();File source=e.getValue(),target=e.getKey();if(!source.exists()||links.containsKey(source))continue;if(source.equals(target)||target.getPath().startsWith(source.getPath()+File.separator))throw new IOException("Recursive Java directory link.");copyLink(source,target,total,files,deadline);it.remove();changed=true;}if(!changed)break;}
        if(!links.isEmpty())throw new IOException("Dangling or cyclic Java archive link.");
    }
    private static void writeEntry(InputStream in,File target,long[] total,RuntimeFiles files,long deadline)throws Exception {target.getParentFile().mkdirs();try(OutputStream out=StorageGuard.output(target)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){files.check(deadline);total[0]+=n;if(total[0]>768L*1024*1024)throw new IOException("Java extraction budget exceeded.");out.write(b,0,n);}}}
    private static void copyLink(File source,File target,long[] total,RuntimeFiles files,long deadline)throws Exception {if(source.isDirectory()){target.mkdirs();for(File f:all(source)){files.check(deadline);File t=RuntimeFiles.safe(target,RuntimeFiles.relative(source,f));if(f.isDirectory())t.mkdirs();else try(InputStream in=new FileInputStream(f)){writeEntry(in,t,total,files,deadline);}}}else try(InputStream in=new FileInputStream(source)){writeEntry(in,target,total,files,deadline);}}
    private static void delete(File root)throws IOException {if(!root.exists())return;try(java.util.stream.Stream<Path> paths=Files.walk(root.toPath())){for(Path p:(Iterable<Path>)paths.sorted(Comparator.reverseOrder())::iterator)Files.deleteIfExists(p);}}
}
