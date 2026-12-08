import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.lang.reflect.*;
import java.net.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Execute the real extra-binding accessor bytecode with the real Pointer superclass.
 * Only MemoryUtil's singleton initialization is supplied by a host fixture (no Android JNI).
 * This verifies the observed field linkage and native-memory accesses, not an XR session.
 */
public final class AndroidXrAbiProbe implements Opcodes {
    public static sun.misc.Unsafe unsafe()throws Exception{
        Field f=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);return (sun.misc.Unsafe)f.get(null);
    }
    static ClassNode type(byte[] b){ClassNode c=new ClassNode();new ClassReader(b).accept(c,0);return c;}
    static byte[] bytes(ClassNode c){ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);return w.toByteArray();}
    static byte[] fixture(){
        ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);w.visit(V17,ACC_PUBLIC,"org/lwjgl/system/MemoryUtil",null,"java/lang/Object",null);
        w.visitField(ACC_STATIC|ACC_FINAL,"UNSAFE","Lsun/misc/Unsafe;",null,null).visitEnd();
        MethodVisitor m=w.visitMethod(ACC_STATIC,"<clinit>","()V",null,null);m.visitCode();
        m.visitMethodInsn(INVOKESTATIC,"AndroidXrAbiProbe","unsafe","()Lsun/misc/Unsafe;",false);
        m.visitFieldInsn(PUTSTATIC,"org/lwjgl/system/MemoryUtil","UNSAFE","Lsun/misc/Unsafe;");m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();w.visitEnd();return w.toByteArray();
    }
    static class Loader extends URLClassLoader{
        final Map<String,byte[]> probes;
        Loader(Path jar,Map<String,byte[]> probes)throws Exception{super(new URL[]{jar.toUri().toURL()},AndroidXrAbiProbe.class.getClassLoader());this.probes=probes;}
        protected Class<?> findClass(String name)throws ClassNotFoundException{byte[] b=probes.get(name);return b==null?super.findClass(name):defineClass(name,b,0,b.length);}
    }
    static boolean hasUnsafe(MethodNode m){return Arrays.stream(m.instructions.toArray()).anyMatch(i->i instanceof FieldInsnNode f&&f.name.equals("UNSAFE"));}
    static byte[] probe(ClassNode original){
        ClassNode c=new ClassNode();c.version=V17;c.access=ACC_PUBLIC;c.name=original.name;c.superName="org/lwjgl/system/Pointer$Default";
        Set<String> offsets=new LinkedHashSet<>();
        for(MethodNode m:original.methods)if(hasUnsafe(m)){
            c.methods.add(m);
            for(AbstractInsnNode i:m.instructions)if(i instanceof FieldInsnNode f&&f.owner.equals(c.name)&&!f.name.equals("UNSAFE")){
                if(!f.desc.equals("I"))throw new AssertionError("Unreviewed offset field "+f.name);offsets.add(f.name);
            }
        }
        int offset=0;for(String name:offsets){c.fields.add(new FieldNode(ACC_PUBLIC|ACC_STATIC|ACC_FINAL,name,"I",null,offset));offset+=8;}
        return bytes(c);
    }
    static void require(boolean x,String message){if(!x)throw new AssertionError(message);}
    static Field inherited(Class<?> c,String n)throws Exception{for(;c!=null;c=c.getSuperclass())try{return c.getDeclaredField(n);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(n);}
    public static void main(String[] args)throws Exception{
        Path before=Path.of(args[0]),after=Path.of(args[1]),extras=Path.of(args[2]);
        int changed=0;try(ZipFile a=new ZipFile(before.toFile());ZipFile b=new ZipFile(after.toFile())){
            require(a.size()==b.size(),"Jar entry count changed");
            for(ZipEntry e:Collections.list(a.entries())){
                byte[] x=a.getInputStream(e).readAllBytes(),y=b.getInputStream(b.getEntry(e.getName())).readAllBytes();
                if(!Arrays.equals(x,y)){
                    require(Set.of(QuestAndroidXrAbiPatch.ENTRY,QuestAndroidXrAbiPatch.MEMORY_ENTRY).contains(e.getName()),"Unrelated class changed: "+e.getName());changed++;
                    ClassNode old=type(x),now=type(y);
                    if(e.getName().equals(QuestAndroidXrAbiPatch.ENTRY)){
                        require(now.fields.removeIf(f->f.name.equals("UNSAFE")),"Missing restored field");require(now.methods.removeIf(m->m.name.equals("<clinit>")),"Missing field initialization");
                    }else require(now.methods.removeIf(m->m.name.equals("memCopy")&&m.desc.equals("(JJI)V")),"Missing forwarding overload");
                    require(Arrays.equals(bytes(old),bytes(now)),"Existing core operations changed");
                }
            }
        }require(changed==2,"Wrong changed class count");
        Map<String,byte[]> probes=new HashMap<>();probes.put("org.lwjgl.system.MemoryUtil",fixture());
        List<ClassNode> types=new ArrayList<>();try(ZipFile z=new ZipFile(extras.toFile())){
            for(ZipEntry e:Collections.list(z.entries()))if(e.getName().endsWith(".class")){
                ClassNode c=type(z.getInputStream(e).readAllBytes());if(c.methods.stream().anyMatch(AndroidXrAbiProbe::hasUnsafe)){types.add(c);probes.put(c.name.replace('/','.'),probe(c));}
            }
        }require(types.size()==5,"Expected five Android OpenXR struct classes");
        int reproduced=0,roundTrips=0;
        try(Loader old=new Loader(before,probes);Loader fixed=new Loader(after,probes)){
            for(ClassNode c:types){
                String name=c.name.replace('/','.');Class<?> a=Class.forName(name,true,old),b=Class.forName(name,true,fixed);
                Field field=inherited(b,"UNSAFE");require(field.getDeclaringClass().getName().equals("org.lwjgl.system.Pointer$Default"),"Wrong field owner");
                require(Modifier.isProtected(field.getModifiers())&&Modifier.isStatic(field.getModifiers())&&Modifier.isFinal(field.getModifiers()),"Changed legacy field contract");
                for(MethodNode m:c.methods)if(hasUnsafe(m)&&(m.desc.equals("(JI)V")||m.desc.equals("(JJ)V"))){
                    Class<?> value=m.desc.equals("(JI)V")?int.class:long.class;long address=unsafe().allocateMemory(64);
                    try{
                        Object expected=value==int.class?(Object)Integer.valueOf(0x12345678):Long.valueOf(0x1234567811223344L);
                        try{a.getMethod(m.name,long.class,value).invoke(null,address,expected);throw new AssertionError("Old binding unexpectedly linked");}
                        catch(InvocationTargetException failure){require(failure.getCause() instanceof NoSuchFieldError,"Wrong original failure: "+failure.getCause());reproduced++;}
                        b.getMethod(m.name,long.class,value).invoke(null,address,expected);
                        Object actual=b.getMethod(m.name,long.class).invoke(null,address);require(expected.equals(actual),name+"."+m.name+" native-memory mismatch");roundTrips++;
                        System.out.println("PASS original NoSuchFieldError -> fixed memory round-trip "+name+"."+m.name);
                    }finally{unsafe().freeMemory(address);}
                }
            }
        }
        require(reproduced==7&&roundTrips==7,"Expected all seven Unsafe getter/setter pairs");
        System.out.println("RESULT classes=5 originalFieldFailures="+reproduced+" fixedNativeMemoryRoundTrips="+roundTrips+" existingPointerOperationsUnchanged=true");
    }
}
