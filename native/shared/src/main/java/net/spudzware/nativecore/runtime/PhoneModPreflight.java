package net.spudzware.nativecore.runtime;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import org.objectweb.asm.*;

/** Read declared Sodium boot requirements without loading or executing any mod class. Phone only. */
public final class PhoneModPreflight {
    private PhoneModPreflight(){}
    private static Map<String,Object> constants(ZipFile jar,String path)throws IOException {
        ZipEntry entry=jar.getEntry(path);if(entry==null)return Collections.emptyMap();
        ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=jar.getInputStream(entry)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>1024*1024)throw new IOException("Mod runtime requirement class exceeds limit");out.write(b,0,n);}}
        Map<String,Object> values=new HashMap<>();
        try{new ClassReader(out.toByteArray()).accept(new ClassVisitor(Opcodes.ASM9){@Override public FieldVisitor visitField(int access,String name,String desc,String signature,Object value){if(value!=null)values.put(name,value);return null;}},ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);}
        catch(IllegalArgumentException bad){throw new IOException("Cannot inspect mod runtime requirements: "+jar.getName(),bad);}return values;
    }
    public static void check(Collection<File> mods,JSONArray classpath)throws Exception {
        Map<File,String> requirements=new LinkedHashMap<>();
        for(File mod:mods)try(ZipFile jar=new ZipFile(mod)){
            Object expected=constants(jar,"net/caffeinemc/mods/sodium/client/compatibility/checks/PreLaunchChecks.class").get("REQUIRED_LWJGL_VERSION");
            if(expected instanceof String&&((String)expected).matches("[0-9]+\\.[0-9]+\\.[0-9]+"))requirements.put(mod,(String)expected);
        }
        if(requirements.isEmpty())return;
        String actual=null;
        for(int n=0;n<classpath.length();n++){File file=new File(classpath.getString(n));if(!file.isFile())continue;try(ZipFile jar=new ZipFile(file)){
            Map<String,Object> values=constants(jar,"org/lwjgl/Version.class");
            if(values.containsKey("VERSION_MAJOR")&&values.containsKey("VERSION_MINOR")&&values.containsKey("VERSION_REVISION")){actual=values.get("VERSION_MAJOR")+"."+values.get("VERSION_MINOR")+"."+values.get("VERSION_REVISION");break;}
        }}
        if(actual==null)throw new IOException("Cannot verify the LWJGL runtime required by Sodium. No mod files have been removed.");
        for(Map.Entry<File,String> requirement:requirements.entrySet())if(!actual.equals(requirement.getValue()))throw new IOException("Sodium cannot start with this phone runtime. "+requirement.getKey().getName()+" requires LWJGL "+requirement.getValue()+", but the selected Android bridge is "+actual+". Disable Sodium and mods depending on it (such as Iris), or use a compatible Android build. Files and worlds are preserved; Repair cannot resolve this graphics compatibility requirement.");
    }
    public static void check(File game,JSONObject receipt)throws Exception {
        File[] files=new File(game,"mods").listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".jar"));
        if(files!=null&&files.length>0)check(Arrays.asList(files),receipt.getJSONArray("classpath"));
    }
}
