import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Compare executable methods while excluding compiler line-number/debug metadata. */
public final class MethodHashes {
 public static void main(String[] args)throws Exception{
  ClassNode node=new ClassNode();new ClassReader(Files.readAllBytes(Paths.get(args[0]))).accept(node,ClassReader.SKIP_DEBUG);
  TreeMap<String,String> hashes=new TreeMap<>();
  for(MethodNode method:node.methods){
   ClassWriter out=new ClassWriter(0);out.visit(node.version,Opcodes.ACC_PUBLIC,"Normalized",null,"java/lang/Object",null);method.accept(out);out.visitEnd();
   byte[] digest=MessageDigest.getInstance("SHA-256").digest(out.toByteArray());StringBuilder hex=new StringBuilder();for(byte b:digest)hex.append(String.format("%02x",b&255));
   hashes.put(method.name+method.desc,hex.toString());
  }
  for(Map.Entry<String,String> entry:hashes.entrySet())System.out.println(entry.getKey()+" "+entry.getValue());
 }
}
