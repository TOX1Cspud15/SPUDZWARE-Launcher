import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** Static linkage only: never claims that a Minecraft menu/world was launched. */
public final class PhoneClientAudit {
    record Type(String parent,List<String> interfaces,Set<String> methods,Set<String> fields){}
    static Map<String,Type> types=new HashMap<>();
    static void jdk(Class<?> c){Set<String> m=new HashSet<>(),f=new HashSet<>();for(var x:c.getDeclaredMethods())m.add(x.getName()+org.objectweb.asm.Type.getMethodDescriptor(x));for(var x:c.getDeclaredFields())f.add(x.getName()+org.objectweb.asm.Type.getDescriptor(x.getType()));types.put(c.getName().replace('.','/'),new Type(c.getSuperclass()==null?null:c.getSuperclass().getName().replace('.','/'),List.of(),m,f));}
    static boolean member(String owner,String key,boolean method,Set<String> seen){
        if(!seen.add(owner))return false;Type t=types.get(owner);if(t==null)return false;
        if((method?t.methods:t.fields).contains(key))return true;
        if(method&&key.startsWith("<init>"))return false;
        if(t.parent!=null&&member(t.parent,key,method,seen))return true;
        for(String i:t.interfaces)if(member(i,key,method,seen))return true;return false;
    }
    public static void main(String[] args)throws Exception {
        jdk(Object.class);jdk(Enum.class);
        try(ZipFile bridge=new ZipFile(args[0])){for(ZipEntry e:Collections.list(bridge.entries()))if(e.getName().endsWith(".class")){
            ClassNode c=new ClassNode();new ClassReader(bridge.getInputStream(e)).accept(c,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
            Set<String> methods=new TreeSet<>(),fields=new TreeSet<>();for(MethodNode m:c.methods)methods.add(m.name+m.desc);for(FieldNode f:c.fields)fields.add(f.name+f.desc);types.put(c.name,new Type(c.superName,c.interfaces,methods,fields));
        }}
        Set<String> missing=new TreeSet<>();List<String> api=new ArrayList<>();int classes=0,calls=0;
        Set<String> inspect=Set.of("net/minecraft/client/Minecraft","net/minecraft/client/Camera","net/minecraft/client/renderer/GameRenderer","net/minecraft/client/multiplayer/MultiPlayerGameMode","net/minecraft/client/player/LocalPlayer","net/minecraft/world/entity/player/Player","net/minecraft/world/level/BlockGetter");
        try(ZipFile game=new ZipFile(args[1])){for(ZipEntry e:Collections.list(game.entries()))if(e.getName().endsWith(".class")){
            ClassNode c=new ClassNode();new ClassReader(game.getInputStream(e)).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);classes++;
            if(inspect.contains(c.name)){for(MethodNode m:c.methods)api.add("METHOD\t"+c.name+"\t"+m.name+"\t"+m.desc);for(FieldNode f:c.fields)api.add("FIELD\t"+c.name+"\t"+f.name+"\t"+f.desc);}
            for(MethodNode m:c.methods)for(AbstractInsnNode n:m.instructions){String owner=null,name=null,desc=null;boolean method=false;
                if(n instanceof MethodInsnNode call){owner=call.owner;name=call.name;desc=call.desc;method=true;}
                if(n instanceof FieldInsnNode f){owner=f.owner;name=f.name;desc=f.desc;}
                if(owner==null||!owner.startsWith("org/lwjgl/"))continue;calls++;
                if(!member(owner,name+desc,method,new HashSet<>()))missing.add((method?"METHOD":"FIELD")+"\t"+owner+"\t"+name+desc+"\t"+c.name+"."+m.name);
            }
        }}
        Files.write(Path.of(args[2]+"-missing.tsv"),missing);Files.write(Path.of(args[2]+"-game-api.tsv"),api);
        System.out.println("classes="+classes+" LWJGL_reference_sites="+calls+" unresolved="+missing.size());
    }
}
