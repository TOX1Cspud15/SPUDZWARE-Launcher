import org.objectweb.asm.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
/** Rebuild a class excluding source line tables; retain code, fields and enclosing metadata. */
public final class NormalizeClass {
 public static void main(String[] args)throws Exception {
  ClassWriter out=new ClassWriter(0);new ClassReader(Files.readAllBytes(Path.of(args[0]))).accept(out,ClassReader.SKIP_DEBUG);
  System.out.println(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(out.toByteArray())));
 }
}
