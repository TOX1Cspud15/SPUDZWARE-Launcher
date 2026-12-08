import java.lang.reflect.*;
public class ProbeRunner {
 public static void main(String[] args)throws Exception{
  if(args[0].equals("quest"))System.setProperty("spudzware.vr.profile","fixture/profile.json");
  org.lwjgl.glfw.GLFW.mainContext=Long.parseLong(args[1]);boolean failed=false;
  try{Class.forName("ContextProbe").getMethod("fixPojavGLContext").invoke(null);}catch(InvocationTargetException e){failed=true;}
  int calls=org.lwjgl.glfw.GLFW.calls;
  if(calls!=Integer.parseInt(args[2])||failed!=Boolean.parseBoolean(args[3]))throw new AssertionError("calls="+calls+" failed="+failed);
  System.out.println("PASS calls="+calls+" failed="+failed+" mainContext="+org.lwjgl.glfw.GLFW.mainContext);
 }
}
