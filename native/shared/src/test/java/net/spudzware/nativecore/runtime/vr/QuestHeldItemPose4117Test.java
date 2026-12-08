package net.spudzware.nativecore.runtime.vr;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import static org.junit.Assert.*;

public class QuestHeldItemPose4117Test {
    private static final String OPENXR = "org/vivecraft/client_vr/provider/openxr/MCOpenXR.class";
    private static final String VR = "org/vivecraft/client_vr/provider/MCVR.class";
    private static final String MATRIX = "(I)Lorg/joml/Matrix4fc;";
    private Path root;

    @org.junit.Before public void evidenceRoot() {
        String path = System.getProperty("spudzware.quest.grip.root");
        org.junit.Assume.assumeNotNull(path);
        root = Paths.get(path);
    }

    @Test public void everyPinnedRecipeHasInGameHudSwitchAndACalibratedItemPath() throws Exception {
        Set<String> seen = new HashSet<>();
        int adapted = 0;
        JSONArray profiles = profiles();
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject artifact = profiles.getJSONObject(i).optJSONObject("questVivecraft");
            if (artifact == null || !seen.add(artifact.getString("checksum"))) continue;
            Path jar = artifact(artifact);
            assertEquals(artifact.getString("checksum"), net.spudzware.nativecore.runtime.RuntimeFiles.hex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar))));
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                String labels = new String(bytes(zip,"assets/vivecraft/lang/en_us.json"),java.nio.charset.StandardCharsets.UTF_8)
                    .replaceAll("\\s+", "");
                assertTrue(labels.contains("\"vivecraft.options.hudlock.wrist\":\"Wrist\""));
                assertTrue(labels.contains("\"vivecraft.options.hudlock.head\":\"Head\""));
                ZipEntry hud = zip.stream().filter(row -> row.getName().endsWith("/GuiHUDSettings.class")).findFirst().orElseThrow();
                assertTrue(new String(bytes(zip,hud.getName()),java.nio.charset.StandardCharsets.ISO_8859_1).contains("HUD_LOCK_TO"));
                ClassNode provider = read(bytes(zip,OPENXR));
                boolean calibrated = provider.methods.stream().anyMatch(m -> Arrays.stream(m.instructions.toArray())
                    .anyMatch(insn -> insn instanceof FieldInsnNode && insn.getOpcode() == org.objectweb.asm.Opcodes.PUTFIELD
                        && ((FieldInsnNode)insn).name.equals("gunAngle")));
                assertEquals(jar.toString(), calibrated, QuestTemporaryStopPatch.REVISION.equals(VrArchivePort.priorRevision(artifact)));
                if (!calibrated) {
                    adapted++;
                    ClassNode vr = read(bytes(zip,VR));
                    for (String method : new String[]{"getAimRotation","getHandRotation"})
                        assertTrue(vr.methods.stream().anyMatch(m -> m.name.equals(method) && m.desc.equals(MATRIX)));
                    assertTrue(vr.methods.stream().anyMatch(m -> m.name.equals("isControllerTracking") && m.desc.equals("(I)Z")));
                    ClassNode item = read(QuestHeldItemPose.apply(bytes(zip,QuestHeldItemPose.ENTRY)));
                    assertEquals(1, item.methods.stream().filter(m -> m.name.equals("spudzware$heldItemAngle")).count());
                    MethodNode transforms = item.methods.stream().filter(m -> m.name.equals("applyFirstPersonItemTransforms")).findFirst().orElseThrow();
                    assertEquals(1, Arrays.stream(transforms.instructions.toArray()).filter(insn -> insn instanceof MethodInsnNode
                        && ((MethodInsnNode)insn).name.equals("spudzware$heldItemAngle")).count());
                }
            }
        }
        assertTrue(seen.size() >= 40);
        assertEquals(14, adapted);
    }

    @Test public void gripArchiveChangesOnlyTheItemRendererAndRetainsOldRepairBytes() throws Exception {
        JSONArray profiles = profiles();
        JSONObject profile = null;
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject row = profiles.getJSONObject(i);
            if (row.optString("minecraftVersion").equals("26.2") && row.optJSONObject("questVivecraft") != null) {
                profile = row;
                break;
            }
        }
        assertNotNull(profile);
        JSONObject artifact = profile.getJSONObject("questVivecraft"), contract = profile.getJSONObject("adapterContract");
        Path dir = Files.createTempDirectory("quest-grip-archive");
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
        java.io.File jar = artifact(artifact).toFile();
        try {
            Path old = VrArchivePort.installForRevision(jar,dir.resolve("old").toFile(),artifact,contract,deadline,QuestTemporaryStopPatch.REVISION).toPath();
            Path patched = VrArchivePort.installForRevision(jar,dir.resolve("new").toFile(),artifact,contract,deadline,VrArchivePort.priorRevision(artifact)).toPath();
            Path repair = VrArchivePort.installForRevision(jar,dir.resolve("repair").toFile(),artifact,contract,deadline,QuestTemporaryStopPatch.REVISION).toPath();
            assertArrayEquals(Files.readAllBytes(old),Files.readAllBytes(repair));
            try (ZipFile a = new ZipFile(old.toFile()); ZipFile b = new ZipFile(patched.toFile())) {
                assertEquals(a.size(),b.size());
                Set<String> changed = new HashSet<>();
                for (ZipEntry row : Collections.list(a.entries())) {
                    ZipEntry next = b.getEntry(row.getName());
                    assertNotNull(next);
                    if (row.getCrc()!=next.getCrc() || row.getSize()!=next.getSize()) changed.add(row.getName());
                }
                assertEquals(Set.of(QuestHeldItemPose.ENTRY),changed);
            }
        } finally {
            try (java.util.stream.Stream<Path> entries = Files.walk(dir)) {
                for (Path path : entries.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
    }

    @Test public void packagedQuickSettingsAndSwordGripPreserveOtherRuntimeClasses() throws Exception {
        JSONArray profiles = profiles();
        JSONObject profile = null;
        for (int i=0;i<profiles.length();i++) {
            JSONObject row=profiles.getJSONObject(i);
            if ("26.2".equals(row.optString("minecraftVersion")) && row.has("questVivecraft")) {profile=row;break;}
        }
        assertNotNull(profile);
        JSONObject artifact=profile.getJSONObject("questVivecraft"), contract=profile.getJSONObject("adapterContract");
        Path dir=Files.createTempDirectory("quest-quick-controls");
        try {
            long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
            java.io.File jar=artifact(artifact).toFile();
            java.io.File old=VrArchivePort.installForRevision(jar,dir.resolve("old").toFile(),artifact,contract,deadline,VrArchivePort.priorRevision(artifact));
            java.io.File next=VrArchivePort.install(jar,dir.resolve("new").toFile(),artifact,contract,deadline);
            try (ZipFile a=new ZipFile(old);ZipFile b=new ZipFile(next)) {
                assertEquals(a.size()+1,b.size());
                Set<String> changed=new HashSet<>();
                for (ZipEntry row : Collections.list(a.entries())) {
                    ZipEntry replacement=b.getEntry(row.getName());
                    assertNotNull(replacement);
                    if (row.getSize()!=replacement.getSize() || row.getCrc()!=replacement.getCrc()) changed.add(row.getName());
                }
                assertEquals(Set.of(QuestQuickSettings.PAUSE,QuestHeldItemPose.ENTRY),changed);
                ClassNode item=read(bytes(b,QuestHeldItemPose.ENTRY));
                assertTrue(item.methods.stream().anyMatch(m -> m.name.equals("spudzware$swordOffset")));
                ClassNode menu=read(bytes(b,QuestQuickSettings.SCREEN+".class"));
                assertEquals(QuestQuickSettings.SCREEN,menu.name);
                assertTrue(menu.methods.stream().anyMatch(m -> m.name.equals("openPage0")));
            }
        } finally {
            try (java.util.stream.Stream<Path> entries=Files.walk(dir)) {
                for (Path path : entries.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
    }

    private JSONArray profiles() throws Exception {
        String json = new String(Files.readAllBytes(root.resolve("native/quest/src/main/assets/quest-vr-profiles.json")),java.nio.charset.StandardCharsets.UTF_8);
        return new JSONObject(json.replace("\uFEFF","")).getJSONArray("profiles");
    }

    private Path artifact(JSONObject data) throws Exception {
        return data.has("asset")
            ? root.resolve("Build/quest-living4111/assets").resolve(data.getString("asset"))
            : root.resolve("Build/quest-grip4117/pinned").resolve(data.getString("checksum")+".jar");
    }

    private static byte[] bytes(ZipFile zip,String name) throws Exception {
        try (java.io.InputStream in = zip.getInputStream(zip.getEntry(name))) { return in.readAllBytes(); }
    }

    private static ClassNode read(byte[] bytes) {
        ClassNode type = new ClassNode();
        new ClassReader(bytes).accept(type,0);
        return type;
    }
}
