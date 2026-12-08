package net.spudzware.nativecore.runtime.loader;
import java.io.IOException;
import java.util.*;

/** Loader JVM/module arguments remain argv values; mobile bindings cannot be overridden. */
public final class LoaderLaunchArguments {
    public static void append(List<String> target,List<String> source)throws IOException {
        Set<String> pairs=new HashSet<>(Arrays.asList("--add-opens","--add-exports","--add-modules","--module-path","-p","--add-reads","--patch-module"));
        for(int i=0;i<source.size();i++){
            String argument=source.get(i);
            if(pairs.contains(argument)){
                if(++i>=source.size()||source.get(i).startsWith("-")||source.get(i).indexOf('\0')>=0)throw new IOException("Invalid loader module argument");
                target.add(argument);target.add(source.get(i));continue;
            }
            if(argument.startsWith("--add-opens=")||argument.startsWith("--add-exports=")||argument.startsWith("--add-modules=")||argument.startsWith("--add-reads=")||argument.startsWith("--module-path=")||argument.startsWith("--patch-module=")){target.add(argument);continue;}
            if(argument.startsWith("-D")){
                String key=argument.substring(2).split("=",2)[0];
                if(!key.matches("[A-Za-z0-9_.]+")||key.equals("java.home")||key.equals("java.library.path")||key.equals("java.io.tmpdir")||key.equals("os.name")||key.equals("os.version")||key.startsWith("org.lwjgl.")||key.startsWith("jna.")||key.startsWith("glfwstub.")||key.startsWith("auth."))throw new IOException("Loader cannot override managed mobile runtime property: "+key);
                target.add(argument);continue;
            }
            throw new IOException("Unsupported loader JVM option: "+argument);
        }
    }
}
