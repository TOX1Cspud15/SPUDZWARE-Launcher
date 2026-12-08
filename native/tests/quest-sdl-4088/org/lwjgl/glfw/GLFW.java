package org.lwjgl.glfw;
/** Instrumented stand-in: represents the legacy bridge, not a headset graphics context. */
public class GLFW {
    public static long mainContext=0;
    public static int calls;
    public static void glfwMakeContextCurrent(long context){calls++;if(context==0)throw new IllegalStateException("legacy null bridge would be entered");}
}
