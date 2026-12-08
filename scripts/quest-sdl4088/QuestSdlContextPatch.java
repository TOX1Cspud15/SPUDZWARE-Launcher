import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** App-scoped SDL asset overlay. Upstream GL.java retains its BSD license in the JAR/source ZIP. */
public final class QuestSdlContextPatch implements Opcodes {
    public static final String ORIGINAL_SHA="7173e4a5f9ae808c5f53819b2f4733a17539898d5202dbd34d8b4ccd8b6db91a";
    public static final String ENTRY="org/lwjgl/opengl/GL.class";
    public static String sha(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static MethodNode method(ClassNode type){return type.methods.stream().filter(m->m.name.equals("fixPojavGLContext")&&m.desc.equals("()V")).findFirst().orElseThrow();}
    public static byte[] patch(byte[] bytes){return patch(bytes,false);}
    public static byte[] patch(byte[] bytes,boolean phone){
        ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,0);MethodNode fix=method(type);
        long calls=Arrays.stream(fix.instructions.toArray()).filter(i->i instanceof MethodInsnNode m&&m.owner.equals("java/lang/Class")&&m.name.equals("forName")).count();
        if(calls!=1)throw new IllegalStateException("Unexpected upstream context workaround");
        LabelNode original=new LabelNode();InsnList guard=new InsnList();
        guard.add(new LdcInsnNode("ANDROID_LWJGL34"));guard.add(new LdcInsnNode("SPUDZWARE_NATIVE_GENERATION"));
        guard.add(new MethodInsnNode(INVOKESTATIC,"java/lang/System","getenv","(Ljava/lang/String;)Ljava/lang/String;",false));
        guard.add(new MethodInsnNode(INVOKEVIRTUAL,"java/lang/String","equals","(Ljava/lang/Object;)Z",false));
        guard.add(new JumpInsnNode(IFEQ,original));
        if(!phone){guard.add(new LdcInsnNode("spudzware.vr.profile"));
        guard.add(new MethodInsnNode(INVOKESTATIC,"java/lang/System","getProperty","(Ljava/lang/String;)Ljava/lang/String;",false));
        guard.add(new JumpInsnNode(IFNULL,original));}
        // SDL already made the context current. The legacy GLFW bridge does not own it.
        guard.add(new InsnNode(RETURN));guard.add(original);guard.add(new FrameNode(F_SAME,0,null,0,null));
        fix.instructions.insert(guard);ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(writer);return writer.toByteArray();
    }
    /** Execute the actual packaged method in isolation, avoiding Android/native class initialization. */
    public static byte[] probe(byte[] gl){
        ClassNode input=new ClassNode();new ClassReader(gl).accept(input,0);MethodNode m=method(input);m.access=ACC_PUBLIC|ACC_STATIC;
        ClassNode out=new ClassNode();out.version=V17;out.access=ACC_PUBLIC;out.name="ContextProbe";out.superName="java/lang/Object";out.methods.add(m);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);out.accept(writer);return writer.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]),output=Path.of(args[1]);
        boolean phone=args.length==3&&args[2].equals("phone");
        if(args.length>2&&!phone)throw new IllegalArgumentException("Unknown context overlay scope");
        Path input=root.resolve("native/shared/src/main/assets/runtime/lwjgl34/android-lwjgl34.jar");
        byte[] original=Files.readAllBytes(input);if(!sha(original).equals(ORIGINAL_SHA))throw new IllegalStateException("Unreviewed runtime asset");
        Path jar=output.resolve("runtime/lwjgl34/android-lwjgl34.jar");Files.createDirectories(jar.getParent());
        int changed=0;
        try(ZipFile zip=new ZipFile(input.toFile());ZipOutputStream dest=new ZipOutputStream(Files.newOutputStream(jar))){
            for(ZipEntry e:Collections.list(zip.entries())){
                byte[] data=zip.getInputStream(e).readAllBytes();if(e.getName().equals(ENTRY)){data=patch(data,phone);changed++;}
                ZipEntry item=new ZipEntry(e.getName());item.setTime(e.getTime());dest.putNextEntry(item);dest.write(data);dest.closeEntry();
            }
        }
        if(changed!=1)throw new IllegalStateException("Expected exactly one GL class");
        String manifest=Files.readString(root.resolve("native/shared/src/main/assets/spudzware-runtime.json"));
        String oldSize="\"size\": "+original.length;
        if(manifest.split(ORIGINAL_SHA,-1).length!=2||manifest.split(java.util.regex.Pattern.quote(oldSize),-1).length!=2)throw new IllegalStateException("Ambiguous runtime metadata");
        manifest=manifest.replace(ORIGINAL_SHA,sha(Files.readAllBytes(jar))).replace(oldSize,"\"size\": "+Files.size(jar));
        Files.writeString(output.resolve("spudzware-runtime.json"),manifest);
        System.out.println((phone?"Phone":"Quest")+" SDL context overlay: only GL.fixPojavGLContext changed; runtime SHA-256="+sha(Files.readAllBytes(jar)));
    }
}
