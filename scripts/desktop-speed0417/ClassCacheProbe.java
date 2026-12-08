// Isolated class linking only: no Minecraft main or class initialization.
import java.util.*;
import java.util.jar.*;
public final class ClassCacheProbe {
    public static void main(String[] args) throws Exception {
        long start=System.nanoTime();int loaded=0,failed=0;
        try(JarFile jar=new JarFile(args[0])) {
            Enumeration<JarEntry> entries=jar.entries();
            while(entries.hasMoreElements() && loaded+failed<500) {
                String name=entries.nextElement().getName();
                if(!name.startsWith("net/minecraft/client/") || !name.endsWith(".class")) continue;
                try {Class.forName(name.substring(0,name.length()-6).replace('/','.'),false,ClassLoader.getSystemClassLoader());loaded++;}
                catch(LinkageError | ClassNotFoundException error) {failed++;}
            }
        }
        System.out.println("PROBE "+loaded+" "+failed+" "+((System.nanoTime()-start)/1000000));
    }
}
