import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Restore the legacy Android OpenXR Java field ABI; no native or graphics operations change. */
public final class QuestAndroidXrAbiPatch implements Opcodes {
    public static final String ENTRY="org/lwjgl/system/Pointer$Default.class";
    public static final String MEMORY_ENTRY="org/lwjgl/system/MemoryUtil.class";
    public static String sha(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    public static byte[] patch(byte[] bytes){
        ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,0);
        if(!type.name.equals("org/lwjgl/system/Pointer$Default")||!type.superName.equals("java/lang/Object")||type.fields.stream().anyMatch(f->f.name.equals("UNSAFE")))throw new IllegalStateException("Unexpected modern Pointer ABI");
        if(type.methods.stream().anyMatch(m->m.name.equals("<clinit>")))throw new IllegalStateException("Unreviewed Pointer initialization");
        // Same inherited field and MemoryUtil singleton used by the packaged legacy runtime.
        // Retain modern address/layout/copy behavior; do not restore old object-offset code.
        type.fields.add(new FieldNode(ACC_PROTECTED|ACC_STATIC|ACC_FINAL,"UNSAFE","Lsun/misc/Unsafe;",null,null));
        MethodNode init=new MethodNode(ACC_STATIC,"<clinit>","()V",null,null);
        init.instructions.add(new FieldInsnNode(GETSTATIC,"org/lwjgl/system/MemoryUtil","UNSAFE","Lsun/misc/Unsafe;"));
        init.instructions.add(new FieldInsnNode(PUTSTATIC,type.name,"UNSAFE","Lsun/misc/Unsafe;"));
        init.instructions.add(new InsnNode(RETURN));type.methods.add(init);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(writer);return writer.toByteArray();
    }
    public static byte[] patchMemory(byte[] bytes){
        ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,0);
        if(!type.name.equals("org/lwjgl/system/MemoryUtil")||type.methods.stream().anyMatch(m->m.name.equals("memCopy")&&m.desc.equals("(JJI)V"))||
           type.methods.stream().noneMatch(m->m.name.equals("memCopy")&&m.desc.equals("(JJJ)V")&&(m.access&(ACC_PUBLIC|ACC_STATIC))==(ACC_PUBLIC|ACC_STATIC)))throw new IllegalStateException("Unexpected modern MemoryUtil ABI");
        // Exact legacy overload: widen int to long and delegate to the unchanged modern implementation.
        MethodNode copy=new MethodNode(ACC_PUBLIC|ACC_STATIC,"memCopy","(JJI)V",null,null);
        copy.instructions.add(new VarInsnNode(LLOAD,0));copy.instructions.add(new VarInsnNode(LLOAD,2));copy.instructions.add(new VarInsnNode(ILOAD,4));copy.instructions.add(new InsnNode(I2L));
        copy.instructions.add(new MethodInsnNode(INVOKESTATIC,type.name,"memCopy","(JJJ)V",false));copy.instructions.add(new InsnNode(RETURN));type.methods.add(copy);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(writer);return writer.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        Path assets=Path.of(args[0]),jar=assets.resolve("runtime/lwjgl34/android-lwjgl34.jar"),metadata=assets.resolve("spudzware-runtime.json");
        byte[] original=Files.readAllBytes(jar);String oldPin=sha(original);long oldSize=original.length;
        if(!oldPin.equals("b9d304316b167bf35bb75c32630130811980d2b7e3dc04c83e1bd7d2059d1dee"))throw new IllegalStateException("Unreviewed Quest SDL bridge");
        Path temporary=jar.resolveSibling("android-lwjgl34-xr.partial");int changed=0;
        try(ZipFile source=new ZipFile(jar.toFile());ZipOutputStream dest=new ZipOutputStream(Files.newOutputStream(temporary))){
            for(ZipEntry e:Collections.list(source.entries())){
                byte[] data=source.getInputStream(e).readAllBytes();if(e.getName().equals(ENTRY)){data=patch(data);changed++;}
                if(e.getName().equals(MEMORY_ENTRY)){data=patchMemory(data);changed++;}
                ZipEntry item=new ZipEntry(e.getName());item.setTime(e.getTime());dest.putNextEntry(item);dest.write(data);dest.closeEntry();
            }
        }
        if(changed!=2)throw new IllegalStateException("Expected exactly the Pointer and MemoryUtil classes");
        byte[] fixed=Files.readAllBytes(temporary);String manifest=Files.readString(metadata);
        String sizePattern="\"size\"\\s*:\\s*"+oldSize+"(?=\\s*[,}])";
        if(manifest.split(oldPin,-1).length!=2||manifest.split(sizePattern,-1).length!=2)throw new IllegalStateException("Ambiguous managed Java pin");
        manifest=manifest.replace(oldPin,sha(fixed)).replaceFirst(sizePattern,"\"size\": "+fixed.length);
        Files.move(temporary,jar,StandardCopyOption.REPLACE_EXISTING);Files.writeString(metadata,manifest);
        System.out.println("Quest Android OpenXR ABI restored; only Pointer$Default field and MemoryUtil forwarding overload added; bridge SHA-256="+sha(fixed));
    }
}
