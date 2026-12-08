package net.spudzware.nativecore.runtime.vr;

import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;

public class QuestToolGripTest {
    @Test public void pinnedRenderersKeepSwordOffsetsAndExtendThemToTools() throws Exception {
        String fixtureRoot = System.getProperty("spudzware.quest.grip.root");
        org.junit.Assume.assumeNotNull(fixtureRoot);
        Path root = Path.of(fixtureRoot);
        List<Path> fixtures = List.of(root.resolve("Build/quest-living4111/assets/runtime/vivecraft"),
            root.resolve("Build/quest-grip4117/pinned"));
        int checked = 0;
        for (Path directory : fixtures) {
            try (var paths = Files.walk(directory)) {
                for (Path jar : paths.filter(p -> p.toString().endsWith(".jar")).collect(Collectors.toList())) {
                    try (ZipFile zip = new ZipFile(jar.toFile())) {
                        var entry = zip.getEntry(QuestHeldItemPose.ENTRY);
                        if (entry == null) continue;
                        byte[] original;
                        try (InputStream input = zip.getInputStream(entry)) { original = input.readAllBytes(); }
                        verify(QuestHeldItemPose.swordGrip(original, false), false);
                        verify(QuestHeldItemPose.swordGrip(original, true), true);
                        checked++;
                    }
                }
            }
        }
        assertTrue("Expected at least 30 Vivecraft artifacts, checked " + checked, checked >= 30);
    }

    public enum HeldType { SWORD, TOOL, SHIELD }

    private static void verify(byte[] bytes, boolean tools) throws Exception {
        ClassNode renderer = new ClassNode();
        new ClassReader(bytes).accept(renderer, 0);
        MethodNode offset = renderer.methods.stream().filter(m -> m.name.equals("spudzware$swordOffset"))
            .findFirst().orElseThrow();
        String originalType = renderer.name + "$VivecraftItemTransformType";
        String fixtureType = QuestToolGripTest.class.getName().replace('.', '/') + "$HeldType";
        offset.desc = offset.desc.replace(originalType, fixtureType);
        for (var instruction : offset.instructions) {
            if (instruction instanceof FieldInsnNode) {
                FieldInsnNode field = (FieldInsnNode) instruction;
                field.owner = fixtureType;
                field.desc = "L" + fixtureType + ";";
                field.name = field.name.toUpperCase(java.util.Locale.ROOT);
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "GripFixture", null, "java/lang/Object", null);
        offset.accept(writer);
        writer.visitEnd();
        Method grip = new ClassLoader(QuestToolGripTest.class.getClassLoader()) {
            Class<?> define(byte[] code) { return defineClass("GripFixture", code, 0, code.length); }
        }.define(writer.toByteArray()).getDeclaredMethod(offset.name, float.class, HeldType.class, float.class);
        grip.setAccessible(true);
        for (float[] sample : new float[][]{{-110f,37f},{0f,0.04f}}) {
            float baseline = sample[0], delta = sample[1];
            assertEquals(baseline + delta, (Float)grip.invoke(null, baseline, HeldType.SWORD, delta), 0.0001f);
            assertEquals(baseline + (tools ? delta : 0f), (Float)grip.invoke(null, baseline, HeldType.TOOL, delta), 0.0001f);
            assertEquals(baseline, (Float)grip.invoke(null, baseline, HeldType.SHIELD, delta), 0.0001f);
        }
    }
}
