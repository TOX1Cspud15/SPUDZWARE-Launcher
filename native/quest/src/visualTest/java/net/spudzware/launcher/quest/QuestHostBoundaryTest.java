package net.spudzware.launcher.quest;

import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

/** Compare actual compiled methods with the protected4065 source, not a mocked renderer. */
public class QuestHostBoundaryTest {
    private ClassNode read(String property,String type)throws Exception {
        ClassNode node=new ClassNode();new ClassReader(Files.readAllBytes(Paths.get(System.getProperty(property),type+".class"))).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return node;
    }
    private Map<String,byte[]> code(ClassNode owner){
        Map<String,byte[]> result=new TreeMap<>();for(MethodNode method:owner.methods){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"Comparison",null,"java/lang/Object",null);method.accept(w);w.visitEnd();result.put(method.name+method.desc,w.toByteArray());}return result;
    }
    @Test public void originalSurfaceAndGamePresentationMethodsRemainExact()throws Exception {
        String type="net/spudzware/nativecore/runtime/RuntimeGameActivity";
        Map<String,byte[]> before=code(read("spudzware.visual.baseline.classes",type)),after=code(read("spudzware.visual.shared.classes",type));
        Set<String> required=new HashSet<>(Arrays.asList("surfaceCreated","surfaceChanged","surfaceDestroyed","onQuestXrState","hideLaunchWindow","onPause","onResume","onWindowFocusChanged","onConfigurationChanged","onTopResumedActivityChanged","offerSurfaceLifetimeSnapshot","surfaceLifetimeCallback"));
        Set<String> checked=new HashSet<>();for(String key:before.keySet()){String name=key.substring(0,key.indexOf('('));if(required.contains(name)){assertArrayEquals("Original4065 method changed: "+key,before.get(key),after.get(key));checked.add(name);}}
        assertEquals(required,checked);
    }
    @Test public void authenticationImplementationRemainsExact()throws Exception {
        String type="net/spudzware/nativecore/MicrosoftAuth";
        Map<String,byte[]> before=code(read("spudzware.visual.baseline.classes",type)),after=code(read("spudzware.visual.shared.classes",type));
        for(String key:before.keySet())assertArrayEquals("Authentication behavior changed: "+key,before.get(key),after.get(key));
        Set<String> added=new HashSet<>(after.keySet());added.removeAll(before.keySet());assertEquals(Collections.singleton("awaitClosed(J)Z"),added);
    }
    @Test public void staleHomeRenderingAndInputHaveHostGuards()throws Exception {
        ClassNode node=read("spudzware.visual.current.classes","net/spudzware/launcher/quest/QuestActivity");
        // Since4095 draw serializes the menu read and delegates to drawMenuPanel.
        // Check that real render entry, plus the wrapper's compiled delegation.
        Set<String> required=new HashSet<>(Arrays.asList("drawMenuPanel","updateCharacter","startVrHome"));int guardedCallbacks=0;boolean drawDelegates=false;
        for(MethodNode method:node.methods){boolean guard=false;for(AbstractInsnNode i:method.instructions){if(i instanceof MethodInsnNode){MethodInsnNode call=(MethodInsnNode)i;if(call.owner.equals("net/spudzware/nativecore/runtime/QuestRuntimeHost")&&call.name.equals("blocksHome"))guard=true;}}
            if(method.name.equals("draw"))for(AbstractInsnNode i:method.instructions)if(i instanceof MethodInsnNode){MethodInsnNode call=(MethodInsnNode)i;if(call.owner.equals(node.name)&&call.name.equals("drawMenuPanel"))drawDelegates=true;}
            if(required.contains(method.name)&&guard)required.remove(method.name);
            if(method.name.startsWith("lambda$onVr")&&guard)guardedCallbacks++;
            // startVrHome is a serialized worker lambda, not its scheduling method.
            if(method.name.startsWith("lambda$startVrHome")&&guard)required.remove("startVrHome");
        }
        assertTrue("draw must delegate to guarded panel renderer",drawDelegates);assertTrue("Missing home ownership guard: "+required,required.isEmpty());assertTrue("Old VR action/back/scroll callbacks must be fenced",guardedCallbacks>=3);
    }
}
