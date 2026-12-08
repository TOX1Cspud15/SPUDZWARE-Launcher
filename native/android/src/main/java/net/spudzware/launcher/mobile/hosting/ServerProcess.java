package net.spudzware.launcher.mobile.hosting;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** The Android service owns this actual child process and stdin/stdout; Activity does not. */
public final class ServerProcess implements AutoCloseable {
    private Process process;private BufferedWriter console;private final Consumer<String> output;private volatile long pid=-1;
    private final ExecutorService reader=Executors.newSingleThreadExecutor();
    public ServerProcess(Consumer<String> output){this.output=output;}
    public synchronized void start(List<String> command,File directory,Map<String,String> environment) throws IOException {
        if(isAlive())throw new IOException("This server is already running.");
        pid=-1;
        ProcessBuilder builder=new ProcessBuilder(command).directory(directory).redirectErrorStream(true);builder.environment().putAll(environment);process=builder.start();console=new BufferedWriter(new OutputStreamWriter(process.getOutputStream(),java.nio.charset.StandardCharsets.UTF_8));final Process child=process;
        reader.execute(()->{try(InputStream in=child.getInputStream()){ByteArrayOutputStream line=new ByteArrayOutputStream();int b;while((b=in.read())!=-1){if(b=='\n'){String text=line.toString("UTF-8");if(text.startsWith("SPUDZWARE_PID:"))try{pid=Long.parseLong(text.substring(14));}catch(NumberFormatException ignored){}output.accept(HostProtocol.safeLog(text));line.reset();}else if(b!='\r'&&line.size()<8192)line.write(b);}if(line.size()>0)output.accept(HostProtocol.safeLog(line.toString("UTF-8")));}catch(IOException ignored){}});
    }
    public synchronized boolean isAlive(){return process!=null&&process.isAlive();}
    public synchronized long pid(){return pid;}
    public synchronized int exitCode(){return process==null?-1:process.exitValue();}
    public synchronized void command(String value) throws IOException {
        if(!isAlive()||console==null)throw new IOException("The server is offline.");
        if(value==null||value.trim().isEmpty()||value.length()>2048||value.chars().anyMatch(Character::isISOControl))throw new IOException("Enter one server command, without line breaks.");
        console.write(value);console.newLine();console.flush();
    }
    public void stop() throws IOException {
        Process child;synchronized(this){child=process;if(child==null||!child.isAlive())return;command("stop");}
        try {if(!child.waitFor(30,TimeUnit.SECONDS)){child.destroy();if(!child.waitFor(5,TimeUnit.SECONDS)){child.destroyForcibly();child.waitFor(3,TimeUnit.SECONDS);}throw new IOException("Server stop timed out; the process was terminated. Inspect the last backup.");}}
        catch(InterruptedException e){Thread.currentThread().interrupt();child.destroyForcibly();throw new IOException("Server stop interrupted.");}
    }
    public void forceStop(){Process child;synchronized(this){child=process;}if(child!=null&&child.isAlive())child.destroyForcibly();}
    @Override public void close(){forceStop();reader.shutdownNow();}
}
