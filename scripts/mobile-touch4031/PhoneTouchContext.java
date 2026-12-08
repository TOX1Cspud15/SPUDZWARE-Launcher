package net.spudzware.input;

import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.lwjgl.glfw.CallbackBridge;

/** Game input context; cross-VM clipboard transport never runs on SDL's thread. */
public final class PhoneTouchContext {
    private static final ExecutorService transport=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"SPUDZWARE-touch-transport");thread.setDaemon(true);return thread;});
    private static Future<String> pending;
    private static long submitted;
    private static String exchange(byte[] packet) throws InterruptedException,ExecutionException {
        // The legacy JNI clipboard bridge detaches from ART on return. SDL caches
        // its ART JNIEnv on the render thread, so this transport must own a thread.
        // Keep at most one call in flight if Android is slow or backgrounded.
        String command=null;
        if(pending!=null){
            if(!pending.isDone())return null;
            try{String received=pending.get();if(System.nanoTime()-submitted<250_000_000L)command=received;}
            finally{pending=null;}
        }
        submitted=System.nanoTime();pending=transport.submit(()->CallbackBridge.nativeClipboard(2010,packet));
        return command;
    }
    private static long next;private static String lastFailure="";
    private static Class<?> minecraft,blockItem;
    private static final Map<String,Method> methods=new HashMap<>();
    private static final Map<String,Field> fields=new HashMap<>();
    private PhoneTouchContext(){}
    private static Class<?> find(ClassLoader loader,String... names)throws ClassNotFoundException{
        for(String name:names)try{return Class.forName(name,false,loader);}catch(ClassNotFoundException ignored){}
        throw new ClassNotFoundException(names[0]);
    }
    private static Method method(Class<?> type,String... names)throws NoSuchMethodException{
        String key=type.getName()+Arrays.toString(names);Method m=methods.get(key);if(m!=null)return m;
        for(String name:names)try{m=type.getMethod(name);m.setAccessible(true);methods.put(key,m);return m;}catch(NoSuchMethodException ignored){}
        throw new NoSuchMethodException(key);
    }
    private static Object field(Object target,String... names)throws ReflectiveOperationException{
        Class<?> type=target.getClass();String key=type.getName()+Arrays.toString(names);Field f=fields.get(key);
        if(f==null){for(Class<?> c=type;c!=null&&f==null;c=c.getSuperclass())for(String name:names)try{f=c.getDeclaredField(name);f.setAccessible(true);break;}catch(NoSuchFieldException ignored){}
            if(f==null)throw new NoSuchFieldException(key);fields.put(key,f);}
        return f.get(target);
    }
    private static Object invoke(Object target,String... names)throws ReflectiveOperationException{return method(target.getClass(),names).invoke(target);}
    public static void poll(){
        long now=System.nanoTime();if(now<next)return;next=now+50_000_000L;
        try{
            if(minecraft==null){ClassLoader loader=Thread.currentThread().getContextClassLoader();minecraft=find(loader,"net.minecraft.client.Minecraft","net.minecraft.class_310");blockItem=find(loader,"net.minecraft.world.item.BlockItem","net.minecraft.class_1747");}
            Object client=method(minecraft,"getInstance","method_1551").invoke(null);if(client==null)return;
            Object window=invoke(client,"getWindow","method_22683");
            int w=((Number)invoke(window,"getGuiScaledWidth","method_4486")).intValue(),h=((Number)invoke(window,"getGuiScaledHeight","method_4502")).intValue();
            Object player=field(client,"player","field_1724"),hit=field(client,"hitResult","field_1765");
            int target=-1;boolean block=false,hide=false;
            if(player!=null){
                if(hit!=null){Object kind=invoke(hit,"getType","method_17783");if(kind instanceof Enum){int ordinal=((Enum<?>)kind).ordinal();if(ordinal>=0&&ordinal<=2)target=ordinal;}}
                Object stack=invoke(player,"getMainHandItem","method_6047"),item=invoke(stack,"getItem","method_7909");block=blockItem.isInstance(item);
            }
            try{hide=Boolean.TRUE.equals(field(field(client,"options","field_1690"),"hideGui","field_1842"));}catch(ReflectiveOperationException absent){try{hide=Boolean.TRUE.equals(invoke(field(field(client,"gui"),"hud"),"isHidden"));}catch(ReflectiveOperationException unsupportedHud){hide=true;}}
            boolean point=PhoneTouchActions.supported(client);
            String packet="1,"+(player!=null?1:0)+","+target+","+(block?1:0)+","+w+","+h+","+(hide?1:0)+","+(point?1:0);
            byte[] ascii=packet.getBytes(StandardCharsets.US_ASCII);
            String command=exchange(Arrays.copyOf(ascii,ascii.length+1));
            if(point)PhoneTouchActions.tick(client,command);
        }catch(InterruptedException interrupted){Thread.currentThread().interrupt();
        }catch(ExecutionException|ReflectiveOperationException|RuntimeException|LinkageError unsupported){
            // Explicit Attack/Place controls remain usable on an unmapped client. Never guess a target.
            String failure=unsupported.getClass().getSimpleName()+": "+unsupported.getMessage();if(!failure.equals(lastFailure)){lastFailure=failure;System.err.println("SPUDZWARE-TOUCH: "+failure);}
            try{PhoneTouchActions.stop();}catch(ReflectiveOperationException ignored){}
            next=now+1_000_000_000L;
        }
    }
}
