package net.spudzware.nativecore.runtime;
import java.io.File;
import java.util.Collections;
/** Standalone host regression, invoked with -Xmx48m; not a Quest memory measurement. */
public final class ModArchiveMemoryProbe {
    public static void main(String[] args)throws Exception {
        File file=new File(args[1]);
        if(args[0].equals("native"))MobileModPolicy.inspect(file);
        else if(ModDependencyGraph.describe(Collections.singletonList(file),"fabric").length()!=2)throw new AssertionError("Nested inventory mismatch");
        System.out.println("PASS "+args[0]+"; max Java heap bytes="+Runtime.getRuntime().maxMemory());
    }
}
