import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** Phone GLFW polling, known camera name, and proven optional audio-query fallback. */
public final class PhoneVersionBridgePatch implements Opcodes {
    static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    static byte[] glfw(byte[] source){
        ClassNode c=new ClassNode();new ClassReader(source).accept(c,0);int methods=0;
        for(MethodNode m:c.methods)if(m.name.equals("glfwPollEvents")&&m.desc.equals("()V")){
            if((m.access&ACC_NATIVE)!=0)throw new IllegalStateException("GLFW polling must retain its Java implementation");
            for(AbstractInsnNode i:m.instructions)if(i instanceof MethodInsnNode x&&x.owner.equals("net/spudzware/input/PhoneTouchContext"))throw new IllegalStateException("Phone GLFW context already hooked");
            m.instructions.insert(new MethodInsnNode(INVOKESTATIC,"net/spudzware/input/PhoneTouchContext","poll","()V",false));methods++;
        }
        if(methods!=1)throw new IllegalStateException("Ambiguous GLFW polling entry");ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(out);return out.toByteArray();
    }
    static byte[] camera(byte[] source){
        ClassNode c=new ClassNode();new ClassReader(source).accept(c,0);int changes=0;
        for(MethodNode m:c.methods)for(AbstractInsnNode i:m.instructions)if(i instanceof LdcInsnNode v&&"mainCamera".equals(v.cst)){v.cst="getMainCamera";changes++;}
        if(changes!=2)throw new IllegalStateException("Expected exactly two reviewed camera method names");ClassWriter out=new ClassWriter(0);c.accept(out);return out.toByteArray();
    }
    public static void main(String[] args)throws Exception {
        Path base=Path.of(args[0]),target=Path.of(args[1]);boolean oldCamera=args[2].equals("26.1");
        byte[] original=Files.readAllBytes(base);if(!sha(original).equals("f090ca6067b172b58469814b53cc4ca5724121f313589a5b808aa87cd169583a"))throw new IllegalStateException("Phone baseline bridge changed");
        Files.createDirectories(target.getParent());Set<String> changed=new TreeSet<>();
        try(ZipFile zip=new ZipFile(base.toFile());ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(target))){
            for(ZipEntry e:Collections.list(zip.entries())){byte[] bytes=zip.getInputStream(e).readAllBytes();
                if(e.getName().equals("org/lwjgl/glfw/GLFW.class")){bytes=glfw(bytes);changed.add(e.getName());}
                if(oldCamera&&e.getName().equals("net/spudzware/input/PhoneTouchActions.class")){bytes=camera(bytes);changed.add(e.getName());}
                if(oldCamera&&e.getName().equals(OpenAlEventsPatch.ENTRY)){bytes=OpenAlEventsPatch.patch(bytes);changed.add(e.getName());}
                ZipEntry n=new ZipEntry(e.getName());n.setTime(e.getTime());out.putNextEntry(n);out.write(bytes);out.closeEntry();
            }
        }
        if(changed.size()!=(oldCamera?3:1))throw new IllegalStateException("Missing reviewed bridge classes");System.out.println(target+" sha256="+sha(Files.readAllBytes(target))+" changed="+changed);
    }
}
