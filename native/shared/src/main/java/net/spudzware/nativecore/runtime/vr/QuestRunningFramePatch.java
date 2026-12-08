package net.spudzware.nativecore.runtime.vr;

import java.io.IOException;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Track a begun OpenXR session separately from Vivecraft's visibility flag.
 * A SYNCHRONIZED session must continue its frame loop even before it is visible. */
final class QuestRunningFramePatch {
    private static final String P = QuestRadialActions.OPENXR;
    private static final String R = "org/vivecraft/client_vr/provider/openxr/OpenXRStereoRenderer";
    private static final String EVENT = "org/lwjgl/openxr/XrEventDataSessionStateChanged";
    private static final String RUNNING = "spudzware$sessionRunning";
    private static final String GET = "spudzware$isSessionRunning";
    private static final String BEGIN = "spudzware$beginSessionResult";
    private static final String STATE = "spudzware$sessionState";

    private QuestRunningFramePatch() {}

    static byte[] provider(byte[] original) throws IOException {
        ClassReader reader=new ClassReader(original);
        ClassNode type=new ClassNode();reader.accept(type,0);
        if (!type.name.equals(P) || !QuestStoppedFramePatch.hasSessionFlag(original))
            throw new IOException("OpenXR running-session contract missing");
        if (type.fields.stream().anyMatch(f->f.name.equals(RUNNING)))
            throw new IOException("OpenXR running-session patch already present in publisher input");
        int begins=0,handlers=0,polls=0,destroys=0,waits=0;
        for (MethodNode method:type.methods) {
            if (method.name.equals("sessionChanged") && method.desc.equals("(L"+EVENT+";)V")) {
                handlers++;
                InsnList state=new InsnList();
                state.add(new VarInsnNode(ALOAD,0));state.add(new VarInsnNode(ALOAD,1));
                state.add(new MethodInsnNode(INVOKEVIRTUAL,EVENT,"state","()I",false));
                state.add(new MethodInsnNode(INVOKESPECIAL,P,STATE,"(I)V",false));
                method.instructions.insert(state);
                for (AbstractInsnNode insn:method.instructions.toArray()) {
                    if (!(insn instanceof MethodInsnNode)) continue;
                    MethodInsnNode call=(MethodInsnNode)insn;
                    if (!call.owner.equals("org/lwjgl/openxr/XR10") || !call.name.equals("xrBeginSession")
                            || !call.desc.endsWith(")I")) continue;
                    // Pass the real XR result through unchanged for the original logger.
                    // An unsuccessful begin must never open the frame guards.
                    InsnList result=new InsnList();result.add(new VarInsnNode(ALOAD,0));result.add(new InsnNode(SWAP));
                    result.add(new MethodInsnNode(INVOKESPECIAL,P,BEGIN,"(I)I",false));
                    method.instructions.insert(call,result);begins++;
                }
            }
            if (method.name.equals("poll") && method.desc.equals("(J)V")) { guard(method,false);polls++; }
            if (method.name.equals("destroy") && method.desc.equals("()V")) {
                method.instructions.insert(setRunning(false));destroys++;
            }
            // The publisher's initialization wait must also distinguish running
            // from visible when READY and SYNCHRONIZED arrive in the same event batch.
            boolean createsSession=false,pollsEvents=false;
            for (AbstractInsnNode insn:method.instructions.toArray()) if(insn instanceof MethodInsnNode) {
                MethodInsnNode call=(MethodInsnNode)insn;
                if(call.owner.equals("org/lwjgl/openxr/XR10") && call.name.equals("xrCreateSession"))createsSession=true;
                if(call.owner.equals(P) && call.name.equals("pollVREvents"))pollsEvents=true;
            }
            boolean initialization=createsSession && pollsEvents;
            if(initialization)for(AbstractInsnNode insn:method.instructions.toArray())if(insn instanceof FieldInsnNode) {
                FieldInsnNode field=(FieldInsnNode)insn;
                if(field.getOpcode()==GETFIELD && field.owner.equals(P) && field.name.equals("isActive") && field.desc.equals("Z"))
                    { field.name=RUNNING;waits++; }
            }
        }
        if(begins!=1 || handlers!=1 || polls!=1 || destroys!=1 || waits!=1)
            throw new IOException("Unexpected OpenXR session lifecycle; publisher input preserved");
        type.fields.add(new FieldNode(ACC_PRIVATE|ACC_VOLATILE|ACC_SYNTHETIC,RUNNING,"Z",null,null));
        type.methods.add(getter());type.methods.add(beginResult());type.methods.add(sessionState());
        return write(reader,type);
    }

    static byte[] renderer(byte[] original) throws IOException {
        boolean auditedSetup=QuestStoppedFramePatch.apply(R+".class",original)!=original;
        ClassReader reader=new ClassReader(original);ClassNode type=new ClassNode();reader.accept(type,0);
        if(!type.name.equals(R) || type.fields.stream().noneMatch(f->f.name.equals("openxr") && f.desc.equals("L"+P+";")))
            throw new IOException("OpenXR renderer session contract missing");
        int ends=0;
        for(MethodNode method:type.methods) {
            if(method.name.equals("endFrame") && method.desc.equals("()V")) {
                guard(method,true);ends++;
            } else if(auditedSetup && method.name.equals("setupRenderConfiguration") && method.desc.equals("(Z)V")) {
                guard(method,true);
            }
        }
        if(ends!=1)throw new IOException("OpenXR end-frame contract missing");
        return write(reader,type);
    }

    private static InsnList setRunning(boolean value) {
        InsnList code=new InsnList();code.add(new VarInsnNode(ALOAD,0));code.add(new InsnNode(value?ICONST_1:ICONST_0));
        code.add(new FieldInsnNode(PUTFIELD,P,RUNNING,"Z"));return code;
    }
    private static void guard(MethodNode method,boolean renderer) {
        InsnList code=new InsnList();LabelNode running=new LabelNode();code.add(new VarInsnNode(ALOAD,0));
        if(renderer) {
            code.add(new FieldInsnNode(GETFIELD,R,"openxr","L"+P+";"));
            code.add(new MethodInsnNode(INVOKEVIRTUAL,P,GET,"()Z",false));
        } else code.add(new FieldInsnNode(GETFIELD,P,RUNNING,"Z"));
        code.add(new JumpInsnNode(IFNE,running));code.add(new InsnNode(RETURN));code.add(running);
        code.add(new FrameNode(F_SAME,0,null,0,null));method.instructions.insert(code);
    }
    private static MethodNode getter() {
        MethodNode m=new MethodNode(ACC_PUBLIC|ACC_SYNTHETIC,GET,"()Z",null,null);
        m.instructions.add(new VarInsnNode(ALOAD,0));m.instructions.add(new FieldInsnNode(GETFIELD,P,RUNNING,"Z"));
        m.instructions.add(new InsnNode(IRETURN));return m;
    }
    private static MethodNode beginResult() {
        MethodNode m=new MethodNode(ACC_PRIVATE|ACC_SYNTHETIC,BEGIN,"(I)I",null,null);LabelNode failed=new LabelNode();
        m.instructions.add(new VarInsnNode(ILOAD,1));m.instructions.add(new JumpInsnNode(IFLT,failed));
        m.instructions.add(setRunning(true));m.instructions.add(new VarInsnNode(ILOAD,1));m.instructions.add(new InsnNode(IRETURN));
        m.instructions.add(failed);m.instructions.add(new FrameNode(F_SAME,0,null,0,null));
        m.instructions.add(setRunning(false));m.instructions.add(new VarInsnNode(ILOAD,1));m.instructions.add(new InsnNode(IRETURN));
        return m;
    }
    private static MethodNode sessionState() {
        MethodNode m=new MethodNode(ACC_PRIVATE|ACC_SYNTHETIC,STATE,"(I)V",null,null);
        LabelNode clear=new LabelNode(),done=new LabelNode();
        m.instructions.add(new VarInsnNode(ILOAD,1));m.instructions.add(new InsnNode(ICONST_1));
        m.instructions.add(new JumpInsnNode(IF_ICMPEQ,clear));
        m.instructions.add(new VarInsnNode(ILOAD,1));m.instructions.add(new IntInsnNode(BIPUSH,6));
        m.instructions.add(new JumpInsnNode(IF_ICMPLT,done));
        m.instructions.add(clear);m.instructions.add(new FrameNode(F_SAME,0,null,0,null));m.instructions.add(setRunning(false));
        m.instructions.add(done);m.instructions.add(new FrameNode(F_SAME,0,null,0,null));m.instructions.add(new InsnNode(RETURN));
        return m;
    }
    private static byte[] write(ClassReader reader,ClassNode type) {
        ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);type.accept(writer);return writer.toByteArray();
    }
}
