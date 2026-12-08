package net.spudzware.nativecore.runtime;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.json.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

public final class RuntimeValidationTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void blockedOperationTimesOutWithItsExactPathAndCannotActivateAnything()throws Exception {
        File root=temp.newFolder();CountDownLatch release=new CountDownLatch(1),finished=new CountDownLatch(1);
        AtomicBoolean returned=new AtomicBoolean();long start=System.nanoTime();
        try {
            IOException error=assertThrows(IOException.class,()->RuntimeValidation.run(root,null,1500,100,()->{
                RuntimeValidation.at("Vivecraft archive safety inspection",new File(root,"game/mods/vivecraft.jar"));
                try{while(release.getCount()>0)try{release.await();}catch(InterruptedException ignored){}RuntimeValidation.check();returned.set(true);return true;}finally{finished.countDown();}
            }));
            assertTrue(error.getMessage(),error.getMessage().contains("timed out"));
            assertTrue(error.getMessage().contains("vivecraft.jar"));assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<1200);
            assertEquals("FAIL",RuntimeFiles.object(new File(root,"validation-status.json")).getString("state"));
        }finally{release.countDown();assertTrue(finished.await(2,TimeUnit.SECONDS));}
        assertFalse(returned.get());
    }
    @Test public void missingClientProducesRepairRequiredInsteadOfRemainingValidating()throws Exception {
        JSONObject instance=net.spudzware.nativecore.NativeInstances.create("Missing client","1.21.8",2048);
        File root=temp.newFolder(),journalFile=new File(root,"install-progress.json");InstallProgress journal=new InstallProgress(journalFile,instance,true,"fixture");
        JSONArray rows=InstallProgress.steps(true,"vanilla");for(int n=0;n<rows.length()-1;n++){String id=rows.getJSONObject(n).getString("id");journal.begin(id);journal.complete(id,false);}journal.begin("validate");
        IOException failure=assertThrows(IOException.class,()->RuntimeValidation.run(root,null,1000,200,()->{
            File client=new File(root,"runtime4010/generations/fixture/client.jar");RuntimeValidation.at("Minecraft client JAR",client);
            if(!client.isFile())throw new IOException("Missing Minecraft client: "+client);return true;
        }));
        journal.failed(failure);JSONObject saved=InstallProgress.read(journalFile,instance,false);
        assertEquals("REPAIR REQUIRED",saved.getString("status"));assertTrue(saved.getString("error").contains("client.jar"));assertFalse(saved.getBoolean("workerActive"));
    }
    @Test public void cancellationInterruptsActualValidationAndRecordsCancelled()throws Exception {
        File root=temp.newFolder();CountDownLatch entered=new CountDownLatch(1);AtomicReference<Throwable> failure=new AtomicReference<>();
        Thread owner=new Thread(()->{try{RuntimeValidation.run(root,null,5000,2000,()->{RuntimeValidation.at("ARM64 Java receipt",root);entered.countDown();while(true){RuntimeValidation.check();Thread.sleep(5);}});}catch(Throwable e){failure.set(e);}});
        owner.start();assertTrue(entered.await(2,TimeUnit.SECONDS));owner.interrupt();owner.join(1500);assertFalse(owner.isAlive());assertTrue(failure.get() instanceof InterruptedIOException);
        assertEquals("CANCELLED",RuntimeFiles.object(new File(root,"validation-status.json")).getString("state"));
    }
    @Test public void perStepAndOverallBudgetsAreBothEnforced()throws Exception {
        File root=temp.newFolder();IOException error=assertThrows(IOException.class,()->RuntimeValidation.run(root,null,120,1000,()->{
            while(true){RuntimeValidation.at("Asset index object",root);Thread.sleep(5);}
        }));assertTrue(error.getMessage().contains("timed out"));
    }
    @Test public void failurePublishesActualLastStepEvenWhenProgressWasThrottled()throws Exception {
        File root=temp.newFolder();AtomicReference<String> display=new AtomicReference<>("");
        IOException error=assertThrows(IOException.class,()->RuntimeValidation.run(root,(stage,done,total)->display.set(stage),1000,500,()->{
            RuntimeValidation.at("Receipt / instance configuration",root);
            RuntimeValidation.at("Actual failing component",new File(root,"game/config/broken.json"));
            throw new IOException("Missing required field: runtimeConfig");
        }));
        assertTrue(error.getMessage(),error.getMessage().startsWith("Missing required field: runtimeConfig"));
        assertTrue(display.get(),display.get().contains("Actual failing component"));assertTrue(display.get().contains("Missing required field: runtimeConfig"));
        JSONObject status=RuntimeFiles.object(new File(root,"validation-status.json"));assertEquals("Actual failing component",status.getString("step"));assertEquals("Missing required field: runtimeConfig",status.getString("error"));
    }
    @Test public void workerErrorsPreserveTheirClassAndReason()throws Exception {
        File root=temp.newFolder();IOException error=assertThrows(IOException.class,()->RuntimeValidation.run(root,null,1000,500,()->{
            throw new LinkageError("fixture unavailable Android method");
        }));assertTrue(error.getMessage(),error.getMessage().contains("LinkageError: fixture unavailable Android method"));
    }

}
