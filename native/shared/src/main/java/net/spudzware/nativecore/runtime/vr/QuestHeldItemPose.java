package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.IOException;
import java.security.MessageDigest;

/** Supply the controller grip/aim angle only to the held-item renderer. */
final class QuestHeldItemPose {
    static final String ENTRY = "org/vivecraft/client_vr/render/VivecraftItemRendering.class";
    private static final String OWNER = "org/vivecraft/client_vr/provider/MCVR";
    private static final String MATRIX = "org/joml/Matrix4fc";
    private static final String METHOD = "spudzware$heldItemAngle";
    private static final String DESCRIPTOR = "(L" + OWNER + ";)F";

    private QuestHeldItemPose() {}

    static byte[] apply(byte[] original) throws Exception {
        String digest = RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(original));
        if (!digest.equals("e1cb9f87a6a5d14c442b4d1080d07d62b813eb8f053e2699b703167c18d4863a")
            && !digest.equals("b49b414ce8e317c840571222d75169441aa93166ffb7a97b294d0b21dce72435")
            && !digest.equals("d39df86f1096efeaf26a448937ea40fdf0700b7c205be17b4ce91af351043ef8")
            && !digest.equals("73f10828834634b325172af2ceff65cc6a94bc334d24781eb8a9b767e7efc1e5"))
            throw new IOException("Unknown Quest held-item renderer");

        ClassNode type = new ClassNode();
        new ClassReader(original).accept(type, 0);
        int replacements = 0;
        for (MethodNode method : type.methods) {
            if (!method.name.equals("applyFirstPersonItemTransforms")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) insn;
                    if (call.owner.equals(OWNER) && call.name.equals("getGunAngle") && call.desc.equals("()F")) {
                        method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                            type.name, METHOD, DESCRIPTOR, false));
                        replacements++;
                    }
                }
            }
        }
        if (replacements != 1) throw new IOException("Unexpected Quest held-item transform");
        type.methods.add(angle());
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        return writer.toByteArray();
    }

    /** Rotate swords and selected tool models up and draw their handles toward the tracked palm. */
    static byte[] swordGrip(byte[] original, boolean includeTools) throws IOException {
        ClassNode type = new ClassNode();
        new ClassReader(original).accept(type, 0);
        String item = type.name + "$VivecraftItemTransformType";
        String descriptor = "(FL" + item + ";F)F";
        String sword = type.methods.stream().filter(m -> m.name.equals("getTransformType"))
            .flatMap(m -> java.util.Arrays.stream(m.instructions.toArray()))
            .filter(i -> i instanceof FieldInsnNode).map(i -> (FieldInsnNode)i)
            .filter(f -> f.owner.equals(item) && f.name.equalsIgnoreCase("sword")).map(f -> f.name)
            .findFirst().orElseThrow(() -> new IOException("Vivecraft sword transform type missing"));
        String tool = includeTools ? type.methods.stream().filter(m -> m.name.equals("getTransformType"))
            .flatMap(m -> java.util.Arrays.stream(m.instructions.toArray()))
            .filter(i -> i instanceof FieldInsnNode).map(i -> (FieldInsnNode)i)
            .filter(f -> f.owner.equals(item) && f.name.equalsIgnoreCase("tool")).map(f -> f.name)
            .findFirst().orElseThrow(() -> new IOException("Vivecraft tool transform type missing")) : null;
        MethodNode transforms = type.methods.stream().filter(m -> m.name.equals("applyFirstPersonItemTransforms"))
            .findFirst().orElseThrow(() -> new IOException("Vivecraft first-person item transform missing"));
        AbstractInsnNode pitch = null, depth = null;
        boolean sawDefaultHeight = false;
        for (AbstractInsnNode i : transforms.instructions.toArray()) {
            if (i instanceof LdcInsnNode && Float.valueOf(-110f).equals(((LdcInsnNode)i).cst)) {
                pitch = i;
                break;
            }
            if (i instanceof LdcInsnNode && Float.valueOf(0.005f).equals(((LdcInsnNode)i).cst)) sawDefaultHeight = true;
            if (sawDefaultHeight && i.getOpcode()==Opcodes.FCONST_0 && depth==null) depth = i;
        }
        if (pitch==null || depth==null) throw new IOException("Vivecraft sword pose anchors missing");
        offsetAfter(type,transforms,pitch,descriptor,37.0f);
        offsetAfter(type,transforms,depth,descriptor,0.04f);

        MethodNode offset = new MethodNode(Opcodes.ACC_PRIVATE|Opcodes.ACC_STATIC,"spudzware$swordOffset",descriptor,null,null);
        Label unchanged = new Label();
        offset.visitVarInsn(Opcodes.ALOAD,1);
        offset.visitFieldInsn(Opcodes.GETSTATIC,item,sword,"L"+item+";");
        if (tool == null) {
            offset.visitJumpInsn(Opcodes.IF_ACMPNE,unchanged);
        } else {
            Label grip = new Label();
            offset.visitJumpInsn(Opcodes.IF_ACMPEQ,grip);
            offset.visitVarInsn(Opcodes.ALOAD,1);
            offset.visitFieldInsn(Opcodes.GETSTATIC,item,tool,"L"+item+";");
            offset.visitJumpInsn(Opcodes.IF_ACMPNE,unchanged);
            offset.visitLabel(grip);
            offset.visitFrame(Opcodes.F_SAME,0,null,0,null);
        }
        offset.visitVarInsn(Opcodes.FLOAD,0);
        offset.visitVarInsn(Opcodes.FLOAD,2);
        offset.visitInsn(Opcodes.FADD);
        offset.visitInsn(Opcodes.FRETURN);
        offset.visitLabel(unchanged);
        offset.visitFrame(Opcodes.F_SAME,0,null,0,null);
        offset.visitVarInsn(Opcodes.FLOAD,0);
        offset.visitInsn(Opcodes.FRETURN);
        type.methods.add(offset);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        return writer.toByteArray();
    }

    private static void offsetAfter(ClassNode type, MethodNode transforms, AbstractInsnNode anchor, String descriptor, float delta) {
        InsnList patch = new InsnList();
        patch.add(new VarInsnNode(Opcodes.ALOAD,1));
        patch.add(new LdcInsnNode(delta));
        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,type.name,"spudzware$swordOffset",descriptor,false));
        transforms.instructions.insert(anchor,patch);
    }

    private static MethodNode angle() {
        MethodNode m = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, METHOD, DESCRIPTOR, null, null);
        Label fallback = new Label();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitTypeInsn(Opcodes.INSTANCEOF, "org/vivecraft/client_vr/provider/openxr/MCOpenXR");
        m.visitJumpInsn(Opcodes.IFEQ, fallback);
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitInsn(Opcodes.ICONST_0);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, OWNER, "isControllerTracking", "(I)Z", false);
        m.visitJumpInsn(Opcodes.IFEQ, fallback);
        loadMatrix(m, "getAimRotation", 1);
        loadMatrix(m, "getHandRotation", 2);
        // Dot the two +Z axes. This is the reference's BACK-vector calculation
        // without per-hand allocations. Clamp rounding error before acos.
        m.visitInsn(Opcodes.FCONST_1);
        for (String axis : new String[]{"m20", "m21", "m22"}) {
            for (int local = 1; local <= 2; local++) {
                m.visitVarInsn(Opcodes.ALOAD, local);
                m.visitMethodInsn(Opcodes.INVOKEINTERFACE, MATRIX, axis, "()F", true);
            }
            m.visitInsn(Opcodes.FMUL);
            if (!axis.equals("m20")) m.visitInsn(Opcodes.FADD);
        }
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Math", "abs", "(F)F", false);
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Math", "min", "(FF)F", false);
        m.visitInsn(Opcodes.F2D);
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Math", "acos", "(D)D", false);
        m.visitInsn(Opcodes.D2F);
        m.visitLdcInsn(57.295776F);
        m.visitInsn(Opcodes.FMUL);
        m.visitInsn(Opcodes.FRETURN);
        m.visitLabel(fallback);
        m.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, OWNER, "getGunAngle", "()F", false);
        m.visitInsn(Opcodes.FRETURN);
        return m;
    }

    private static void loadMatrix(MethodNode m, String name, int local) {
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitInsn(Opcodes.ICONST_0);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, OWNER, name, "(I)L" + MATRIX + ";", false);
        m.visitVarInsn(Opcodes.ASTORE, local);
    }
}
