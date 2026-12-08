package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import static org.junit.Assert.*;
import static org.objectweb.asm.Opcodes.*;

/** Executes the pinned provider's real session handler and installed frame guards.
 * XR calls are explicit host doubles; frame bodies count submissions, not GPU work.
 * This is JVM/state-machine evidence, not a headset or Minecraft gameplay test. */
public class QuestSessionFrames4138Test {
    static final String P = "org/vivecraft/client_vr/provider/openxr/MCOpenXR";
    static final String R = "org/vivecraft/client_vr/provider/openxr/OpenXRStereoRenderer";
    static final String E = "org/lwjgl/openxr/XrEventDataSessionStateChanged";
    static final String S = "org/lwjgl/openxr/XrSession";
    static final String B = "org/lwjgl/openxr/XrSessionBeginInfo";
    static final String M = "org/lwjgl/system/MemoryStack";
    static final String X = "org/lwjgl/openxr/XR10";
    @ClassRule public static TemporaryFolder temp = new TemporaryFolder(new File(System.getProperty("spudzware.project.root"),"Build/quest-fresh4138"));
    private static File pinnedPort;
    private static File sourceFile,portCache;
    private static JSONObject artifact,contract;

    private File port() throws Exception {
        if(pinnedPort!=null)return pinnedPort;
        File root = new File(System.getProperty("spudzware.project.root"));
        File assets = new File(root,"Build/quest-surface4137/baseline/assets");
        JSONArray components = RuntimeFiles.object(new File(assets,"quest-vivecraft-components.json")).getJSONArray("components");
        for (int i=0;i<components.length();i++) {
            JSONObject row=components.getJSONObject(i), a=row.getJSONObject("artifact");
            if (!a.optString("asset").endsWith("vivecraft-26.3-1.3.17-spudzware-android1-fabric.jar")) continue;
            File original=new File(assets,a.getString("asset"));
            File cache=temp.newFolder(); long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
            sourceFile=original;portCache=cache;artifact=a;contract=row.getJSONObject("adapterContract");
            File first=VrArchivePort.install(original,cache,a,row.getJSONObject("adapterContract"),deadline);
            byte[] bytes=Files.readAllBytes(first.toPath());
            assertEquals(first,VrArchivePort.install(original,cache,a,row.getJSONObject("adapterContract"),deadline));
            assertArrayEquals("Cached installation must retain the checked bytes",bytes,Files.readAllBytes(first.toPath()));
            pinnedPort=first;return first;
        }
        throw new AssertionError("Pinned 26.3 Fabric component missing");
    }

    @Test public void synchronizedSessionKeepsBothFrameGuardsOpen() throws Exception {
        Fixture f=new Fixture(port()); f.state(2); f.frame(); f.state(3); f.frame();
        assertEquals("SYNCHRONIZED still needs provider frames",2,f.providerFrames());
        assertEquals("SYNCHRONIZED still needs compositor submissions",2,f.rendererFrames());
        assertFalse("Visibility must retain its original meaning",f.active());
    }
    @Test public void startupCanSynchronizeBeforeItsFirstFrame() throws Exception {
        Fixture f=new Fixture(port()); f.state(2); f.state(3); f.frame();
        assertEquals("Do not deadlock a slow fresh startup",1,f.providerFrames());
        assertEquals(1,f.rendererFrames());
    }
    @Test public void stoppingDoesNotSubmitOrReactivateUntilNewBegin() throws Exception {
        Fixture f=new Fixture(port()); f.state(2); f.state(5); f.frame();
        f.state(6); f.frame(); assertFalse(f.active());
        assertEquals(1,f.providerFrames()); assertEquals(1,f.rendererFrames());
        f.state(2); f.state(3); f.frame(); assertEquals(2,f.providerFrames()); assertEquals(2,f.rendererFrames());
    }
    @Test public void neverBegunAndIdleSessionsCannotSubmitFrames() throws Exception {
        Fixture f=new Fixture(port()); f.frame(); f.state(1); f.frame();
        assertEquals(0,f.providerFrames()); assertEquals(0,f.rendererFrames());
    }
    @Test public void failedBeginDoesNotEnableFrames() throws Exception {
        Fixture f=new Fixture(port()); f.xr.getField("beginResult").setInt(null,-1);
        f.state(2); f.frame(); assertEquals(0,f.providerFrames()); assertEquals(0,f.rendererFrames());
    }
    @Test public void lossAndExitStopFramesEvenWhileVisibilityFlagWasTrue() throws Exception {
        for (int state:new int[]{7,8}) {
            Fixture f=new Fixture(port()); f.state(2); f.state(5); f.frame(); f.state(state); f.frame();
            assertEquals("terminal state "+state,1,f.providerFrames()); assertEquals(1,f.rendererFrames());
        }
    }
    @Test public void destroyClosesFrameGuards() throws Exception {
        Fixture f=new Fixture(port()); f.state(2); f.frame(); f.type.getMethod("destroy").invoke(f.provider); f.frame();
        assertEquals(1,f.providerFrames()); assertEquals(1,f.rendererFrames());
    }
    @Test public void oldCachedPortCannotMaskTheCorrectedFreshComponent() throws Exception {
        File corrected=port();long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        File old=VrArchivePort.installForRevision(sourceFile,portCache,artifact,contract,deadline,
            "quest-session-4041-v3-radial-actions-v2-inventory");
        assertNotEquals(old.getCanonicalPath(),corrected.getCanonicalPath());
        assertNotEquals(RuntimeFiles.sha256(old,deadline),RuntimeFiles.sha256(corrected,deadline));
        Fixture broken=new Fixture(old);broken.state(2);broken.state(3);broken.frame();assertEquals(0,broken.providerFrames());
        Fixture repaired=new Fixture(corrected);repaired.state(2);repaired.state(3);repaired.frame();assertEquals(1,repaired.providerFrames());
        assertEquals(corrected,VrArchivePort.install(sourceFile,portCache,artifact,contract,deadline));
        assertTrue("Keep the prior cached file available for rollback",old.isFile());
    }

    private static ClassNode read(ZipFile zip,String name) throws IOException {
        ClassNode node=new ClassNode(); try(InputStream in=zip.getInputStream(zip.getEntry(name+".class"))) {
            new ClassReader(in).accept(node,0);
        } return node;
    }
    private static ClassWriter type(String name) {
        ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);w.visit(V17,ACC_PUBLIC,name,null,"java/lang/Object",null);return w;
    }
    private static void ctor(ClassWriter w) {
        MethodVisitor v=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);
        v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
    }
    private static void add(Map<String,byte[]> defs,String name,ClassWriter w) { w.visitEnd();defs.put(name.replace('/','.'),w.toByteArray()); }
    private static void empty(ClassWriter w,String name,String desc,int access) {
        MethodVisitor v=w.visitMethod(access,name,desc,null,null);v.visitCode();v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
    }
    private static void self(ClassWriter w,String owner,String name,String desc,boolean factory) {
        MethodVisitor v=w.visitMethod(ACC_PUBLIC|(factory?ACC_STATIC:0),name,desc,null,null);v.visitCode();
        if(factory){v.visitTypeInsn(NEW,owner);v.visitInsn(DUP);v.visitMethodInsn(INVOKESPECIAL,owner,"<init>","()V",false);}
        else v.visitVarInsn(ALOAD,0);
        v.visitInsn(ARETURN);v.visitMaxs(0,0);v.visitEnd();
    }
    private static void frameCounter(ClassWriter out,ClassNode source,String method,String desc) {
        MethodNode node=source.methods.stream().filter(m->m.name.equals(method)&&m.desc.equals(desc)).findFirst().orElseThrow();
        // Preserve the installed guard's exact instructions and branch target. Replace
        // only the native-dependent frame body with a measurable submission counter.
        AbstractInsnNode first=node.instructions.getFirst();JumpInsnNode branch=null;
        for(AbstractInsnNode i=first;i!=null;i=i.getNext())if(i.getOpcode()==IFNE){branch=(JumpInsnNode)i;break;}
        if(branch==null)throw new AssertionError("Installed frame guard missing");
        for(AbstractInsnNode i=branch.label.getNext();i!=null;){AbstractInsnNode next=i.getNext();node.instructions.remove(i);i=next;}
        node.instructions.add(new FrameNode(F_SAME,0,null,0,null));
        node.instructions.add(new VarInsnNode(ALOAD,0));node.instructions.add(new InsnNode(DUP));
        node.instructions.add(new FieldInsnNode(GETFIELD,source.name,"frames","I"));node.instructions.add(new InsnNode(ICONST_1));
        node.instructions.add(new InsnNode(IADD));node.instructions.add(new FieldInsnNode(PUTFIELD,source.name,"frames","I"));
        node.instructions.add(new InsnNode(RETURN));node.tryCatchBlocks.clear();node.localVariables=null;
        node.exceptions.clear();node.access=ACC_PUBLIC;node.accept(out);
    }
    static final class Fixture {
        final Class<?> type,event,xr,rendererType;final Object provider,renderer;
        Fixture(File jar) throws Exception {
            Map<String,byte[]> defs=new HashMap<>();
            ClassWriter w=type(E);w.visitField(ACC_PUBLIC,"value","I",null,null).visitEnd();
            MethodVisitor v=w.visitMethod(ACC_PUBLIC,"<init>","(I)V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);
            v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitVarInsn(ALOAD,0);v.visitVarInsn(ILOAD,1);
            v.visitFieldInsn(PUTFIELD,E,"value","I");v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
            v=w.visitMethod(ACC_PUBLIC,"state","()I",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitFieldInsn(GETFIELD,E,"value","I");
            v.visitInsn(IRETURN);v.visitMaxs(0,0);v.visitEnd();add(defs,E,w);
            w=type(S);ctor(w);add(defs,S,w);
            w=type(M);ctor(w);self(w,M,"stackPush","()L"+M+";",true);empty(w,"close","()V",ACC_PUBLIC);add(defs,M,w);
            w=type(B);ctor(w);self(w,B,"calloc","(L"+M+";)L"+B+";",true);
            self(w,B,"type$Default","()L"+B+";",false);self(w,B,"next","(J)L"+B+";",false);
            self(w,B,"type","(I)L"+B+";",false);
            self(w,B,"primaryViewConfigurationType","(I)L"+B+";",false);add(defs,B,w);
            w=type(X);w.visitField(ACC_PUBLIC|ACC_STATIC,"beginResult","I",null,null).visitEnd();
            v=w.visitMethod(ACC_PUBLIC|ACC_STATIC,"xrBeginSession","(L"+S+";L"+B+";)I",null,null);v.visitCode();
            v.visitFieldInsn(GETSTATIC,X,"beginResult","I");v.visitInsn(IRETURN);v.visitMaxs(0,0);v.visitEnd();
            v=w.visitMethod(ACC_PUBLIC|ACC_STATIC,"xrEndSession","(L"+S+";)I",null,null);v.visitCode();v.visitInsn(ICONST_0);v.visitInsn(IRETURN);v.visitMaxs(0,0);v.visitEnd();add(defs,X,w);
            try(ZipFile zip=new ZipFile(jar)) {
                ClassNode p=read(zip,P),r=read(zip,R);w=type(P);ctor(w);
                for(FieldNode f:p.fields)if(f.name.equals("isActive")||f.name.equals("session")||f.name.startsWith("spudzware$"))f.accept(w);
                w.visitField(ACC_PUBLIC,"frames","I",null,null).visitEnd();
                MethodNode error=p.methods.stream().filter(m->m.name.equals("logError")
                    && m.desc.equals("(ILjava/lang/String;[Ljava/lang/String;)V")).findFirst().orElseThrow();
                empty(w,"logError",error.desc,ACC_PUBLIC|(error.access&ACC_STATIC));
                for(MethodNode m:p.methods)if(m.name.equals("sessionChanged")||m.name.equals("isActive")||m.name.startsWith("spudzware$")) {
                    m.access=(m.access&~ACC_PRIVATE&~ACC_PROTECTED)|ACC_PUBLIC;m.accept(w);
                }
                // Preserve the real destroy prefix which invalidates the session, while
                // avoiding unrelated resource teardown in this isolated host fixture.
                MethodNode destroy=p.methods.stream().filter(m->m.name.equals("destroy")&&m.desc.equals("()V")).findFirst().orElseThrow();
                v=w.visitMethod(ACC_PUBLIC,"destroy","()V",null,null);v.visitCode();
                for(AbstractInsnNode i:destroy.instructions.toArray()) {
                    if(i instanceof FieldInsnNode && ((FieldInsnNode)i).name.startsWith("spudzware$")) {
                        v.visitVarInsn(ALOAD,0);v.visitInsn(ICONST_0);i.accept(v);break;
                    }
                }
                v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
                frameCounter(w,p,"poll","(J)V");add(defs,P,w);
                w=type(R);ctor(w);w.visitField(ACC_PUBLIC,"openxr","L"+P+";",null,null).visitEnd();
                w.visitField(ACC_PUBLIC,"frames","I",null,null).visitEnd();frameCounter(w,r,"endFrame","()V");add(defs,R,w);
            }
            ClassLoader loader=new ClassLoader(getClass().getClassLoader()) {
                @Override protected synchronized Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
                    Class<?> found=findLoadedClass(name);if(found==null){byte[] b=defs.get(name);found=b==null?super.loadClass(name,false):defineClass(name,b,0,b.length);}
                    if(resolve)resolveClass(found);return found;
                }
            };
            type=loader.loadClass(P.replace('/','.'));event=loader.loadClass(E.replace('/','.'));xr=loader.loadClass(X.replace('/','.'));
            rendererType=loader.loadClass(R.replace('/','.'));provider=type.getConstructor().newInstance();renderer=rendererType.getConstructor().newInstance();
            rendererType.getField("openxr").set(renderer,provider);
        }
        void state(int state) throws Exception {type.getMethod("sessionChanged",event).invoke(provider,event.getConstructor(int.class).newInstance(state));}
        void frame() throws Exception {type.getMethod("poll",long.class).invoke(provider,0L);rendererType.getMethod("endFrame").invoke(renderer);}
        int providerFrames() throws Exception {return type.getField("frames").getInt(provider);}
        int rendererFrames() throws Exception {return rendererType.getField("frames").getInt(renderer);}
        boolean active() throws Exception {return (boolean)type.getMethod("isActive").invoke(provider);}
    }
}
