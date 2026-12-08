import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.util.*;
public class JavaSyntax {
 public static void main(String[] args) throws Exception {
  JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();DiagnosticCollector<JavaFileObject> diagnostics=new DiagnosticCollector<>();
  try(StandardJavaFileManager files=compiler.getStandardFileManager(diagnostics,null,null)){
   JavacTask task=(JavacTask)compiler.getTask(null,files,diagnostics,Arrays.asList("-proc:none"),null,files.getJavaFileObjects(args));task.parse();
   int errors=0;for(Diagnostic<?> d:diagnostics.getDiagnostics())if(d.getKind()==Diagnostic.Kind.ERROR){System.out.println(d);errors++;}
   if(errors>0)System.exit(1);System.out.println("Java syntax parsed: "+args.length+" files; 0 syntax errors. This is not Android type/link compilation.");
  }
 }
}
