package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.loader.LoaderProcessorJvmArguments;
import org.junit.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public final class LoaderProcessorJvmArgumentsTest {
    private File home(String version)throws Exception{File home=Files.createTempDirectory("installer-java-release").toFile();Files.write(new File(home,"release").toPath(),("JAVA_VERSION=\""+version+"\"\n").getBytes("UTF-8"));return home;}
    private List<String> args(File home)throws Exception{return Arrays.asList(LoaderProcessorJvmArguments.create(home,"apk-natives",new File(home,"stage"),new File(home,"tmp"),new File(home,"bootstrap.jar"),new File(home,"job.properties")));}
    @Test public void releaseSelectionPreservesOlderGuardAndModernEntrypointWithoutFatalOption()throws Exception {
        for(String version:Arrays.asList("17.0.16","21.0.8+9","23.0.2"))assertTrue("Legacy selected runtime "+version,args(home(version)).contains("-Djava.security.manager=allow"));
        for(String version:Arrays.asList("24.0.2","25.0.4","25-internal")){
            File home=home(version);List<String> command=args(home);assertFalse("Modern selected runtime "+version,command.contains("-Djava.security.manager=allow"));
            assertEquals(new File(home,"bin/java").toString(),command.get(0));assertTrue(command.contains("-Djava.home="+home));assertTrue(command.contains("-Djava.library.path=apk-natives"));assertEquals("net.spudzware.processor.LoaderProcessorMain",command.get(command.size()-2));assertEquals(new File(home,"job.properties").toString(),command.get(command.size()-1));
        }
        assertThrows(IOException.class,()->args(home("unknown")));assertThrows(IOException.class,()->args(Files.createTempDirectory("installer-release-missing").toFile()));
    }
    @Test(timeout=20000) public void selectedModernOptionsPermitActualHostJava25Startup()throws Exception {
        String executable=System.getProperty("spudzware.host.java25.exe");Assume.assumeNotNull(executable);
        File output=Files.createTempFile("installer-jvm25-startup",".log").toFile();List<String> command=new ArrayList<>();command.add(executable);
        for(String arg:args(home("25.0.4")))if(arg.startsWith("-Djava.security.manager="))command.add(arg);
        command.add("-version");Process child=new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output).start();
        try{assertTrue(child.waitFor(10,TimeUnit.SECONDS));assertEquals(new String(Files.readAllBytes(output.toPath()),"UTF-8"),0,child.exitValue());assertTrue(new String(Files.readAllBytes(output.toPath()),"UTF-8").contains("25.0.4"));}finally{if(child.isAlive())child.destroyForcibly();}
    }
}
