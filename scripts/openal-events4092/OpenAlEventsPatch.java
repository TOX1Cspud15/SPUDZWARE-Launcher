import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Only the unsupported optional audio-event query gains a null-function fallback. */
public final class OpenAlEventsPatch implements Opcodes {
 public static final String ENTRY="org/lwjgl/openal/SOFTSystemEvents.class";
 public static String sha(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
 public static byte[] patch(byte[] bytes){
  ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,ClassReader.EXPAND_FRAMES);
  MethodNode query=type.methods.stream().filter(m->m.name.equals("alcEventIsSupportedSOFT")&&m.desc.equals("(II)I")).findFirst().orElseThrow();
  AbstractInsnNode slot=null;int count=0;
  for(AbstractInsnNode n:query.instructions){if(n instanceof VarInsnNode&&n.getOpcode()==LSTORE&&((VarInsnNode)n).var==2){slot=n;count++;}}
  if(count!=1||!type.name.equals("org/lwjgl/openal/SOFTSystemEvents"))throw new IllegalStateException("Unreviewed OpenAL query bytecode");
  // A missing optional query cannot report event support. Keep real nonzero calls unchanged.
  LabelNode present=new LabelNode();InsnList guard=new InsnList();guard.add(new VarInsnNode(LLOAD,2));guard.add(new InsnNode(LCONST_0));guard.add(new InsnNode(LCMP));guard.add(new JumpInsnNode(IFNE,present));guard.add(new FieldInsnNode(GETSTATIC,"java/lang/System","err","Ljava/io/PrintStream;"));guard.add(new LdcInsnNode("SPUDZWARE-AUDIO: optional OpenAL system events unavailable; report unsupported"));guard.add(new MethodInsnNode(INVOKEVIRTUAL,"java/io/PrintStream","println","(Ljava/lang/String;)V",false));guard.add(new IntInsnNode(SIPUSH,0x19DA));guard.add(new InsnNode(IRETURN));guard.add(present);guard.add(new FrameNode(F_NEW,3,new Object[]{INTEGER,INTEGER,LONG},0,null));query.instructions.insert(slot,guard);
  ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(writer);return writer.toByteArray();
 }
 public static void main(String[] args)throws Exception{
  Path assets=Path.of(args[0]),original=assets.resolve("runtime/lwjgl34/android-lwjgl34.jar"),target=assets.resolve("runtime/lwjgl34/compat/26.1.2-openal-events.jar");byte[] raw=Files.readAllBytes(original);
  if(!sha(raw).equals("988016b524f7f4fed3e44b75f8fa6d1e6e236ce35162d2de4cec500d58a65e79"))throw new IllegalStateException("Working 4090 bridge differs");Files.createDirectories(target.getParent());int changed=0;
  try(ZipFile source=new ZipFile(original.toFile());ZipOutputStream dest=new ZipOutputStream(Files.newOutputStream(target))){
   for(ZipEntry e:Collections.list(source.entries())){byte[] data=source.getInputStream(e).readAllBytes();if(e.getName().equals(ENTRY)){data=patch(data);changed++;}ZipEntry item=new ZipEntry(e.getName());item.setTime(e.getTime());dest.putNextEntry(item);dest.write(data);dest.closeEntry();}
  }
  if(changed!=1)throw new IllegalStateException("Expected one optional OpenAL query class");byte[] fixed=Files.readAllBytes(target);
  Files.writeString(assets.resolve("quest-openal-events-pin.json"),"{\"asset\":\"runtime/lwjgl34/compat/26.1.2-openal-events.jar\",\"checksum\":\""+sha(fixed)+"\",\"size\":"+fixed.length+",\"replacesAsset\":\"runtime/lwjgl34/android-lwjgl34.jar\",\"minecraftVersion\":\"26.1.2\",\"windowSystem\":\"GLFW\"}");
  System.out.println("Version-scoped optional audio-query fallback: "+sha(fixed)+"; original bridge unchanged");
 }
}
