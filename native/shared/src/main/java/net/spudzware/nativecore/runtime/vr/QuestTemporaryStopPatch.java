package net.spudzware.nativecore.runtime.vr;

import java.io.IOException;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Patch only the provider's temporary STOPPING branch, preserving all real XR calls. */
public final class QuestTemporaryStopPatch {
    public static final String REVISION = "quest-session-4041-v3";
    private QuestTemporaryStopPatch() {}

    public static byte[] apply(byte[] original) throws IOException {
        ClassNode type = new ClassNode();
        new ClassReader(original).accept(type, 0);
        boolean changed = false;
        for (MethodNode method : type.methods) {
            if (!method.name.equals("sessionChanged") || !method.desc.equals("(Lorg/lwjgl/openxr/XrEventDataSessionStateChanged;)V")) continue;
            // Use the existing switch's return label, retaining the publisher's stack maps.
            LabelNode stopping = null, done = null;
            java.util.Set<LabelNode> cases = new java.util.HashSet<>();
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof TableSwitchInsnNode) {
                    TableSwitchInsnNode table = (TableSwitchInsnNode) insn;
                    if (table.min <= 6 && table.max >= 6) { stopping = table.labels.get(6-table.min); done = table.dflt; cases.addAll(table.labels);cases.add(done);break; }
                } else if (insn instanceof LookupSwitchInsnNode) {
                    LookupSwitchInsnNode table = (LookupSwitchInsnNode) insn;
                    int index = table.keys.indexOf(6);
                    if (index >= 0) { stopping = table.labels.get(index); done = table.dflt; cases.addAll(table.labels);cases.add(done);break; }
                }
            }
            if (stopping == null) throw new IOException("Unrecognized Vivecraft session state switch; provider preserved");
            boolean endSession = false, stoppingLabel = false;
            for (AbstractInsnNode insn = stopping.getNext(); insn != null; insn = insn.getNext()) {
                if (insn instanceof LdcInsnNode && "XR_SESSION_STATE_STOPPING".equals(((LdcInsnNode) insn).cst)) stoppingLabel = true;
                if (insn instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) insn;
                    if (call.owner.equals("org/lwjgl/openxr/XR10") && call.name.equals("xrEndSession")) endSession = true;
                    if (endSession && stoppingLabel && call.owner.equals(type.name) && call.name.equals("logError")) {
                        // Do not execute closeWithRuntime, toggle VR_ENABLED, or fall through to isActive=true.
                        // Remove the obsolete STOPPING-only tail instead of leaving an unreachable
                        // block without a stack-map frame after the new unconditional jump.
                        java.util.Set<AbstractInsnNode> removed = new java.util.HashSet<>();
                        AbstractInsnNode boundary = insn.getNext();
                        while (boundary != null && !(boundary instanceof LabelNode && cases.contains((LabelNode) boundary))) {
                            removed.add(boundary); boundary = boundary.getNext();
                        }
                        if (boundary == null) throw new IOException("STOPPING case boundary missing; provider preserved");
                        for (TryCatchBlockNode region : method.tryCatchBlocks) if (removed.contains(region.start) || removed.contains(region.end) || removed.contains(region.handler))
                            throw new IOException("Unrecognized STOPPING exception region; provider preserved");
                        for (AbstractInsnNode old = insn.getNext(); old != boundary;) {
                            AbstractInsnNode next = old.getNext(); method.instructions.remove(old); old = next;
                        }
                        method.instructions.insert(insn, new JumpInsnNode(Opcodes.GOTO, done));
                        changed = true;
                        break;
                    }
                }
                if (insn.getOpcode() == Opcodes.RETURN) break;
            }
            if (!changed) throw new IOException("Cannot identify checked xrEndSession in STOPPING branch; provider preserved");
        }
        if (!changed) throw new IOException("Vivecraft temporary-stop handler missing; provider preserved");
        ClassWriter writer = new ClassWriter(0);
        type.accept(writer);
        return writer.toByteArray();
    }
}
