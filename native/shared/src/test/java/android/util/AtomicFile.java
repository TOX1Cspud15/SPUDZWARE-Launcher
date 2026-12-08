package android.util;
import java.io.*;
import java.nio.file.*;
/** Host filesystem adapter for the Android AtomicFile boundary. Never packaged in an APK. */
public final class AtomicFile {
 private final File file,backup;
 public AtomicFile(File file){this.file=file;backup=new File(file+".bak");}
 public File getBaseFile(){return file;}
 public byte[] readFully()throws IOException{if(backup.exists()){file.delete();Files.move(backup.toPath(),file.toPath());}return Files.readAllBytes(file.toPath());}
 public FileOutputStream startWrite()throws IOException{file.getParentFile().mkdirs();if(file.exists()){if(backup.exists())file.delete();else Files.move(file.toPath(),backup.toPath());}return new FileOutputStream(file);}
 public void finishWrite(FileOutputStream out)throws IOException{out.getFD().sync();out.close();Files.deleteIfExists(backup.toPath());}
 public void failWrite(FileOutputStream out)throws IOException{out.close();Files.deleteIfExists(file.toPath());if(backup.exists())Files.move(backup.toPath(),file.toPath());}
 public void delete(){file.delete();backup.delete();}
}
