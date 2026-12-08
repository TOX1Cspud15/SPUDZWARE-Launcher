package net.spudzware.nativecore;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Small compiled host check for the production-used policies; not Android acceptance. */
public final class IntegrationPolicyProbe {
    private static int count;
    private interface Checked {void run() throws Exception;}
    private static void check(boolean value){if(!value)throw new AssertionError("Check "+(count+1));count++;}
    private static void rejects(Checked job) throws Exception {try{job.run();}catch(Exception expected){count++;return;}throw new AssertionError("Expected rejection "+(count+1));}
    private static VRCompatibilityResolver.Result vr(String platform,String loader,String model,String abi,int java,int ram,boolean match,boolean xr,boolean jvm,boolean certified){return VRCompatibilityResolver.resolve(platform,"current-metadata-version",loader,model,abi,java,ram,match,xr,jvm,certified);}
    public static void main(String[] args) throws Exception {
        ServiceLoginPolicy.request("/api/auth/login","POST",false);count++;
        ServiceLoginPolicy.request("/api/launcher/local-host/servers","GET",true);count++;
        rejects(()->ServiceLoginPolicy.request("/api/auth/login","GET",false));
        rejects(()->ServiceLoginPolicy.request("/api/auth/login","POST",true));
        rejects(()->ServiceLoginPolicy.request("/api/auth/unknown","POST",false));
        rejects(()->ServiceLoginPolicy.request("/api/launcher/../auth/login","POST",false));
        rejects(()->ServiceLoginPolicy.request("/api/launcher/servers?token=private","GET",true));
        rejects(()->ServiceLoginPolicy.request("/api/launcher/servers\\escape","GET",true));
        check(ServiceLoginPolicy.email("  test@example.invalid  ").equals("test@example.invalid"));
        rejects(()->ServiceLoginPolicy.email("no-email"));rejects(()->ServiceLoginPolicy.email("a\n@example.invalid"));
        rejects(()->ServiceLoginPolicy.password(new char[0]));rejects(()->ServiceLoginPolicy.password(new char[1025]));
        rejects(()->ServiceLoginPolicy.identity(""));rejects(()->ServiceLoginPolicy.identity("id\n"));
        check(ServiceLoginPolicy.name("x".repeat(200)).length()==128);
        VRAccountInput input=new VRAccountInput();input.append(false,'a');input.append(false,'@');input.append(false,'b');check(input.email().equals("a@b"));
        for(char value:new char[]{'A','!','9'})input.append(true,value);check(input.masked().equals("•••"));check(!input.masked().contains("A!9"));
        char[] copy=input.password();input.clearPassword();check(input.password().length==0);check(Arrays.equals(copy,new char[]{'A','!','9'}));Arrays.fill(copy,'\0');
        input.erase(false);check(input.email().equals("a@"));input.clear();check(input.email().isEmpty());
        Set<Character> keys=new HashSet<>();for(int page=0;page<4;page++)for(int key=0;key<30;key++){char value=VRAccountInput.key(page,key);if(value!=0)keys.add(value);}check(keys.size()==95&&keys.contains('@')&&keys.contains('"')&&keys.contains(' '));check(VRAccountInput.key(4,0)==0);
        check(vr("windows","fabric","PC","x86_64",21,2048,true,true,true,false)==VRCompatibilityResolver.Result.VIVECRAFT_PC_COMPATIBLE);
        check(vr("windows","fabric","PC","x86_64",21,2048,false,true,true,false)==VRCompatibilityResolver.Result.VR_UNSUPPORTED);
        for(String model:new String[]{"Quest 2","Quest Pro","Quest 3","Quest 3S"})check(vr("quest","fabric",model,"arm64-v8a",21,768,true,true,false,false)==VRCompatibilityResolver.Result.QUEST_RUNTIME_REQUIRED);
        check(vr("quest","fabric","Quest 3","arm64-v8a",21,768,false,true,false,false)==VRCompatibilityResolver.Result.QUEST_RUNTIME_REQUIRED);
        check(vr("quest","fabric","Quest 3","x86_64",21,768,true,true,true,true)==VRCompatibilityResolver.Result.VR_UNSUPPORTED);
        check(vr("quest","fabric","Phone","arm64-v8a",21,768,true,true,true,true)==VRCompatibilityResolver.Result.VR_UNSUPPORTED);
        check(vr("quest","vanilla","Quest 3","arm64-v8a",21,768,true,true,true,true)==VRCompatibilityResolver.Result.VR_UNSUPPORTED);
        check(vr("quest","fabric","Quest 3","arm64-v8a",26,768,true,true,true,true)==VRCompatibilityResolver.Result.VR_UNSUPPORTED);
        check(vr("quest","fabric","Quest 3","arm64-v8a",21,256,true,true,true,true)==VRCompatibilityResolver.Result.VR_UNSUPPORTED);
        check(vr("quest","fabric","Quest 3","arm64-v8a",21,768,true,true,true,true)==VRCompatibilityResolver.Result.QUEST_OPENXR_COMPATIBLE);
        Path folder=Files.createTempDirectory("spudzware-public-metadata-");try{
            PublicMetadataCache cache=new PublicMetadataCache(folder.toFile());String url="https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";byte[] data="{\"versions\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            check(cache.read(url,1000,600)==null);cache.write(url,data,1000);check(Arrays.equals(cache.read(url,1100,600),data));check(cache.read(url,1700,600)==null);check(cache.read(url,900,600)==null);check(Arrays.equals(cache.read(url,1700,1000),data));
            rejects(()->cache.write("https://api.spudzware.net/api/auth/login",data,1000));rejects(()->cache.write(url,new byte[4*1024*1024+1],1000));
            File[] files=folder.toFile().listFiles();try(FileOutputStream out=new FileOutputStream(files[0])){out.write(0);}check(cache.read(url,1100,600)==null);
        }finally{try(java.util.stream.Stream<Path> paths=Files.walk(folder)){paths.sorted(Comparator.reverseOrder()).forEach(path->{try{Files.deleteIfExists(path);}catch(IOException e){throw new java.io.UncheckedIOException(e);}});}}
        System.out.println("PASS: "+count+" focused session/input/cache/VR policy checks. Android/Quest type compile and physical/live acceptance not run.");
    }
}
