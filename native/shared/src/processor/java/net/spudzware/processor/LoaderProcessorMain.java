package net.spudzware.processor;

import java.io.*;
import java.net.*;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import java.nio.file.*;

/** Pure Java 8 bootstrap, also used by host install checks. No Android dependencies. */
public final class LoaderProcessorMain {
    private static final class Exit extends SecurityException { final int code; Exit(int code){this.code=code;} }
    private static void exitGuard(){
        try { System.setSecurityManager(new SecurityManager(){
            @Override public void checkPermission(Permission permission){}
            @Override public void checkExit(int code){throw new Exit(code);}
        }); } catch (UnsupportedOperationException ignored) { /* Native worker exit still fails closed without a result. */ }
    }
    private static void write(File output,Properties value)throws Exception {
        File partial=new File(output+".partial");try(OutputStream stream=new FileOutputStream(partial)){value.store(stream,"SPUDZWARE processor result");}
        try{java.nio.file.Files.move(partial.toPath(),output.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);}catch(java.nio.file.AtomicMoveNotSupportedException e){java.nio.file.Files.move(partial.toPath(),output.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("One processor job required");
        File jobFile=new File(args[0]).getCanonicalFile();Properties job=new Properties();try(InputStream in=new FileInputStream(jobFile)){job.load(in);}
        int count=Integer.parseInt(job.getProperty("steps"));if(count<1||count>64)throw new IOException("Invalid processor count");
        Properties result=new Properties();result.setProperty("nonce",job.getProperty("nonce"));result.setProperty("success","false");
        exitGuard();ClassLoader parent=ClassLoader.getSystemClassLoader().getParent();
        try {
            for(int i=0;i<count;i++){
                String p="step."+i+".";Properties progress=new Properties();progress.setProperty("step",Integer.toString(i+1));progress.setProperty("total",Integer.toString(count));write(new File(jobFile+".progress"),progress);
                int n=Integer.parseInt(job.getProperty(p+"cp.count"));URL[] urls=new URL[n];StringJoiner cp=new StringJoiner(File.pathSeparator);
                for(int j=0;j<n;j++){File f=new File(job.getProperty(p+"cp."+j));if(!f.isFile())throw new IOException("Missing processor library");urls[j]=f.toURI().toURL();cp.add(f.getAbsolutePath());}
                String[] argv=new String[Integer.parseInt(job.getProperty(p+"args.count"))];for(int j=0;j<argv.length;j++)argv[j]=job.getProperty(p+"arg."+j);
                String main=job.getProperty(p+"main");
                try(URLClassLoader loader=new URLClassLoader(urls,parent)){
                    Thread.currentThread().setContextClassLoader(loader);System.setProperty("java.class.path",cp.toString());
                    try{loader.loadClass(main).getMethod("main",String[].class).invoke(null,(Object)argv);}
                    catch(InvocationTargetException e){Throwable cause=e.getCause();if(!(cause instanceof Exit)||((Exit)cause).code!=0)throw e;}
                }
                int outputs=Integer.parseInt(job.getProperty(p+"outputs.count","0"));for(int j=0;j<outputs;j++){
                    File output=new File(job.getProperty(p+"output."+j));String hash=job.getProperty(p+"hash."+j);
                    verifyOutput(main,argv,output,hash);
                }
            }
            result.setProperty("success","true");
        }catch(Throwable failure){result.setProperty("message",failure.toString());failure.printStackTrace();}
        finally{Thread.currentThread().setContextClassLoader(parent);write(new File(jobFile+".result"),result);}
    }

    static void verifyOutput(String main, String[] args, File output, String hash) throws Exception {
        if (matchesHash(output, hash)) return;
        IOException mismatch = new IOException("Processor output checksum mismatch: " + output.getName());
        File input = ForgeProcessorArchive.originalInput(main, args, output);
        boolean patched = ForgeProcessorArchive.isPatchOutput(main, args, output);
        if (input == null && !patched) throw mismatch;
        try {
            Path candidate = Files.createTempFile(output.toPath().toAbsolutePath().getParent(), "forge-archive-", ".partial");
            try {
                if (patched) ForgeProcessorArchive.recompressPatchedClient(output, candidate);
                else ForgeProcessorArchive.restoreCompression(input, output, candidate);
                if (!matchesHash(candidate.toFile(), hash)) throw mismatch;
                Files.move(candidate, output.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                System.out.println("Verified Forge processor output after compression recovery: " + output.getName());
            } finally {
                Files.deleteIfExists(candidate);
            }
        } catch (IOException failure) {
            if (failure != mismatch) mismatch.addSuppressed(failure);
            throw mismatch;
        } catch (LinkageError unavailable) {
            mismatch.addSuppressed(unavailable);
            throw mismatch;
        }
    }

    private static boolean matchesHash(File file, String hash) throws Exception {
        MessageDigest digest = MessageDigest.getInstance(hash.length()==40?"SHA-1":hash.length()==64?"SHA-256":"SHA-512");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            int length;
            while ((length = in.read(buffer)) != -1) digest.update(buffer, 0, length);
        }
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format(Locale.ROOT, "%02x", b & 255));
        return actual.toString().equals(hash);
    }
}
