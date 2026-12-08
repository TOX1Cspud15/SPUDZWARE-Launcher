import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.tools.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Parse only: verifies preserved methods without classpath resolution or lambda numbering. */
public final class MethodSourceAudit {
 public static void main(String[] args)throws Exception {
  JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
  try(StandardJavaFileManager files=compiler.getStandardFileManager(null,null,StandardCharsets.UTF_8)) {
   JavacTask task=(JavacTask)compiler.getTask(null,files,null,List.of("-proc:none"),null,files.getJavaFileObjects(args));
   for(CompilationUnitTree unit:task.parse())new TreeScanner<Void,Void>() {
    public Void visitMethod(MethodTree method,Void unused) {
     String signature=method.getName()+"("+String.join(",",method.getParameters().stream().map(p->p.getType().toString()).toList())+")";
     try {
      byte[] digest=MessageDigest.getInstance("SHA-256").digest(method.toString().getBytes(StandardCharsets.UTF_8));
      System.out.println(signature+"\t"+HexFormat.of().formatHex(digest));
     }catch(Exception e){throw new RuntimeException(e);}
     return null;
    }
   }.scan(unit,null);
  }
 }
}
