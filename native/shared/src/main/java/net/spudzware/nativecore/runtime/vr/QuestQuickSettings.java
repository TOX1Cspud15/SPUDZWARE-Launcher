package net.spudzware.nativecore.runtime.vr;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import static org.objectweb.asm.Opcodes.*;

/** Reuse the bundled Vivecraft screen, navigation and pause layout for each mapping family. */
final class QuestQuickSettings {
    static final String PAUSE = "org/vivecraft/mixin/client_vr/gui/screens/PauseScreenVRMixin.class";
    static final String HUD = "org/vivecraft/client/gui/settings/GuiHUDSettings.class";
    static final String OPTIONS = "org/vivecraft/client_vr/settings/VRSettings$VrOptions";
    private static final String SETTINGS = "org/vivecraft/client/gui/settings/";
    static final String SCREEN = SETTINGS + "SpudzwareQuickSettings";
    static final String TITLE = "SPUDZWARE VR Quick Settings";
    private static final String OPEN = "lambda$spudzware$openQuickSettings$0";
    private static final String COMMANDS = SETTINGS + "GuiQuickCommandsInGame";
    static final String VR_PROVIDER = "org/vivecraft/client_vr/provider/MCVR";

    static boolean canRecenter(byte[] provider) {
        ClassNode source = read(provider);
        return source.methods.stream().anyMatch(m -> m.name.equals("get")
            && m.desc.equals("()L"+VR_PROVIDER+";") && (m.access&(ACC_PUBLIC|ACC_STATIC))==(ACC_PUBLIC|ACC_STATIC))
            && source.methods.stream().anyMatch(m -> m.name.equals("resetPosition")
                && m.desc.equals("()V") && (m.access&ACC_PUBLIC)!=0 && (m.access&ACC_STATIC)==0);
    }

    private QuestQuickSettings() {}

    static byte[] screen(byte[] template, byte[] optionEnum, boolean hasBindings, boolean hasRadialSettings,
                         boolean expanded, boolean hasRenderOptics, boolean hasRecenter) throws IOException {
        ClassNode hud = read(template), options = read(optionEnum);
        MethodNode ctor = method(hud,m -> m.name.equals("<init>"));
        MethodNode init = method(hud,m -> m.desc.equals("()V") && Arrays.stream(m.instructions.toArray())
            .anyMatch(i -> i instanceof LdcInsnNode && "vivecraft.options.screen.gui".equals(((LdcInsnNode)i).cst)));
        FieldNode field = hud.fields.stream().filter(f -> f.desc.endsWith("/VROptionEntry;")).findFirst()
            .orElseThrow(() -> new IOException("Vivecraft options field missing"));
        String entry = Type.getType(field.desc).getElementType().getInternalName();
        MethodInsnNode optionCtor = find(ctor, MethodInsnNode.class,
            m -> m.owner.equals(entry) && m.desc.equals("(L"+OPTIONS+";)V"));
        MethodInsnNode linkCtor = find(ctor, MethodInsnNode.class,
            m -> m.owner.equals(entry) && m.desc.equals("(Ljava/lang/String;Ljava/util/function/BiFunction;)V"));
        InvokeDynamicInsnNode link = find(ctor, InvokeDynamicInsnNode.class, m -> true);
        Handle linkTarget = (Handle)link.bsmArgs[1];
        MethodNode callback = method(hud,m -> m.name.equals(linkTarget.getName()));
        hasRecenter = hasRecenter && Type.getReturnType(callback.desc).getDescriptor().equals("Ljava/lang/Boolean;");
        TypeInsnNode destination = find(callback,TypeInsnNode.class,n -> n.getOpcode()==NEW && n.desc.startsWith(SETTINGS));

        ClassNode screen = new ClassNode();
        screen.visit(hud.version,ACC_PUBLIC|ACC_FINAL|ACC_SUPER,SCREEN,null,hud.superName,null);
        screen.visitField(ACC_PRIVATE|ACC_FINAL,field.name,field.desc,null,null);
        List<String> controls = new ArrayList<>();
        for (String name : new String[]{"HUD_LOCK_TO","TOUCH_HOTBAR","WORLD_ROTATION_INCREMENT","WORLD_ROTATION_X_SENSITIVITY",
            "FREEMOVE_MODE","FORCE_STANDING_FREE_MOVE","REVERSE_HANDS","ANALOG_MOVEMENT",
            "GUI_SCALE","HUD_MAX_GUI_SCALE","MENU_ALWAYS_FOLLOW_FACE","MENU_CROSSHAIR_SCALE","INGAME_BINDINGS_IN_GUI"}) {
            if (options.fields.stream().anyMatch(f -> f.name.equals(name) && f.desc.equals("L"+OPTIONS+";"))) controls.add(name);
        }
        if (expanded && options.fields.stream().anyMatch(f -> f.name.equals("HUD_DISTANCE") && f.desc.equals("L"+OPTIONS+";")))
            controls.add("HUD_DISTANCE");
        String radial = hasRadialSettings ? "GuiRadialSettings" : "GuiRadialConfiguration";
        Map<String,String> pages = new LinkedHashMap<>();
        if (hasBindings) pages.put("GuiBindings", "Controller Bindings");
        pages.put("GuiVRControls", "VR Control Options");
        pages.put(radial, "Radial Menu");
        pages.put("GuiHUDSettings", "HUD and GUI Settings");
        if (expanded && hasRenderOptics) pages.put("GuiRenderOpticsSettings", "VR Resolution and Optics");

        MethodVisitor c = screen.visitMethod(ACC_PUBLIC,"<init>",ctor.desc,null,null);
        c.visitVarInsn(ALOAD,0);c.visitVarInsn(ALOAD,1);
        c.visitMethodInsn(INVOKESPECIAL,hud.superName,"<init>",ctor.desc,false);
        c.visitVarInsn(ALOAD,0);c.visitIntInsn(BIPUSH,controls.size()+pages.size()+(hasRecenter?1:0));
        c.visitTypeInsn(ANEWARRAY,entry);
        int index = 0;
        for (String name : controls) {
            beginEntry(c,entry,index++);
            c.visitFieldInsn(GETSTATIC,OPTIONS,name,"L"+OPTIONS+";");
            optionCtor.accept(c);
            c.visitInsn(AASTORE);
        }
        int pageIndex = 0;
        for (Map.Entry<String,String> page : pages.entrySet()) {
            String name = "openPage"+pageIndex++;
            MethodNode open = cloneMethod(callback,name);
            redirect(open,destination.desc,SETTINGS+page.getKey());
            for (AbstractInsnNode instruction : open.instructions.toArray()) {
                if (instruction instanceof FieldInsnNode && ((FieldInsnNode)instruction).owner.equals(hud.name))
                    ((FieldInsnNode)instruction).owner=SCREEN;
            }
            screen.methods.add(open);
            beginEntry(c,entry,index++);
            c.visitLdcInsn(page.getValue());c.visitVarInsn(ALOAD,0);
            link(c,link,linkTarget,hud.name,SCREEN,name);
            linkCtor.accept(c);
            c.visitInsn(AASTORE);
        }
        if (hasRecenter) {
            MethodVisitor reset=screen.visitMethod(ACC_PRIVATE,"recenterView",callback.desc,null,null);
            reset.visitCode();
            reset.visitMethodInsn(INVOKESTATIC,VR_PROVIDER,"get","()L"+VR_PROVIDER+";",false);
            reset.visitInsn(DUP);
            Label ready=new Label();
            reset.visitJumpInsn(IFNONNULL,ready);
            reset.visitInsn(POP);
            reset.visitFieldInsn(GETSTATIC,"java/lang/Boolean","FALSE","Ljava/lang/Boolean;");
            reset.visitInsn(ARETURN);
            reset.visitLabel(ready);
            reset.visitFrame(F_SAME1,0,null,1,new Object[]{VR_PROVIDER});
            reset.visitMethodInsn(INVOKEVIRTUAL,VR_PROVIDER,"resetPosition","()V",false);
            reset.visitFieldInsn(GETSTATIC,"java/lang/Boolean","TRUE","Ljava/lang/Boolean;");
            reset.visitInsn(ARETURN);
            reset.visitMaxs(0,0);
            reset.visitEnd();
            beginEntry(c,entry,index);
            c.visitLdcInsn("Recenter view");c.visitVarInsn(ALOAD,0);
            link(c,link,linkTarget,hud.name,SCREEN,"recenterView");
            linkCtor.accept(c);c.visitInsn(AASTORE);
        }
        c.visitFieldInsn(PUTFIELD,SCREEN,field.name,field.desc);
        c.visitInsn(RETURN);
        MethodNode render = cloneMethod(init,init.name);
        for (AbstractInsnNode i : render.instructions.toArray()) {
            if (i instanceof FieldInsnNode && ((FieldInsnNode)i).owner.equals(hud.name)) ((FieldInsnNode)i).owner=SCREEN;
            if (i instanceof LdcInsnNode && "vivecraft.options.screen.gui".equals(((LdcInsnNode)i).cst)) ((LdcInsnNode)i).cst=TITLE;
        }
        screen.methods.add(render);
        return write(screen);
    }

    private static void beginEntry(MethodVisitor c,String entry,int index) {
        c.visitInsn(DUP);c.visitIntInsn(BIPUSH,index);c.visitTypeInsn(NEW,entry);c.visitInsn(DUP);
    }

    static byte[] pause(byte[] template) throws IOException {
        ClassNode pause = read(template);
        MethodNode handler = pause.methods.stream().filter(m -> m.name.equals("vivecraft$addLowerButtons")).findFirst()
            .orElseGet(() -> pause.methods.stream().filter(m -> m.name.equals("vivecraft$addTopButtons")).findFirst().orElse(null));
        if (handler==null) throw new IOException("Vivecraft pause injection missing");
        boolean legacy = Type.getArgumentTypes(handler.desc).length==1;
        MethodNode command = method(pause,m -> Arrays.stream(m.instructions.toArray()).anyMatch(i ->
            i instanceof TypeInsnNode && i.getOpcode()==NEW && COMMANDS.equals(((TypeInsnNode)i).desc)));
        MethodNode callback = cloneMethod(command,OPEN);
        redirect(callback,COMMANDS,SCREEN);
        pause.methods.add(callback);
        Handle target = null;
        InvokeDynamicInsnNode press = null;
        for (MethodNode m : pause.methods) for (AbstractInsnNode i : m.instructions.toArray()) {
            if (!(i instanceof InvokeDynamicInsnNode)) continue;
            InvokeDynamicInsnNode indy = (InvokeDynamicInsnNode)i;
            if (indy.bsmArgs.length>1 && indy.bsmArgs[1] instanceof Handle && ((Handle)indy.bsmArgs[1]).getName().equals(command.name)) {
                press=indy;target=(Handle)indy.bsmArgs[1];break;
            }
        }
        if (press==null) throw new IOException("Vivecraft pause button callback missing");

        InsnList patch = new InsnList();
        LabelNode skip = new LabelNode();
        FieldInsnNode enabled = find(handler,FieldInsnNode.class,f -> f.getOpcode()==GETSTATIC && f.owner.endsWith("/VRState") && f.desc.equals("Z"));
        patch.add(new FieldInsnNode(GETSTATIC,enabled.owner,enabled.name,enabled.desc));
        patch.add(new JumpInsnNode(IFEQ,skip));
        MethodInsnNode label = find(handler,MethodInsnNode.class,m -> m.getOpcode()==INVOKESTATIC && m.desc.startsWith("(Ljava/lang/String;)") && m.owner.startsWith("net/minecraft/"));
        patch.add(new VarInsnNode(ALOAD,legacy?0:2));
        if (legacy) addLegacyButton(handler,patch,label,press,target,pause.name);
        else addGridButton(pause,handler,patch,label,press,target);
        patch.add(new InsnNode(POP));
        patch.add(skip);
        patch.add(new FrameNode(F_SAME,0,null,0,null));
        handler.instructions.insertBefore(handler.instructions.getFirst(),patch);
        return write(pause);
    }

    private static void addGridButton(ClassNode pause,MethodNode handler,InsnList out,MethodInsnNode label,
                                      InvokeDynamicInsnNode press,Handle target) throws IOException {
        MethodInsnNode ctor = find(handler,MethodInsnNode.class,m -> m.name.equals("<init>") &&
            m.owner.startsWith("net/minecraft/") && m.owner.contains("$") && Type.getArgumentTypes(m.desc).length==2);
        MethodInsnNode width = find(handler,MethodInsnNode.class,m -> m.owner.equals(ctor.owner) && m.desc.equals("(I)L"+ctor.owner+";"));
        MethodInsnNode build = find(handler,MethodInsnNode.class,m -> m.owner.equals(ctor.owner) && m.desc.startsWith("()L"));
        String row = Type.getArgumentTypes(handler.desc)[1].getInternalName();
        MethodInsnNode add = find(handler,MethodInsnNode.class,m -> m.owner.equals(row) && Type.getArgumentTypes(m.desc).length==1);
        String spanName = add.name.equals("addChild") ? add.name : "method_47613";
        if (!add.name.equals("addChild") && !pause.methods.stream().anyMatch(m -> Arrays.stream(m.instructions.toArray())
            .anyMatch(i -> i instanceof MethodInsnNode && ((MethodInsnNode)i).owner.equals(row) && ((MethodInsnNode)i).name.equals(spanName))))
            throw new IOException("Vivecraft pause grid span mapping missing");
        out.add(new TypeInsnNode(NEW,ctor.owner));out.add(new InsnNode(DUP));
        buttonLabel(out,label,press,target,pause.name);
        out.add(copy(ctor));out.add(new IntInsnNode(SIPUSH,204));out.add(copy(width));out.add(copy(build));out.add(new InsnNode(ICONST_2));
        String desc = add.desc.replace(")", "I)");
        out.add(new MethodInsnNode(add.getOpcode(),row,spanName,desc,add.itf));
    }

    private static void addLegacyButton(MethodNode handler,InsnList out,MethodInsnNode label,InvokeDynamicInsnNode press,
                                        Handle target,String owner) throws IOException {
        MethodInsnNode ctor = find(handler,MethodInsnNode.class,m -> m.name.equals("<init>") && m.desc.startsWith("(IIIILnet/minecraft/"));
        MethodInsnNode add = find(handler,MethodInsnNode.class,m -> m.owner.equals(owner) && m.desc.equals("(Lnet/minecraft/class_364;)Lnet/minecraft/class_364;"));
        out.add(new TypeInsnNode(NEW,ctor.owner));out.add(new InsnNode(DUP));
        for (int n : new int[]{4,4,204,20}) out.add(new IntInsnNode(SIPUSH,n));
        buttonLabel(out,label,press,target,owner);
        out.add(copy(ctor));out.add(copy(add));
    }

    private static void buttonLabel(InsnList out,MethodInsnNode label,InvokeDynamicInsnNode press,Handle target,String owner) {
        out.add(new LdcInsnNode(TITLE));out.add(copy(label));out.add(new VarInsnNode(ALOAD,0));
        Object[] args = press.bsmArgs.clone();
        args[1]=new Handle(target.getTag(),owner,OPEN,target.getDesc(),target.isInterface());
        out.add(new InvokeDynamicInsnNode(press.name,press.desc,press.bsm,args));
    }

    private static void link(MethodVisitor mv,InvokeDynamicInsnNode template,Handle target,String from,String to,String name) {
        Object[] args=template.bsmArgs.clone();
        args[1]=new Handle(target.getTag(),to,name,target.getDesc(),target.isInterface());
        mv.visitInvokeDynamicInsn(template.name,template.desc.replace(from,to),template.bsm,args);
    }

    private static void redirect(MethodNode node,String from,String to) {
        for (AbstractInsnNode i : node.instructions.toArray()) {
            if (i instanceof TypeInsnNode && ((TypeInsnNode)i).desc.equals(from)) ((TypeInsnNode)i).desc=to;
            if (i instanceof MethodInsnNode && ((MethodInsnNode)i).owner.equals(from)) ((MethodInsnNode)i).owner=to;
        }
    }

    private static MethodNode cloneMethod(MethodNode method,String name) {
        MethodNode copy=new MethodNode(method.access,name,method.desc,method.signature,method.exceptions.toArray(new String[0]));
        method.accept(copy);return copy;
    }
    private static MethodInsnNode copy(MethodInsnNode m) {return new MethodInsnNode(m.getOpcode(),m.owner,m.name,m.desc,m.itf);}
    private static MethodNode method(ClassNode type,Predicate<MethodNode> match) throws IOException {
        return type.methods.stream().filter(match).findFirst().orElseThrow(() -> new IOException("Vivecraft screen method missing: "+type.name));
    }
    private static <T extends AbstractInsnNode> T find(MethodNode method,Class<T> kind,Predicate<T> match) throws IOException {
        for (AbstractInsnNode i : method.instructions.toArray()) if (kind.isInstance(i) && match.test(kind.cast(i))) return kind.cast(i);
        throw new IOException("Vivecraft instruction missing: "+method.name);
    }
    private static ClassNode read(byte[] bytes) {ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,0);return type;}
    private static byte[] write(ClassNode type) {ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(out);return out.toByteArray();}
}
