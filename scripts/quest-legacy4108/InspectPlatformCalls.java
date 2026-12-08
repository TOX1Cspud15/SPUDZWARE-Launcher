import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Read compiled adapters without loading Minecraft, FML, graphics or native code. */
public final class InspectPlatformCalls {
    static ClassNode node(byte[] bytes){ClassNode n=new ClassNode();new ClassReader(bytes).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return n;}
    static boolean expected(MethodNode method){
        List<AnnotationNode> all=new ArrayList<>();if(method.visibleAnnotations!=null)all.addAll(method.visibleAnnotations);if(method.invisibleAnnotations!=null)all.addAll(method.invisibleAnnotations);
        return all.stream().anyMatch(a->a.desc.equals("Ldev/architectury/injectables/annotations/ExpectPlatform;"));
    }
    public static void main(String[] args)throws Exception {
        Path original=Path.of(args[0]);String loader=args[2];int forwarded=0;
        try(ZipFile zip=new ZipFile(args[1])) {
            for(String owner:List.of("Xplat","Xloader","Xevents")) {
                String base="org/vivecraft/";
                if(!Files.isRegularFile(original.resolve(base+owner+".class")))base+="client/";
                if(!Files.isRegularFile(original.resolve(base+owner+".class"))){
                    if(owner.equals("Xloader"))continue; // Older releases keep these methods on Xplat.
                    throw new IllegalStateException("Missing original platform interface "+owner);
                }
                ClassNode before=node(Files.readAllBytes(original.resolve(base+owner+".class")));
                ClassNode after=node(zip.getInputStream(zip.getEntry(base+owner+".class")).readAllBytes());
                for(MethodNode method:before.methods)if(expected(method)) {
                    MethodNode actual=after.methods.stream().filter(m->m.name.equals(method.name)&&m.desc.equals(method.desc)).findFirst().orElseThrow();
                    String platform=base+loader+"/"+owner+"Impl";boolean found=false;
                    for(AbstractInsnNode i:actual.instructions) {
                        if(i instanceof TypeInsnNode&&((TypeInsnNode)i).desc.equals("java/lang/AssertionError"))throw new IllegalStateException("Untransformed method "+owner+"."+method.name);
                        if(i instanceof MethodInsnNode) {
                            MethodInsnNode call=(MethodInsnNode)i;
                            if(call.owner.equals(platform)&&call.name.equals(method.name)&&call.desc.equals(method.desc)) {
                                ClassNode target=node(zip.getInputStream(zip.getEntry(platform+".class")).readAllBytes());
                                if(target.methods.stream().noneMatch(m->m.name.equals(call.name)&&m.desc.equals(call.desc)))throw new IllegalStateException("Missing implementation "+call.owner+"."+call.name);
                                found=true;
                            }
                        }
                    }
                    if(!found)throw new IllegalStateException("No exact platform forwarder "+owner+"."+method.name+method.desc);
                    forwarded++;
                }
            }
            ClassNode entry=node(zip.getInputStream(zip.getEntry("org/vivecraft/"+loader+"/Vivecraft.class")).readAllBytes());
            String mod="Lnet/"+(loader.equals("forge")?"minecraftforge":"neoforged")+"/fml/common/Mod;";
            if(entry.visibleAnnotations==null||entry.visibleAnnotations.stream().noneMatch(a->a.desc.equals(mod)&&a.values.contains("vivecraft")))throw new IllegalStateException("Missing genuine Vivecraft @Mod annotation");
        }
        if(forwarded<10)throw new IllegalStateException("Incomplete platform forwarding inspection");
        System.out.println("loader="+loader);System.out.println("exactPlatformForwarders="+forwarded);System.out.println("genuineModEntrypoint=true");System.out.println("gameOrNativeCodeExecuted=false");
    }
}
