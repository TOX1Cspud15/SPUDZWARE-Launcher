package net.spudzware.nativecore.runtime.loader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Selects installer JVM options from the actual installed Java release. */
public final class LoaderProcessorJvmArguments {
    private LoaderProcessorJvmArguments() {}
    public static String[] create(File home,String natives,File directory,File temporary,File bootstrap,File job)throws IOException {
        File release=new File(home,"release");
        if(!release.isFile()||release.length()>65536)throw new IOException("Installer Java release metadata is unavailable");
        Properties properties=new Properties();try(Reader reader=new InputStreamReader(new FileInputStream(release),StandardCharsets.UTF_8)){properties.load(reader);}
        String version=properties.getProperty("JAVA_VERSION","").replace("\"","");int major;
        try{major=version.startsWith("1.")?Integer.parseInt(version.split("\\.")[1]):Integer.parseInt(version.split("[.\\-+]")[0]);}
        catch(RuntimeException invalid){throw new IOException("Installer Java major is unavailable",invalid);}
        if(major<8)throw new IOException("Installer Java major is unsupported");
        List<String> args=new ArrayList<>();Collections.addAll(args,new File(home,"bin/java").toString(),"-Xmx1536m","-Djava.home="+home,"-Djava.library.path="+natives,"-Djava.awt.headless=true");
        // Java24+ rejects this option before VM startup. The bootstrap already
        // fails closed if its legacy exit guard is unavailable on a modern VM.
        if(major<24)args.add("-Djava.security.manager=allow");
        Collections.addAll(args,"-Duser.dir="+directory,"-Djava.io.tmpdir="+temporary,"-Dext.net.resolvPath="+new File(temporary,"resolv.conf"),"-cp",bootstrap.toString(),"net.spudzware.processor.LoaderProcessorMain",job.toString());
        return args.toArray(new String[0]);
    }
}
