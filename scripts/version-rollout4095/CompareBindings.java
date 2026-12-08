import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import org.objectweb.asm.*;

/** Dependency investigation only: no production hash pin or class is modified. */
public final class CompareBindings {
    static byte[] normalized(byte[] bytes) {
        ClassWriter out=new ClassWriter(0);
        new ClassReader(bytes).accept(out,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        return out.toByteArray();
    }
    public static void main(String[] args)throws Exception {
        Map<String,byte[]> original=new TreeMap<>();
        try(ZipFile parent=new ZipFile(args[0]);ZipInputStream nested=new ZipInputStream(parent.getInputStream(parent.getEntry(args[1])))) {
            for(ZipEntry e;(e=nested.getNextEntry())!=null;)
                if(e.getName().startsWith("org/lwjgl/openxr/")&&e.getName().endsWith(".class"))original.put(e.getName(),nested.readAllBytes());
        }
        int raw=0,equal=0;List<String> differing=new ArrayList<>();Set<String> names=new TreeSet<>();
        try(ZipFile candidate=new ZipFile(args[2])) {
            Enumeration<? extends ZipEntry> all=candidate.entries();
            while(all.hasMoreElements()) {
                ZipEntry e=all.nextElement();String name=e.getName();
                if(!name.startsWith("org/lwjgl/openxr/")||!name.endsWith(".class"))continue;
                if(!names.add(name))throw new IOException("Duplicate OpenXR class");
                byte[] before=original.get(name),after=candidate.getInputStream(e).readAllBytes();
                if(before!=null&&Arrays.equals(before,after))raw++;
                if(before!=null&&Arrays.equals(normalized(before),normalized(after)))equal++;else differing.add(name);
            }
        }
        System.out.println("publisherClasses="+original.size());System.out.println("candidateClasses="+names.size());
        System.out.println("sameNames="+names.equals(original.keySet()));System.out.println("rawEqual="+raw);System.out.println("normalizedEqual="+equal);
        for(String name:differing)System.out.println("different="+name);
    }
}
