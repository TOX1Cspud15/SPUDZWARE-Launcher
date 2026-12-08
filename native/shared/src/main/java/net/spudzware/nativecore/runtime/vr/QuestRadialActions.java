package net.spudzware.nativecore.runtime.vr;

import java.io.IOException;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Backports the HUD fix and allows a radial action with no physical binding to use its fallback hand. */
final class QuestRadialActions {
    static final String MCVR = "org/vivecraft/client_vr/provider/MCVR";
    static final String OPENXR = "org/vivecraft/client_vr/provider/openxr/MCOpenXR";
    private static final String GUI = "net/minecraft/client/gui/Gui";
    private static final String GUI_EXTENSION = "org/vivecraft/client_vr/extensions/GuiExtension";
    private static final String HUD_EXTENSION = "org/vivecraft/client_vr/extensions/HudExtension";
    private static final String HUD_MIXIN = "org/vivecraft/mixin/client_vr/gui/HudVRMixin";
    private static final String XR_ACTION = "org/vivecraft/client_vr/provider/openxr/control/XRInputAction";
    private static final String HANDED_ACTION = XR_ACTION + "$HandedAction";
    private static final String SAFE_GET = "spudzware$getBoundAction";
    private static final String SAFE_GET_DESC = "(Ljava/util/List;I)Ljava/lang/Object;";

    private QuestRadialActions() {}

    static byte[] playerList(byte[] original, byte[] hudMixin) throws IOException {
        ClassNode hud = new ClassNode();
        new ClassReader(hudMixin).accept(hud, ClassReader.SKIP_CODE);
        // Only backport when the bundled mixin actually puts GuiExtension on Hud.
        if (!HUD_MIXIN.equals(hud.name) || !hud.interfaces.contains(GUI_EXTENSION)) return original;
        ClassReader reader = new ClassReader(original);
        ClassNode type = new ClassNode();
        reader.accept(type, 0);
        int replaced = 0;
        for (MethodNode method : type.methods) {
            if (!method.name.equals("processBindings") || !method.desc.equals("()V")) continue;
            boolean toggle = false;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof FieldInsnNode && ((FieldInsnNode) insn).name.equals("keyTogglePlayerList"))
                    toggle = true;
                if (!toggle) continue;
                if (insn instanceof TypeInsnNode && insn.getOpcode() == CHECKCAST) {
                    TypeInsnNode cast = (TypeInsnNode) insn;
                    AbstractInsnNode prior = codeBefore(insn);
                    if (!(prior instanceof FieldInsnNode)) continue;
                    FieldInsnNode field = (FieldInsnNode) prior;
                    if (field.getOpcode() != GETFIELD) continue;
                    if (cast.desc.equals(GUI_EXTENSION) && field.owner.equals("net/minecraft/client/Minecraft")
                            && field.name.equals("gui") && field.desc.equals("L" + GUI + ";")) {
                        // 26.2 still casts Minecraft.gui directly.
                        method.instructions.insertBefore(insn,
                            new FieldInsnNode(GETFIELD, GUI, "hud", "Lnet/minecraft/client/gui/Hud;"));
                        replaced++;
                    } else if (cast.desc.equals(HUD_EXTENSION) && field.owner.equals(GUI)
                            && field.name.equals("hud") && field.desc.equals("Lnet/minecraft/client/gui/Hud;")) {
                        // The 26.3 Android provider has the newer caller and the older mixin.
                        cast.desc = GUI_EXTENSION;
                        replaced++;
                    }
                }
                if (insn instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) insn;
                    if (call.owner.equals(HUD_EXTENSION) && (call.name.equals("vivecraft$getShowPlayerList")
                            || call.name.equals("vivecraft$setShowPlayerList"))) call.owner = GUI_EXTENSION;
                    if (call.name.equals("vivecraft$setShowPlayerList")) break;
                }
            }
        }
        if (replaced != 2) throw new IOException("Unexpected Vivecraft player-list binding");
        return write(reader, type);
    }

    static byte[] cameraBinding(byte[] original) {
        ClassReader reader = new ClassReader(original);
        ClassNode type = new ClassNode();
        reader.accept(type, ClassReader.EXPAND_FRAMES);
        for (MethodNode method : type.methods) {
            if (!method.name.equals("findActiveBindingControllerType")
                    || Type.getArgumentTypes(method.desc).length != 1
                    || !method.desc.endsWith("/ControllerType;"))
                continue;
            MethodInsnNode binding = null;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode get = (MethodInsnNode) insn;
                if (get.name.equals("getInputAction")) binding = get;
                if (get.name.equals("getLastOrigin") && get.desc.equals("()J") && codeBefore(get) == binding) {
                    guardNullAction(type, method, binding);
                    guardNullOrigin(type, method, get);
                    return write(reader, type);
                }
                if (!get.owner.equals("java/util/List") || !get.name.equals("get") || !get.desc.equals("(I)Ljava/lang/Object;"))
                    continue;
                if (!(codeBefore(get) instanceof FieldInsnNode)) continue;
                FieldInsnNode index = (FieldInsnNode) codeBefore(get);
                if (!index.owner.equals(XR_ACTION) || !index.name.equals("activeAction")) continue;
                AbstractInsnNode cast = codeAfter(get);
                if (!(cast instanceof TypeInsnNode) || cast.getOpcode() != CHECKCAST
                        || !((TypeInsnNode) cast).desc.equals(HANDED_ACTION)) continue;
                AbstractInsnNode store = codeAfter(cast);
                if (!(store instanceof VarInsnNode) || store.getOpcode() != ASTORE) continue;
                AbstractInsnNode load = codeAfter(store);
                AbstractInsnNode hand = codeAfter(load);
                if (!(hand instanceof MethodInsnNode) || !((MethodInsnNode) hand).owner.equals(HANDED_ACTION)
                        || !((MethodInsnNode) hand).name.equals("hand")) continue;
                AbstractInsnNode sameHand = codeAfter(codeAfter(hand));
                AbstractInsnNode nextHand = codeAfter(sameHand);
                if (sameHand == null || sameHand.getOpcode() != IF_ACMPEQ || !(nextHand instanceof JumpInsnNode)
                        || nextHand.getOpcode() != GOTO) continue;

                if (binding == null) continue;
                guardNullAction(type, method, binding);
                method.instructions.set(get, new MethodInsnNode(INVOKESTATIC, type.name, SAFE_GET, SAFE_GET_DESC, false));
                InsnList skip = new InsnList();
                skip.add(new VarInsnNode(ALOAD, ((VarInsnNode) store).var));
                skip.add(new JumpInsnNode(IFNULL, ((JumpInsnNode) nextHand).label));
                method.instructions.insert(store, skip);
                type.methods.add(safeGet());
                return write(reader, type);
            }
        }
        return original;
    }

    private static void guardNullAction(ClassNode type, MethodNode method, MethodInsnNode binding) {
        LabelNode present = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new InsnNode(DUP));
        guard.add(new JumpInsnNode(IFNONNULL, present));
        guard.add(new InsnNode(POP));
        guard.add(new InsnNode(ACONST_NULL));
        guard.add(new InsnNode(ARETURN));
        guard.add(present);
        guard.add(bindingFrame(type, method, Type.getReturnType(binding.desc).getInternalName()));
        method.instructions.insert(binding, guard);
    }

    private static void guardNullOrigin(ClassNode type, MethodNode method, MethodInsnNode origin) {
        // Older providers ask OpenXR to decode the path even for a synthetic press.
        LabelNode present = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new InsnNode(DUP2));
        guard.add(new InsnNode(LCONST_0));
        guard.add(new InsnNode(LCMP));
        guard.add(new JumpInsnNode(IFNE, present));
        guard.add(new InsnNode(POP2));
        guard.add(new InsnNode(ACONST_NULL));
        guard.add(new InsnNode(ARETURN));
        guard.add(present);
        guard.add(bindingFrame(type, method, LONG));
        method.instructions.insert(origin, guard);
    }

    private static FrameNode bindingFrame(ClassNode type, MethodNode method, Object stack) {
        String key = Type.getArgumentTypes(method.desc)[0].getInternalName();
        return new FrameNode(F_NEW, 2, new Object[]{type.name, key}, 1, new Object[]{stack});
    }

    private static MethodNode safeGet() {
        MethodNode method = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, SAFE_GET, SAFE_GET_DESC, null, null);
        LabelNode missing = new LabelNode();
        InsnList code = method.instructions;
        code.add(new VarInsnNode(ILOAD, 1));
        code.add(new JumpInsnNode(IFLT, missing));
        code.add(new VarInsnNode(ILOAD, 1));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "size", "()I", true));
        code.add(new JumpInsnNode(IF_ICMPGE, missing));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ILOAD, 1));
        code.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;", true));
        code.add(new InsnNode(ARETURN));
        code.add(missing);
        code.add(new FrameNode(F_NEW, 2, new Object[]{"java/util/List", INTEGER}, 0, null));
        code.add(new InsnNode(ACONST_NULL));
        code.add(new InsnNode(ARETURN));
        return method;
    }

    private static AbstractInsnNode codeBefore(AbstractInsnNode node) {
        do { node = node.getPrevious(); } while (node != null && node.getOpcode() < 0);
        return node;
    }

    private static AbstractInsnNode codeAfter(AbstractInsnNode node) {
        if (node == null) return null;
        do { node = node.getNext(); } while (node != null && node.getOpcode() < 0);
        return node;
    }

    private static byte[] write(ClassReader reader, ClassNode type) {
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        return writer.toByteArray();
    }
}
