package net.spudzware.input;

import java.lang.reflect.*;
import java.util.function.Predicate;

/** Uses Minecraft's camera ray and normal game-mode interaction methods on its own input-poll thread. */
final class PhoneTouchActions {
    private static Object miningMode,miningPosition;
    private static long keepAlive;
    private static Method find(Class<?> type,String name,int count)throws NoSuchMethodException{
        // Public interface defaults (e.g. BlockGetter.clip on ClientLevel) are
        // inherited methods too; getDeclaredMethods on superclasses misses them.
        for(Method m:type.getMethods())if(m.getName().equals(name)&&m.getParameterCount()==count){m.setAccessible(true);return m;}
        for(Class<?> c=type;c!=null;c=c.getSuperclass())for(Method m:c.getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterCount()==count){m.setAccessible(true);return m;}
        throw new NoSuchMethodException(type.getName()+"."+name);
    }
    private static Object call(Object o,String name,Object... args)throws ReflectiveOperationException{return find(o.getClass(),name,args.length).invoke(o,args);}
    private static Object field(Object o,String name)throws ReflectiveOperationException{
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(name);
    }
    private static Object construct(ClassLoader loader,String name,Class<?>[] types,Object... args)throws ReflectiveOperationException{return Class.forName(name,false,loader).getConstructor(types).newInstance(args);}
    private static double number(Object o,String name)throws ReflectiveOperationException{return ((Number)field(o,name)).doubleValue();}
    private static Object enumValue(ClassLoader loader,String name,String constant)throws ReflectiveOperationException{return Class.forName(name,false,loader).getField(constant).get(null);}
    static boolean supported(Object client){
        try{Object renderer=field(client,"gameRenderer"),camera=call(renderer,"mainCamera");find(camera.getClass(),"getViewRotationProjectionMatrix",1);find(field(client,"gameMode").getClass(),"continueDestroyBlock",2);return true;}
        catch(ReflectiveOperationException|RuntimeException missing){return false;}
    }
    static void stop()throws ReflectiveOperationException{try{if(miningMode!=null)call(miningMode,"stopDestroyBlock");}finally{miningMode=miningPosition=null;}}
    static void tick(Object client,String command)throws ReflectiveOperationException{
        long now=System.nanoTime();
        if(command==null||command.isEmpty()){if(miningMode!=null&&now-keepAlive>250_000_000L)stop();return;}
        if(command.equals("stop")){stop();return;}
        String[] p=command.split(",",-1);if(p.length!=3||!(p[0].equals("hold")||p[0].equals("tap")))return;
        float x=Float.parseFloat(p[1]),y=Float.parseFloat(p[2]);if(!Float.isFinite(x)||!Float.isFinite(y)||x<0||x>1||y<0||y>1)return;
        if(!Boolean.TRUE.equals(call(client,"isSameThread"))||Boolean.TRUE.equals(call(client,"isPaused"))){stop();return;}
        Object player=field(client,"player"),level=field(client,"level"),mode=field(client,"gameMode");if(player==null||level==null||mode==null){stop();return;}
        ClassLoader loader=client.getClass().getClassLoader();Object camera=call(field(client,"gameRenderer"),"mainCamera");
        Object matrix=construct(loader,"org.joml.Matrix4f",new Class<?>[0]);call(camera,"getViewRotationProjectionMatrix",matrix);call(matrix,"invert");
        Object direction=construct(loader,"org.joml.Vector3f",new Class<?>[]{float.class,float.class,float.class},x*2-1,1-y*2,.5f);
        // Exact vector overload: JOML also has transformProject(Vector4f), so arity alone is insufficient.
        matrix.getClass().getMethod("transformProject",direction.getClass()).invoke(matrix,direction);call(direction,"normalize");
        Object start=call(camera,"position");double sx=number(start,"x"),sy=number(start,"y"),sz=number(start,"z");
        double blockReach=((Number)call(player,"blockInteractionRange")).doubleValue(),entityReach=((Number)call(player,"entityInteractionRange")).doubleValue();
        if(!Double.isFinite(blockReach)||!Double.isFinite(entityReach)||blockReach<0||entityReach<0)return;
        // Use the actual attribute ranges, never extend them to reach a tapped distant block.
        double range=Math.max(blockReach,entityReach),dx=number(direction,"x"),dy=number(direction,"y"),dz=number(direction,"z");
        if(!Double.isFinite(dx)||!Double.isFinite(dy)||!Double.isFinite(dz))return;
        Object blockEnd=construct(loader,"net.minecraft.world.phys.Vec3",new Class<?>[]{double.class,double.class,double.class},sx+dx*blockReach,sy+dy*blockReach,sz+dz*blockReach);
        Object clipBlock=enumValue(loader,"net.minecraft.world.level.ClipContext$Block","OUTLINE"),clipFluid=enumValue(loader,"net.minecraft.world.level.ClipContext$Fluid","NONE");
        Class<?> entityType=Class.forName("net.minecraft.world.entity.Entity",false,loader);
        Object clip=construct(loader,"net.minecraft.world.level.ClipContext",new Class<?>[]{start.getClass(),start.getClass(),((Enum<?>)clipBlock).getDeclaringClass(),((Enum<?>)clipFluid).getDeclaringClass(),entityType},start,blockEnd,clipBlock,clipFluid,player);
        Object block=call(level,"clip",clip),kind=call(block,"getType");boolean hitBlock="BLOCK".equals(((Enum<?>)kind).name());
        Object hand=enumValue(loader,"net.minecraft.world.InteractionHand","MAIN_HAND");
        if(p[0].equals("hold")){
            keepAlive=now;if(!hitBlock){stop();return;}
            Object pos=call(block,"getBlockPos"),face=call(block,"getDirection");
            if(miningMode!=mode||!pos.equals(miningPosition)){stop();call(mode,"startDestroyBlock",pos,face);miningMode=mode;miningPosition=pos;}
            else call(mode,"continueDestroyBlock",pos,face);
            call(player,"swing",hand);return;
        }
        stop();
        Object end=construct(loader,"net.minecraft.world.phys.Vec3",new Class<?>[]{double.class,double.class,double.class},sx+dx*range,sy+dy*range,sz+dz*range);
        Object box=construct(loader,"net.minecraft.world.phys.AABB",new Class<?>[]{double.class,double.class,double.class,double.class,double.class,double.class},Math.min(sx,sx+dx*range)-1,Math.min(sy,sy+dy*range)-1,Math.min(sz,sz+dz*range)-1,Math.max(sx,sx+dx*range)+1,Math.max(sy,sy+dy*range)+1,Math.max(sz,sz+dz*range)+1);
        double distance=entityReach*entityReach;
        if(hitBlock){Object at=call(block,"getLocation");double bx=number(at,"x")-sx,by=number(at,"y")-sy,bz=number(at,"z")-sz;distance=Math.min(distance,bx*bx+by*by+bz*bz);}
        Predicate<Object> pickable=e->{try{return e!=player&&!Boolean.TRUE.equals(call(e,"isSpectator"))&&Boolean.TRUE.equals(call(e,"isPickable"));}catch(ReflectiveOperationException failure){return false;}};
        Class<?> util=Class.forName("net.minecraft.world.entity.projectile.ProjectileUtil",false,loader);
        Object entityHit=util.getMethod("getEntityHitResult",entityType,start.getClass(),start.getClass(),box.getClass(),Predicate.class,double.class).invoke(null,player,start,end,box,pickable,distance);
        if(entityHit!=null){call(mode,"attack",player,call(entityHit,"getEntity"));call(player,"swing",hand);return;}
        Object stack=call(player,"getMainHandItem"),item=call(stack,"getItem");
        if(hitBlock&&Class.forName("net.minecraft.world.item.BlockItem",false,loader).isInstance(item)){
            call(mode,"useItemOn",player,hand,block);call(player,"swing",hand);
        }
    }
}
