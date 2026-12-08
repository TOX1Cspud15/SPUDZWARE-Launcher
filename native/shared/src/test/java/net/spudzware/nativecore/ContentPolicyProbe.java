package net.spudzware.nativecore;
import java.io.*;import java.util.zip.*;

/** Focused host-JVM checks. No Android device/service/network success implied. */
public final class ContentPolicyProbe {
    interface Check{void run() throws Exception;}private static int tests;
    private static void reject(Check check) throws Exception{try{check.run();}catch(Exception expected){tests++;return;}throw new AssertionError("Unsafe input accepted");}
    private static void archive(File file,String name) throws Exception{try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(file))){out.putNextEntry(new ZipEntry(name));out.write(new byte[]{1,2,3});out.closeEntry();}}
    public static void main(String[] args) throws Exception {
        ContentPolicy.url("https://api.modrinth.com/v2/search",false);ContentPolicy.url("https://cdn.modrinth.com/data/test/file.jar",true);tests++;
        reject(()->ContentPolicy.url("https://cdn.modrinth.com.evil.test/file.jar",true));reject(()->ContentPolicy.url("http://cdn.modrinth.com/file.jar",true));reject(()->ContentPolicy.url("https://secret@cdn.modrinth.com/file.jar",true));reject(()->ContentPolicy.url("https://api.spudzware.net/file.jar",true));
        reject(()->ContentPolicy.fileName("../world.jar"));reject(()->ContentPolicy.archivePath("overrides/../../world"));reject(()->ContentPolicy.archivePath("C:/world"));
        if(!ContentPolicy.compatibility("quest","fabric",21,1024).contains("Unsupported"))throw new AssertionError();tests++;
        File file=File.createTempFile("spudzware-content-",".jar");try{archive(file,"fabric.mod.json");ContentPolicy.inspect(file,false);tests++;archive(file,"../escape");reject(()->ContentPolicy.inspect(file,false));archive(file,"native/windows.dll");reject(()->ContentPolicy.inspect(file,false));archive(file,"nested/library.jar");reject(()->ContentPolicy.inspect(file,false));archive(file,"modrinth.index.json");ContentPolicy.inspect(file,true);tests++;archive(file,"readme.txt");reject(()->ContentPolicy.inspect(file,true));}finally{file.delete();}
        System.out.println(tests+" native content policy checks passed.");
    }
}
