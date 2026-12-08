package net.spudzware.nativecore.runtime.vr;
import java.io.IOException;import java.security.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Audited 1.20.1 classes only. Secondary stopped-frame guard, not proof of the black-display cause. */
public final class QuestStoppedFramePatch {
 private static final String P="org/vivecraft/client_vr/provider/openxr/MCOpenXR",R="org/vivecraft/client_vr/provider/openxr/OpenXRStereoRenderer";
 private QuestStoppedFramePatch(){}
 public static byte[] apply(String path,byte[] bytes)throws IOException{
  String pin=path.equals(P+".class")?"86919a1e9828f7c16446cfda78eaf304c13f7c44d1fbbcf51c110ecafa0de43a":path.equals(R+".class")?"1031f28376e175e2636b3c6eb1fd9af9c9ce839f93dba120bde483c838851a00":"";if(pin.isEmpty())return bytes;
  try{if(!net.spudzware.nativecore.runtime.RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(pin))return bytes;}catch(NoSuchAlgorithmException e){throw new IOException(e);}
  ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,0);int changed=0;
  for(MethodNode m:type.methods){boolean provider=type.name.equals(P)&&m.name.equals("poll")&&m.desc.equals("(J)V"),renderer=type.name.equals(R)&&((m.name.equals("setupRenderConfiguration")&&m.desc.equals("(Z)V"))||(m.name.equals("endFrame")&&m.desc.equals("()V")));if(!provider&&!renderer)continue;
   InsnList g=new InsnList();LabelNode active=new LabelNode();g.add(new VarInsnNode(Opcodes.ALOAD,0));if(provider)g.add(new FieldInsnNode(Opcodes.GETFIELD,P,"isActive","Z"));else{g.add(new FieldInsnNode(Opcodes.GETFIELD,R,"openxr","L"+P+";"));g.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,P,"isActive","()Z",false));}g.add(new JumpInsnNode(Opcodes.IFNE,active));g.add(new InsnNode(Opcodes.RETURN));g.add(active);g.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));m.instructions.insert(g);changed++;
  }
  if(changed!=(type.name.equals(P)?1:2))throw new IOException("Audited stopped-frame method contract changed.");ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(w);return w.toByteArray();
 }


 /** A session that has ended must not wait for a frame or acquire an eye swapchain. */
 static boolean hasSessionFlag(byte[] bytes) {
  ClassNode type = new ClassNode();
  new ClassReader(bytes).accept(type, ClassReader.SKIP_CODE);
  return type.name.equals(P)
      && type.fields.stream().anyMatch(field -> field.name.equals("isActive") && field.desc.equals("Z"))
      && type.methods.stream().anyMatch(method -> method.name.equals("isActive") && method.desc.equals("()Z"));
 }

 static byte[] guardFrames(byte[] bytes, boolean renderer) {
  ClassReader reader = new ClassReader(bytes);
  ClassNode type = new ClassNode();
  reader.accept(type, 0);
  if (!type.name.equals(renderer ? R : P)) return bytes;
  if (renderer && type.fields.stream().noneMatch(field ->
      field.name.equals("openxr") && field.desc.equals("L" + P + ";"))) return bytes;
  String name = renderer ? "endFrame" : "poll";
  String descriptor = renderer ? "()V" : "(J)V";
  for (MethodNode method : type.methods) {
   if (!method.name.equals(name) || !method.desc.equals(descriptor)) continue;
   LabelNode active = new LabelNode();
   InsnList guard = new InsnList();
   guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
   if (renderer) {
    guard.add(new FieldInsnNode(Opcodes.GETFIELD, R, "openxr", "L" + P + ";"));
    guard.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, P, "isActive", "()Z", false));
   } else {
    guard.add(new FieldInsnNode(Opcodes.GETFIELD, P, "isActive", "Z"));
   }
   guard.add(new JumpInsnNode(Opcodes.IFNE, active));
   guard.add(new InsnNode(Opcodes.RETURN));
   guard.add(active);
   guard.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
   method.instructions.insert(guard);
   ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
   type.accept(writer);
   return writer.toByteArray();
  }
  return bytes;
 }
}
