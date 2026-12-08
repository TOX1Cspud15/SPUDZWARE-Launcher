import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Phone-only, read-only input context hook. GL/EGL/SDL ownership and all original method bodies remain intact. */
public final class PhoneTouchAssetPatch {
    static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    static byte[] patch(byte[] bytes,String name,String descriptor){
        ClassNode node=new ClassNode();new ClassReader(bytes).accept(node,0);int changed=0;
        for(MethodNode m:node.methods)if(m.name.equals(name)&&m.desc.equals(descriptor)){
            if((m.access&Opcodes.ACC_NATIVE)!=0)throw new IllegalStateException("Not a Java input polling method");
            m.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/spudzware/input/PhoneTouchContext","poll","()V",false));changed++;
        }
        if(changed!=1)throw new IllegalStateException("Input polling entry is ambiguous: "+name);
        ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(out);return out.toByteArray();
    }
    static byte[] jar(byte[] source,Map<String,byte[]> helpers,boolean modern)throws Exception{
        var bytes=new java.io.ByteArrayOutputStream();int count=0;
        try(var in=new ZipInputStream(new java.io.ByteArrayInputStream(source));var out=new ZipOutputStream(bytes)){
            ZipEntry e;while((e=in.getNextEntry())!=null){byte[] data=in.readAllBytes();
                if(e.getName().equals(modern?"org/lwjgl/sdl/SDLEvents.class":"org/lwjgl/glfw/GLFW.class")){
                    data=patch(data,modern?"SDL_PollEvent":"glfwPollEvents",modern?"(Lorg/lwjgl/sdl/SDL_Event;)Z":"()V");count++;
                }
                ZipEntry entry=new ZipEntry(e.getName());entry.setTime(e.getTime());out.putNextEntry(entry);out.write(data);out.closeEntry();
            }
            for(var helper:helpers.entrySet()){ZipEntry entry=new ZipEntry(helper.getKey());entry.setTime(0);out.putNextEntry(entry);out.write(helper.getValue());out.closeEntry();}
        }
        if(count!=1)throw new IllegalStateException("Missing input polling class");return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]),assets=Path.of(args[1]),classes=Path.of(args[2]);
        Map<String,byte[]> helpers=new TreeMap<>();try(var files=Files.walk(classes)){for(Path file:files.filter(p->p.toString().endsWith(".class")).toList())helpers.put(classes.relativize(file).toString().replace('\\','/'),Files.readAllBytes(file));}
        String manifest=Files.readString(assets.resolve("spudzware-runtime.json"));
        for(boolean modern:new boolean[]{true,false}){
            String path=modern?"runtime/lwjgl34/android-lwjgl34.jar":"runtime/lwjgl-glfw-classes.jar";
            Path target=assets.resolve(path);byte[] old=Files.readAllBytes(modern?target:root.resolve("native/shared/src/main/assets/"+path));
            byte[] next=jar(old,helpers,modern);String pin=sha(old);
            if(manifest.split(pin,-1).length!=2)throw new IllegalStateException("Ambiguous phone input asset pin");
            // Sizes are replaced only within the artifact object owning this exact pin.
            int at=manifest.indexOf(pin),start=manifest.lastIndexOf('{',at),end=manifest.indexOf('}',at);
            String entry=manifest.substring(start,end+1).replace(pin,sha(next)).replaceAll("\"size\"\\s*:\\s*"+old.length,"\"size\": "+next.length);
            manifest=manifest.substring(0,start)+entry+manifest.substring(end+1);
            Files.createDirectories(target.getParent());Files.write(target,next);
        }
        Files.writeString(assets.resolve("spudzware-runtime.json"),manifest);
        System.out.println("Phone touch context: input polling only, both Java generations; native graphics unchanged");
    }
}
