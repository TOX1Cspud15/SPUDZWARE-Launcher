package net.spudzware.nativecore.runtime;
import java.io.*;import java.util.*;import java.util.zip.ZipFile;import org.json.JSONObject;
/** Read-only final JLI boundary check. Never repairs, downloads, selects or creates an instance. */
public final class QuestLaunchPreflight {
 private QuestLaunchPreflight(){}
 public static JSONObject verify(String[] argv,String expectedMain,File javaHome,File game,File natives,File assets,String index)throws Exception{
  if(argv==null||argv.length<4)throw new IOException("JLI arguments missing");for(String arg:argv)if(arg==null||arg.indexOf('\0')>=0)throw new IOException("JLI argument is null or contains NUL");
  if(!new File(argv[0]).getCanonicalFile().equals(new File(javaHome,"bin/java").getCanonicalFile()))throw new IOException("Java executable does not match the validated runtime root");
  require(new File(javaHome,"bin/java"),"Java executable",false);require(game,"Game directory",true);require(natives,"Native library directory",true);require(assets,"Asset directory",true);
  if(index==null||index.isEmpty()||index.contains("/")||index.contains("\\")||index.equals(".."))throw new IOException("Invalid asset index identity");require(new File(assets,"indexes/"+index+".json"),"Asset index",false);
  int cp=-1;for(int i=1;i<argv.length;i++)if(argv[i].equals("-cp")||argv[i].equals("-classpath")||argv[i].equals("--class-path")){if(cp!=-1)throw new IOException("Multiple JVM classpaths in final launch arguments");cp=i;}
  if(cp<0||cp+2>=argv.length)throw new IOException("JVM classpath or main class missing");String main=argv[cp+2];if(!main.equals(expectedMain))throw new IOException("Installed loader entrypoint mismatch: expected "+expectedMain+", found "+main);
  if(!main.matches("[A-Za-z_$][A-Za-z0-9_.$]+"))throw new IOException("Invalid installed loader main class");String entry=main.replace('.','/')+".class";boolean found=false;Set<String> unique=new HashSet<>();int count=0,duplicates=0;
  for(String value:argv[cp+1].split(":",-1)){if(value.isEmpty()||value.contains("\\")||!new File(value).isAbsolute())throw new IOException("Invalid Android classpath entry: "+RuntimeLog.safe(value));File jar=new File(value).getCanonicalFile();require(jar,"Classpath JAR",false);if(!unique.add(jar.getPath()))duplicates++;count++;
   try(ZipFile zip=new ZipFile(jar)){if(zip.getEntry(entry)!=null)found=true;}catch(IOException broken){throw new IOException("Unreadable classpath JAR: "+jar.getPath(),broken);}}
  if(!found)throw new IOException("Installed loader main class "+main+" is absent from all "+count+" classpath entries");
  return new JSONObject().put("classpathEntryCount",count).put("duplicateEntries",duplicates).put("mainClass",main).put("javaHome",javaHome.getCanonicalPath()).put("gameDirectory",game.getCanonicalPath()).put("assetIndex",index).put("nativeDirectory",natives.getCanonicalPath()).put("result","PASS");
 }
 private static void require(File path,String component,boolean directory)throws IOException{if(directory?!path.isDirectory():!path.isFile())throw new IOException(component+" missing: "+path.getAbsolutePath());if(!path.canRead())throw new IOException(component+" unreadable: "+path.getAbsolutePath());}
}
