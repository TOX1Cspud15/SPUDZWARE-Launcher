import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Compare direct Vivecraft game references against exact Mojang client class members.
 * Not a launch proof: reflection, injected mixin members and runtime behavior need separate tests.
 */
public final class GameLinkageAudit implements Opcodes {
    record Type(String parent, List<String> interfaces, Set<String> methods, Set<String> fields) {}
    static final Map<String,Type> types = new HashMap<>();
    static boolean member(String owner, String key, boolean method, Set<String> seen) {
        if (!seen.add(owner)) return false;
        Type t = types.get(owner);
        if (t == null) return false;
        if ((method ? t.methods : t.fields).contains(key)) return true;
        if (method && key.startsWith("<init>")) return false;
        if (t.parent != null && member(t.parent, key, method, seen)) return true;
        for (String it : t.interfaces) if (member(it,key,method,seen)) return true;
        return false;
    }
    static void check(Set<String> missing, String from, String owner, String name, String desc, boolean method) {
        if (!owner.startsWith("net/minecraft/") && !owner.startsWith("com/mojang/blaze3d/")) return;
        if (!types.containsKey(owner)) missing.add("CLASS\t"+owner+"\t"+from);
        else if (!member(owner,name+desc,method,new HashSet<>()))
            missing.add((method?"METHOD":"FIELD")+"\t"+owner+"."+name+desc+"\t"+from);
    }
    public static void main(String[] args) throws Exception {
        try (ZipFile game = new ZipFile(args[1])) {
            for (ZipEntry e : Collections.list(game.entries())) if(e.getName().endsWith(".class")) {
                ClassNode c = new ClassNode(); new ClassReader(game.getInputStream(e)).accept(c,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                Set<String> methods=new HashSet<>(),fields=new HashSet<>();
                for(MethodNode m:c.methods) methods.add(m.name+m.desc);
                for(FieldNode f:c.fields) fields.add(f.name+f.desc);
                types.put(c.name,new Type(c.superName,c.interfaces,methods,fields));
            }
        }
        Set<String> missing = new TreeSet<>(); int classes=0;
        try(ZipFile mod=new ZipFile(args[0])) {
            for(ZipEntry e:Collections.list(mod.entries())) if(e.getName().startsWith("org/vivecraft/")&&e.getName().endsWith(".class")) {
                classes++; ClassNode c=new ClassNode();new ClassReader(mod.getInputStream(e)).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                for(MethodNode m:c.methods) for(AbstractInsnNode n:m.instructions) {
                    String from=c.name+"."+m.name;
                    if(n instanceof MethodInsnNode call) check(missing,from,call.owner,call.name,call.desc,true);
                    if(n instanceof FieldInsnNode f) check(missing,from,f.owner,f.name,f.desc,false);
                    if(n instanceof InvokeDynamicInsnNode d) for(Object a:d.bsmArgs) if(a instanceof Handle h)
                        check(missing,from,h.getOwner(),h.getName(),h.getDesc(),h.getTag()>=H_INVOKEVIRTUAL);
                }
            }
        }
        Files.write(Path.of(args[2]),missing);System.out.println("classes="+classes+" unresolved-reference-sites="+missing.size());
    }
}
