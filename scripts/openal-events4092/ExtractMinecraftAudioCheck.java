import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.zip.*;

/** Host-only copy of the real Minecraft query methods; never packaged or installed. */
public final class ExtractMinecraftAudioCheck implements Opcodes {
 public static void main(String[] args)throws Exception{
  String name="com/mojang/blaze3d/audio/CallbackDeviceTracker";ClassNode original=new ClassNode();
  try(ZipFile z=new ZipFile(args[0])){new ClassReader(z.getInputStream(z.getEntry(name+".class"))).accept(original,ClassReader.SKIP_DEBUG);}
  ClassWriter writer=new ClassWriter(0);writer.visit(V17,ACC_PUBLIC,name,null,"java/lang/Object",null);
  writer.visitField(ACC_PUBLIC|ACC_STATIC,"SUBSCRIBED_EVENT_TYPES","[I",null,null).visitEnd();writer.visitField(ACC_PUBLIC|ACC_STATIC,"LOGGER","Lorg/slf4j/Logger;",null,null).visitEnd();writer.visitField(ACC_PUBLIC|ACC_STATIC,"HEX_FORMAT","Ljava/util/HexFormat;",null,null).visitEnd();
  int methods=0;for(MethodNode method:original.methods)if(method.name.equals("isSupported")||method.name.equals("isSupportedForPlaybackDevice")){method.access=ACC_PUBLIC|ACC_STATIC;method.accept(writer);methods++;}writer.visitEnd();if(methods!=2)throw new IllegalStateException("Minecraft audio query changed");
  Path out=Path.of(args[1]).resolve(name+".class");Files.createDirectories(out.getParent());Files.write(out,writer.toByteArray());
 }
}
