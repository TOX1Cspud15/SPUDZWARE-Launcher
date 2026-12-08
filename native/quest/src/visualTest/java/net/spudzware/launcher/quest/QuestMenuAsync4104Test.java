package net.spudzware.launcher.quest;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.nio.file.*;
import static org.junit.Assert.*;

public class QuestMenuAsync4104Test {
    static class Queue implements Executor {Deque<Runnable> tasks=new ArrayDeque<>();public void execute(Runnable task){tasks.add(task);}void run(){tasks.remove().run();}}
    @Test public void scrollingNeverRunsTheCatalogOrRecipeParserOnTheCallingThread() {
        QuestMenuHint h=new QuestMenuHint();Queue q=new Queue();Object m=new Object(),v=new Object();AtomicInteger reads=new AtomicInteger();
        for(int i=0;i<20;i++)assertNull(h.display(m,v,"26.1.1/fabric",i,q,()->{reads.incrementAndGet();return "ready";},()->{}));
        assertEquals(0,reads.get());assertEquals(1,q.tasks.size());q.run();assertEquals(1,reads.get());assertEquals("ready",h.display(m,v,"26.1.1/fabric",50,q,()->"wrong",()->{}));
    }
    @Test public void catalogRefreshDropsAnOldInFlightAnswer() {
        QuestMenuHint h=new QuestMenuHint();Queue q=new Queue();Object v=new Object(),one=new Object(),two=new Object();AtomicInteger callbacks=new AtomicInteger();
        h.display(one,v,"latest",0,q,()->"old",callbacks::incrementAndGet);h.display(two,v,"latest",1,q,()->"new",callbacks::incrementAndGet);
        q.run();assertNull(h.display(two,v,"latest",2,q,()->"unused",callbacks::incrementAndGet));assertEquals(0,callbacks.get());q.run();
        assertEquals("new",h.display(two,v,"latest",3,q,()->"unused",callbacks::incrementAndGet));assertEquals(1,callbacks.get());
    }
    @Test public void selectionChangeCannotReuseAnotherVersionsHint() {
        QuestMenuHint h=new QuestMenuHint();Queue q=new Queue();Object m=new Object(),v=new Object();h.display(m,v,"26.3",0,q,()->"26.3",()->{});q.run();
        assertNull(h.display(m,v,"26.1.1",1,q,()->"26.1.1",()->{}));q.run();assertEquals("26.1.1",h.display(m,v,"26.1.1",2,q,()->"bad",()->{}));
    }
    @Test public void failedRefreshRemovesTheOldDisplaySuccess() {
        QuestMenuHint h=new QuestMenuHint();Queue q=new Queue();Object m=new Object(),v=new Object();h.display(m,v,"latest",0,q,()->"old",()->{});q.run();
        h.display(m,v,"latest",6000,q,()->{throw new java.io.IOException("missing");},()->{});q.run();assertNull(h.display(m,v,"latest",6001,q,()->"not yet",()->{}));assertTrue(q.tasks.isEmpty());
    }
    @Test public void actualBackgroundExecutorKeepsABlockedLookupOffTheCaller()throws Exception {
        QuestMenuHint h=new QuestMenuHint();ExecutorService worker=Executors.newSingleThreadExecutor();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),done=new CountDownLatch(1);AtomicReference<Thread> sourceThread=new AtomicReference<>();Thread caller=Thread.currentThread();
        try{assertNull(h.display(new Object(),new Object(),"latest",0,worker,()->{sourceThread.set(Thread.currentThread());entered.countDown();release.await();return "ready";},done::countDown));assertTrue(entered.await(5,TimeUnit.SECONDS));assertNotSame(caller,sourceThread.get());release.countDown();assertTrue(done.await(5,TimeUnit.SECONDS));}
        finally{release.countDown();worker.shutdownNow();}
    }
    @Test public void productionMenuPaintersUseOnlyBackgroundLatestHints()throws Exception {
        ClassNode c=new ClassNode();new ClassReader(Files.readAllBytes(Paths.get(System.getProperty("spudzware.visual.current.classes"),"net/spudzware/launcher/quest/QuestActivity.class"))).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);int checked=0;
        for(MethodNode m:c.methods)if(Arrays.asList("home","versionPending","pendingAlternativeText","vrVersionsPage").contains(m.name)) {boolean hint=false;for(AbstractInsnNode n:m.instructions)if(n instanceof MethodInsnNode) {MethodInsnNode call=(MethodInsnNode)n;assertFalse("Catalog lookup on menu paint: "+m.name,call.owner.equals(c.name)&&call.name.equals("latestProfile"));hint|=call.owner.equals(c.name)&&call.name.equals("displayLatestProfile");}if(!m.name.equals("home"))assertTrue("Background display hint missing from "+m.name,hint);checked++;}
        assertEquals(4,checked);
    }
}
