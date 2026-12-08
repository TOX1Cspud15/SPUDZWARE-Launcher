import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Compare all class structure/bytecode except the explicitly corrected method. */
public class VerifyContextMethods {
    private static byte[] remaining(byte[] bytes) {
        ClassNode c=new ClassNode();new ClassReader(bytes).accept(c,0);
        if(!c.methods.removeIf(m->m.name.equals("fixPojavGLContext")&&m.desc.equals("()V")))throw new AssertionError("Missing corrected method");
        ClassWriter w=new ClassWriter(0);c.accept(w);return w.toByteArray();
    }
    public static void main(String[] args)throws Exception {
        if(!Arrays.equals(remaining(Files.readAllBytes(Path.of(args[0]))),remaining(Files.readAllBytes(Path.of(args[1])))))throw new AssertionError("Unrelated class members changed");
        System.out.println("PASS: every other method, field and class attribute preserved");
    }
}
