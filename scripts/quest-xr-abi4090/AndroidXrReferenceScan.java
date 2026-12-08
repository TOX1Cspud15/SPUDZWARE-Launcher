import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Check all bundled OpenXR Java references into the actual modern LWJGL core. */
public final class AndroidXrReferenceScan {
    static final Map<String,ClassNode> types=new HashMap<>();
    static void read(Path jar,boolean first)throws Exception{
        try(ZipFile z=new ZipFile(jar.toFile())){for(ZipEntry e:Collections.list(z.entries()))if(e.getName().endsWith(".class")&&!e.getName().startsWith("META-INF/")){
            ClassNode c=new ClassNode();new ClassReader(z.getInputStream(e)).accept(c,0);if(first)types.putIfAbsent(c.name,c);else types.put(c.name,c);
        }}
    }
    static boolean method(String owner,String name,String desc,Set<String> seen){
        if(owner==null||!seen.add(owner))return false;
        if(!owner.startsWith("org/lwjgl/")){
            try{Class<?> c=Class.forName(owner.replace('/','.'));
                for(java.lang.reflect.Method m:c.getDeclaredMethods())if(m.getName().equals(name)&&Type.getMethodDescriptor(m).equals(desc))return true;
                for(java.lang.reflect.Method m:c.getMethods())if(m.getName().equals(name)&&Type.getMethodDescriptor(m).equals(desc))return true;
            }catch(ClassNotFoundException ignored){}return false;
        }
        ClassNode c=types.get(owner);if(c==null)return false;
        if(c.methods.stream().anyMatch(m->m.name.equals(name)&&m.desc.equals(desc)))return true;
        if(name.equals("<init>"))return false;
        if(method(c.superName,name,desc,seen))return true;
        for(String i:c.interfaces)if(method(i,name,desc,seen))return true;return false;
    }
    static boolean field(String owner,String name,String desc,Set<String> seen){
        if(owner==null||!seen.add(owner))return false;
        if(!owner.startsWith("org/lwjgl/")){
            try{Class<?> c=Class.forName(owner.replace('/','.'));for(java.lang.reflect.Field f:c.getDeclaredFields())if(f.getName().equals(name)&&Type.getDescriptor(f.getType()).equals(desc))return true;}
            catch(ClassNotFoundException ignored){}return false;
        }
        ClassNode c=types.get(owner);if(c==null)return false;
        if(c.fields.stream().anyMatch(f->f.name.equals(name)&&f.desc.equals(desc)))return true;
        if(field(c.superName,name,desc,seen))return true;
        for(String i:c.interfaces)if(field(i,name,desc,seen))return true;return false;
    }
    public static void main(String[] args)throws Exception{
        read(Path.of(args[0]),true);read(Path.of(args[1]),true);read(Path.of(args[2]),true);
        int checked=0;Set<String> missing=new TreeSet<>();
        for(ClassNode c:types.values())if(c.name.startsWith("org/lwjgl/openxr/"))for(MethodNode m:c.methods)for(AbstractInsnNode i:m.instructions){
            if(i instanceof MethodInsnNode call&&call.owner.startsWith("org/lwjgl/")&&!call.owner.startsWith("org/lwjgl/openxr/")){
                checked++;if(!method(call.owner,call.name,call.desc,new HashSet<>()))missing.add(c.name+" -> method "+call.owner+"."+call.name+call.desc);
            }
            if(i instanceof FieldInsnNode f&&f.owner.startsWith("org/lwjgl/")&&(!f.owner.startsWith("org/lwjgl/openxr/")||f.name.equals("UNSAFE"))){
                checked++;if(!field(f.owner,f.name,f.desc,new HashSet<>()))missing.add(c.name+" -> field "+f.owner+"."+f.name+":"+f.desc);
            }
        }
        for(String line:missing)System.out.println("MISSING "+line);
        System.out.println("RESULT checkedOpenXrCoreMemberReferences="+checked+" missingUniqueReferences="+missing.size());
        if(!missing.isEmpty())System.exit(1);
    }
}
