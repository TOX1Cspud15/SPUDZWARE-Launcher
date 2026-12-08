package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.runtime.vr.QuestTemporaryStopPatch;
import org.junit.Test;import org.objectweb.asm.*;import java.util.*;import static org.junit.Assert.*;
/** Execute transformed bytecode under the real host JVM verifier, with explicit XR doubles. */
public class QuestStopJvm4036Test implements Opcodes {
 private static final String EVENT="org/lwjgl/openxr/XrEventDataSessionStateChanged",SESSION="org/lwjgl/openxr/XrSession",XR="org/lwjgl/openxr/XR10",PROVIDER="fixture/QuestProvider";
 private static ClassWriter type(String name){ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);w.visit(V1_8,ACC_PUBLIC,name,null,"java/lang/Object",null);return w;}
 private static void constructor(ClassWriter w){MethodVisitor m=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);m.visitCode();m.visitVarInsn(ALOAD,0);m.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();}
 @Test public void stoppingPatchPassesJvmVerificationAndCannotCloseOrReactivateGame()throws Exception{
  Map<String,byte[]> classes=new HashMap<>();
  ClassWriter event=type(EVENT);event.visitField(ACC_PUBLIC,"value","I",null,null).visitEnd();
  MethodVisitor m=event.visitMethod(ACC_PUBLIC,"<init>","(I)V",null,null);m.visitCode();m.visitVarInsn(ALOAD,0);m.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);m.visitVarInsn(ALOAD,0);m.visitVarInsn(ILOAD,1);m.visitFieldInsn(PUTFIELD,EVENT,"value","I");m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();
  m=event.visitMethod(ACC_PUBLIC,"state","()I",null,null);m.visitCode();m.visitVarInsn(ALOAD,0);m.visitFieldInsn(GETFIELD,EVENT,"value","I");m.visitInsn(IRETURN);m.visitMaxs(0,0);m.visitEnd();event.visitEnd();classes.put(EVENT.replace('/','.'),event.toByteArray());
  ClassWriter session=type(SESSION);constructor(session);session.visitEnd();classes.put(SESSION.replace('/','.'),session.toByteArray());
  ClassWriter xr=type(XR);m=xr.visitMethod(ACC_PUBLIC|ACC_STATIC,"xrEndSession","(L"+SESSION+";)I",null,null);m.visitCode();m.visitInsn(ICONST_0);m.visitInsn(IRETURN);m.visitMaxs(0,0);m.visitEnd();xr.visitEnd();classes.put(XR.replace('/','.'),xr.toByteArray());
  ClassWriter provider=type(PROVIDER);constructor(provider);provider.visitField(ACC_PUBLIC,"isActive","Z",null,null).visitEnd();provider.visitField(ACC_PUBLIC,"session","L"+SESSION+";",null,null).visitEnd();provider.visitField(ACC_PUBLIC|ACC_STATIC,"stopCalls","I",null,null).visitEnd();
  m=provider.visitMethod(ACC_PUBLIC,"logError","(ILjava/lang/String;[Ljava/lang/String;)V",null,null);m.visitCode();m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();
  m=provider.visitMethod(ACC_PUBLIC,"sessionChanged","(L"+EVENT+";)V",null,null);m.visitCode();m.visitVarInsn(ALOAD,1);m.visitMethodInsn(INVOKEVIRTUAL,EVENT,"state","()I",false);m.visitVarInsn(ISTORE,2);m.visitVarInsn(ILOAD,2);
  Label done=new Label(),ready=new Label(),focused=new Label(),stopping=new Label();m.visitTableSwitchInsn(1,8,done,done,ready,done,focused,focused,stopping,done,done);
  m.visitLabel(ready);m.visitVarInsn(ALOAD,0);m.visitInsn(ICONST_1);m.visitFieldInsn(PUTFIELD,PROVIDER,"isActive","Z");m.visitJumpInsn(GOTO,done);
  m.visitLabel(stopping);m.visitVarInsn(ALOAD,0);m.visitInsn(ICONST_0);m.visitFieldInsn(PUTFIELD,PROVIDER,"isActive","Z");m.visitVarInsn(ALOAD,0);m.visitFieldInsn(GETFIELD,PROVIDER,"session","L"+SESSION+";");m.visitMethodInsn(INVOKESTATIC,XR,"xrEndSession","(L"+SESSION+";)I",false);m.visitVarInsn(ISTORE,3);
  m.visitVarInsn(ALOAD,0);m.visitVarInsn(ILOAD,3);m.visitLdcInsn("xrEndSession");m.visitInsn(ICONST_1);m.visitTypeInsn(ANEWARRAY,"java/lang/String");m.visitInsn(DUP);m.visitInsn(ICONST_0);m.visitLdcInsn("XR_SESSION_STATE_STOPPING");m.visitInsn(AASTORE);m.visitMethodInsn(INVOKEVIRTUAL,PROVIDER,"logError","(ILjava/lang/String;[Ljava/lang/String;)V",false);
  m.visitFieldInsn(GETSTATIC,PROVIDER,"stopCalls","I");m.visitInsn(ICONST_1);m.visitInsn(IADD);m.visitFieldInsn(PUTSTATIC,PROVIDER,"stopCalls","I");m.visitJumpInsn(GOTO,focused);
  m.visitLabel(focused);m.visitVarInsn(ALOAD,0);m.visitInsn(ICONST_1);m.visitFieldInsn(PUTFIELD,PROVIDER,"isActive","Z");m.visitJumpInsn(GOTO,done);m.visitLabel(done);m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();provider.visitEnd();
  classes.put(PROVIDER.replace('/','.'),QuestTemporaryStopPatch.apply(provider.toByteArray()));
  ClassLoader loader=new ClassLoader(getClass().getClassLoader()){
   @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{Class<?> found=findLoadedClass(name);if(found==null){byte[] bytes=classes.get(name);found=bytes==null?super.loadClass(name,false):defineClass(name,bytes,0,bytes.length);}if(resolve)resolveClass(found);return found;}
  };
  Class<?> eventType=loader.loadClass(EVENT.replace('/','.')),type=loader.loadClass(PROVIDER.replace('/','.'));Object object=type.getConstructor().newInstance();
  type.getField("isActive").setBoolean(object,true);type.getMethod("sessionChanged",eventType).invoke(object,eventType.getConstructor(int.class).newInstance(6));assertFalse(type.getField("isActive").getBoolean(object));assertEquals(0,type.getField("stopCalls").getInt(null));
  type.getMethod("sessionChanged",eventType).invoke(object,eventType.getConstructor(int.class).newInstance(2));assertTrue(type.getField("isActive").getBoolean(object));
 }
}
