import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Static vanilla-target checks. Injection ordinals and runtime mixin execution still need a game test. */
public final class ValidateVivecraftMixins {
    static Map<String,ClassNode> game=new HashMap<>(),mod=new HashMap<>();
    static List<String> problems=new ArrayList<>();static int checked;
    static Map<String,ClassNode> load(String file)throws Exception{
        Map<String,ClassNode> out=new HashMap<>();try(ZipFile z=new ZipFile(file)){for(ZipEntry e:Collections.list(z.entries()))if(e.getName().endsWith(".class")){
            ClassNode c=new ClassNode();new ClassReader(z.getInputStream(e)).accept(c,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);out.put(c.name,c);
        }}return out;
    }
    static Object value(AnnotationNode a,String key){if(a.values!=null)for(int i=0;i<a.values.size();i+=2)if(a.values.get(i).equals(key))return a.values.get(i+1);return null;}
    static List<AnnotationNode> annotations(List<AnnotationNode> a,List<AnnotationNode> b){List<AnnotationNode> out=new ArrayList<>();if(a!=null)out.addAll(a);if(b!=null)out.addAll(b);return out;}
    static boolean member(String owner,String name,String desc,boolean field,Set<String> seen){
        if(owner==null||!seen.add(owner))return false;ClassNode c=game.get(owner);if(c==null)return false;
        if(field){for(FieldNode f:c.fields)if(f.name.equals(name)&&(desc==null||f.desc.equals(desc)))return true;}
        else{for(MethodNode m:c.methods)if((name.endsWith("*")?m.name.startsWith(name.substring(0,name.length()-1)):m.name.equals(name))&&(desc==null||m.desc.equals(desc)))return true;}
        if(name.equals("<init>"))return false;
        if(member(c.superName,name,desc,field,seen))return true;for(String parent:c.interfaces)if(member(parent,name,desc,field,seen))return true;return false;
    }
    static void check(String origin,String target,String name,String desc,boolean field,String kind){
        checked++;if(!member(target,name,desc,field,new HashSet<>()))problems.add(origin+"\t"+kind+"\t"+target+"\t"+name+"\t"+desc);
    }
    static List<String> strings(Object value){if(value instanceof String s)return List.of(s);if(value instanceof List<?> list){List<String> out=new ArrayList<>();for(Object x:list)out.add(String.valueOf(x));return out;}return List.of();}
    static void at(String origin,Object object){
        if(object instanceof List<?> list){for(Object x:list)at(origin,x);return;}if(!(object instanceof AnnotationNode a))return;
        Object v=value(a,"target");if(v instanceof String s&&s.startsWith("L")&&s.contains(";")){
            String target=s.substring(1,s.indexOf(';')),rest=s.substring(s.indexOf(';')+1);if(!game.containsKey(target))return;
            if(rest.contains("(")){int start=rest.indexOf('(');check(origin,target,rest.substring(0,start),rest.substring(start),false,"AT_METHOD");}
            else if(rest.contains(":")){int start=rest.indexOf(':');check(origin,target,rest.substring(0,start),rest.substring(start+1),true,"AT_FIELD");}
        }
    }
    public static void main(String[] args)throws Exception{
        game=load(args[0]);mod=load(args[1]);if(args.length>3)for(var e:load(args[3]).entrySet())game.putIfAbsent(e.getKey(),e.getValue());
        for(ClassNode c:mod.values()){
            if(!c.name.startsWith("org/vivecraft/mixin/"))continue;List<String> targets=new ArrayList<>();
            for(AnnotationNode a:annotations(c.visibleAnnotations,c.invisibleAnnotations))if(a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")){
                Object types=value(a,"value");if(types instanceof List<?> list)for(Object t:list)targets.add(((Type)t).getInternalName());
                for(String t:strings(value(a,"targets")))targets.add(t.replace('.','/'));
            }
            for(String target:targets){
                if(!game.containsKey(target))continue;
                for(FieldNode f:c.fields)for(AnnotationNode a:annotations(f.visibleAnnotations,f.invisibleAnnotations))if(a.desc.endsWith("/Shadow;"))check(c.name,target,f.name,f.desc,true,"SHADOW_FIELD");
                for(MethodNode m:c.methods)for(AnnotationNode a:annotations(m.visibleAnnotations,m.invisibleAnnotations)){
                    if(a.desc.endsWith("/Shadow;")||a.desc.endsWith("/Overwrite;"))check(c.name,target,m.name,m.desc,false,"SHADOW_METHOD");
                    if(a.desc.endsWith("/Accessor;")){
                        String name=(String)value(a,"value");if(name==null||name.isEmpty()){name=m.name.replaceFirst("^(get|set|is)","");name=Character.toLowerCase(name.charAt(0))+name.substring(1);}
                        Type[] params=Type.getArgumentTypes(m.desc);String desc=params.length>0?params[0].getDescriptor():Type.getReturnType(m.desc).getDescriptor();check(c.name,target,name,desc,true,"ACCESSOR");
                    }
                    for(String selector:strings(value(a,"method"))){int p=selector.indexOf('(');String name=p<0?selector:selector.substring(0,p);check(c.name,target,name,p<0?null:selector.substring(p),false,"INJECT_SELECTOR");}
                    at(c.name,value(a,"at"));Object slices=value(a,"slice");if(slices instanceof List<?> list)for(Object x:list)if(x instanceof AnnotationNode slice){at(c.name,value(slice,"from"));at(c.name,value(slice,"to"));}
                }
            }
        }
        Collections.sort(problems);Files.write(Path.of(args[2]),problems);System.out.println("Static target/member checks: "+checked+"; unresolved: "+problems.size());
    }
}
