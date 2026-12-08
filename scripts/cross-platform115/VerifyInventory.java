package net.spudzware.nativecore.runtime.vr;
import java.nio.file.*;import java.io.*;import java.util.*;import java.util.zip.*;
import org.json.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import org.objectweb.asm.tree.analysis.*;
public class VerifyInventory {
 public static void main(String[] args)throws Exception {
  Path root=Path.of(args[0]),prior=root.resolve("Build/quest-radial4135"),assets=prior.resolve("baseline/assets"),output=root.resolve("Build/cross-quest4136/ports");
  JSONArray rows=new JSONObject(Files.readString(assets.resolve("quest-vivecraft-components.json"))).getJSONArray("components");int checked=0,scale=0;
  for(int i=0;i<rows.length();i++){
   JSONObject row=rows.getJSONObject(i),artifact=row.getJSONObject("artifact");String asset=artifact.optString("asset");File source=(asset.isEmpty()?prior.resolve("upstream").resolve(artifact.getString("filename")):assets.resolve(asset)).toFile();long deadline=System.nanoTime()+90_000_000_000L;
   File port=VrArchivePort.install(source,output.toFile(),artifact,row.getJSONObject("adapterContract"),deadline);
   try(ZipFile zip=new ZipFile(port)){
    ZipEntry entry=zip.getEntry(QuestQuickSettings.SCREEN+".class");if(entry==null)throw new AssertionError("Missing quick settings: "+source);
    ClassNode screen=new ClassNode();new ClassReader(zip.getInputStream(entry)).accept(screen,0);
    for(MethodNode method:screen.methods)new Analyzer<>(new BasicVerifier()).analyze(screen.name,method);
    boolean hasScale=screen.methods.stream().flatMap(m->Arrays.stream(m.instructions.toArray())).anyMatch(insn->insn instanceof FieldInsnNode f&&f.name.equals("GUI_SCALE"));
    if(hasScale)scale++;checked++;
   }
  }
  if(checked!=40||scale==0)throw new AssertionError("Unexpected inventory coverage "+checked+" / "+scale);
  System.out.println(checked+" pinned Vivecraft providers verified; "+scale+" expose GUI scale; all generated settings methods passed bytecode analysis.");
 }
}
