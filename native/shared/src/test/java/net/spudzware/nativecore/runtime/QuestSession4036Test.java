package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.vr.QuestTemporaryStopPatch;
import org.json.*;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class QuestSession4036Test {
    private static void event(LaunchStateMachine state,String type)throws Exception{state.apply(new JSONObject().put("type",type));}
    @Test public void temporaryStopIsNotJvmExitAndResumeRetainsSessionIdentity()throws Exception{
        File root=Files.createTempDirectory("quest4036-session").toFile();
        JSONObject profile=new JSONObject().put("id",UUID.randomUUID().toString()).put("name","My VR World").put("minecraftVersion","1.21.11").put("loader","fabric");
        LaunchSession session=LaunchSession.create(root,profile,Collections.emptyList());session.attachRuntime(4242);
        for(String event:new String[]{"JLI_ENTERED","GAME_FRAME","GAME_SUSPENDING","GAME_SUSPENDED"})session.fact(event,event);
        JSONObject paused=session.refresh();assertEquals("GAME_SUSPENDED",paused.getString("state"));assertFalse(paused.getBoolean("terminal"));assertEquals(4242,paused.getJSONObject("session").getInt("runtimePid"));
        session.fact("GAME_RESUMING","User resumed the retained runtime");session.fact("GAME_RESUMED","Real stereo frames accepted");
        JSONObject resumed=session.refresh();assertEquals("RUNNING",resumed.getString("state"));assertEquals(paused.getJSONObject("session").getString("sessionId"),resumed.getJSONObject("session").getString("sessionId"));assertEquals(4242,resumed.getJSONObject("session").getInt("runtimePid"));
    }
    @Test public void repeatedStopResumeAndChild127CannotEndGame()throws Exception{
        LaunchStateMachine state=new LaunchStateMachine();event(state,"JLI_ENTERED");
        for(int i=0;i<20;i++){
            event(state,"GAME_SUSPENDING");event(state,"GAME_SUSPENDED");
            state.apply(new JSONObject().put("type","JVM_EXIT").put("pid",66).put("code",127),4242);
            assertEquals("GAME_SUSPENDED",state.snapshot().getString("state"));assertFalse(state.snapshot().getBoolean("terminal"));
            event(state,"GAME_RESUMING");event(state,"GAME_RESUMED");assertEquals("RUNNING",state.snapshot().getString("state"));
        }
    }
    @Test public void lostXrSessionDoesNotAdvertiseResumeOrInferMinecraftDeath()throws Exception{
        LaunchStateMachine state=new LaunchStateMachine();event(state,"JLI_ENTERED");event(state,"GAME_XR_LOST");
        assertFalse(state.snapshot().getBoolean("terminal"));assertFalse(state.snapshot().getJSONObject("facets").getBoolean("Resumable"));
        event(state,"GAME_RESUMING");assertEquals("GAME_XR_LOST",state.snapshot().getString("state"));
    }
    @Test public void nativeCrashStillWinsOverSuspensionAndCannotBeResumed()throws Exception{
        LaunchStateMachine state=new LaunchStateMachine();event(state,"GAME_SUSPENDED");state.apply(new JSONObject().put("type","NATIVE_SIGNAL").put("code",6));event(state,"GAME_RESUMED");
        assertTrue(state.snapshot().getBoolean("terminal"));assertEquals("FAILED",state.snapshot().getString("state"));
    }
    @Test public void managedMetadataTransactionRollsBackAndRejectsUserWorlds()throws Exception{
        File instance=Files.createTempDirectory("quest4036-upgrade").toFile();String generation=UUID.randomUUID().toString();
        String relative="runtime4010/generations/"+generation+"/quest-vr-runtime.json";File config=new File(instance,relative);config.getParentFile().mkdirs();Files.write(config.toPath(),"old".getBytes("UTF-8"));
        File next=File.createTempFile("quest4036-next",".json");Files.write(next.toPath(),"new".getBytes("UTF-8"));long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        try(InstanceTransaction tx=new InstanceTransaction(instance,"runtime",end)){
            tx.put(relative,next,false,RuntimeFiles.sha256(config,end));assertEquals("new",new String(Files.readAllBytes(config.toPath()),"UTF-8"));
            assertThrows(IOException.class,()->tx.put("game/saves/world/level.dat",next,true,null));
            assertThrows(IOException.class,()->tx.put("runtime4010/generations/not-a-generation/installed.json",next,true,null));
        }
        assertEquals("old",new String(Files.readAllBytes(config.toPath()),"UTF-8"));
        try(InstanceTransaction pack=new InstanceTransaction(instance,"modpack",end)){
            assertThrows(IOException.class,()->pack.put(relative,next,true,null));
        }
        assertEquals("old",new String(Files.readAllBytes(config.toPath()),"UTF-8"));
    }
    @Test public void actualPinnedProviderReceivesOnlyCheckedStoppingBypass()throws Exception{
        String jar=System.getProperty("spudzware.quest4036.vivecraft");
        org.junit.Assume.assumeTrue("Supply the pinned publisher artifact for integration inspection",jar!=null);
        try(ZipFile zip=new ZipFile(jar)){
            byte[] original=zip.getInputStream(zip.getEntry("org/vivecraft/client_vr/provider/openxr/MCOpenXR.class")).readAllBytes();
            byte[] patched=QuestTemporaryStopPatch.apply(original);assertFalse(Arrays.equals(original,patched));
            ClassNode before=new ClassNode(),after=new ClassNode();new ClassReader(original).accept(before,0);new ClassReader(patched).accept(after,0);
            assertEquals(before.methods.size(),after.methods.size());
            for(int i=0;i<before.methods.size();i++){
                MethodNode a=before.methods.get(i),b=after.methods.get(i);
                if(!a.name.equals("sessionChanged")){assertEquals(a.instructions.size(),b.instructions.size());continue;}
                assertTrue(b.instructions.size()<a.instructions.size());boolean checked=false;
                for(AbstractInsnNode insn:b.instructions){if(insn instanceof LdcInsnNode&&"XR_SESSION_STATE_STOPPING".equals(((LdcInsnNode)insn).cst))checked=true;
                    if(checked&&insn instanceof MethodInsnNode&&((MethodInsnNode)insn).name.equals("logError")){assertTrue(insn.getNext() instanceof JumpInsnNode);JumpInsnNode jump=(JumpInsnNode)insn.getNext();AbstractInsnNode target=jump.label;while(target.getOpcode()<0)target=target.getNext();assertEquals(Opcodes.RETURN,target.getOpcode());break;}}
            }
        }
    }
}
