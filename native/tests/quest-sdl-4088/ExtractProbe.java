import java.nio.file.*;
import java.util.zip.*;
public class ExtractProbe {
 public static void main(String[] args)throws Exception{
  try(ZipFile z=new ZipFile(args[0])){Files.write(Path.of(args[1]),QuestSdlContextPatch.probe(z.getInputStream(z.getEntry(QuestSdlContextPatch.ENTRY)).readAllBytes()));}
 }
}
