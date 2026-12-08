package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.ContentPolicy;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Isolated LGPL jar adaptation: preserve gameplay classes, remove desktop native payloads. */
public final class VrArchivePort {
    private static final String QUICK_CONTROLS_REVISION = "quest-session-4041-v3-quick-controls-v1";
    private static final String TOOL_GRIP_REVISION = "quest-session-4041-v3-quick-controls-v2";
    private static final String HUD_CONTROLS_REVISION = "quest-session-4041-v3-quick-controls-v3";
    private static final String RUNNING_REVISION = "quest-session-4041-v3-radial-actions-v3-running-frames";
    private static final String RADIAL_REVISION = "quest-session-4041-v3-radial-actions-v2-inventory";
    private static final String HELD_ITEM_REVISION = "quest-session-4041-v3-held-item-v1";
    private VrArchivePort() {}
    public static String revision(JSONObject artifact) { return RUNNING_REVISION; }
    static String priorRevision(JSONObject artifact) {
        String version = artifact.optString("version");
        // These providers omit the aim/grip calibration. The other pinned providers already do it.
        return version.startsWith("26.") || version.equals("1.19.2-1.2.4") || version.equals("1.19.4-1.2.4")
            ? HELD_ITEM_REVISION : QuestTemporaryStopPatch.REVISION;
    }
    private static boolean desktop(String path) {
        String n = path.toLowerCase(Locale.ROOT);
        return n.endsWith(".dll") || n.endsWith(".dylib") || n.endsWith(".so") || n.endsWith(".exe")
            || n.contains("natives-linux") || n.contains("natives-windows") || n.contains("natives-macos");
    }
    public static File install(File original, File directory, JSONObject artifact, JSONObject contract, long deadline) throws Exception {
        return installForRevision(original,directory,artifact,contract,deadline,revision(artifact));
    }
    public static File installLegacy(File original,File directory,JSONObject artifact,JSONObject contract,long deadline)throws Exception {
        return installForRevision(original,directory,artifact,contract,deadline,"");
    }
    public static File installForRevision(File original,File directory,JSONObject artifact,JSONObject contract,
                                   long deadline,String revision)throws Exception {
        boolean runningFrames = RUNNING_REVISION.equals(revision);
        boolean radial = runningFrames || RADIAL_REVISION.equals(revision);
        boolean expanded = radial || HUD_CONTROLS_REVISION.equals(revision);
        boolean toolGrip = expanded || TOOL_GRIP_REVISION.equals(revision);
        boolean quickControls = toolGrip || QUICK_CONTROLS_REVISION.equals(revision);
        boolean heldItem = HELD_ITEM_REVISION.equals(revision) || quickControls && HELD_ITEM_REVISION.equals(priorRevision(artifact));
        boolean sessionPatch = quickControls || heldItem || QuestTemporaryStopPatch.REVISION.equals(revision);
        if (!sessionPatch && !revision.isEmpty()) throw new IOException("Unknown Vivecraft port revision");
        if(!RuntimeFiles.hash(original,artifact.getString("checksum"),deadline).equals(artifact.getString("checksum")))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VIVECRAFT,"BROKEN","Vivecraft publisher artifact pin mismatch");
        QuestPublicProfileResolver.contract(original, contract);
        String source = RuntimeFiles.sha256(original, deadline);
        File target = RuntimeFiles.safe(directory, source + (sessionPatch?"-mobile-" + revision:"-mobile-v1") + ".jar");
        File receipt = new File(target + ".json");
        if (target.isFile() && receipt.isFile()) {
            JSONObject old = RuntimeFiles.object(receipt);
            if (source.equals(old.optString("sourceSha256")) && RuntimeFiles.sha256(target, deadline).equals(old.optString("sha256"))) {
                MobileModPolicy.inspect(target); return target;
            }
        }
        directory.mkdirs(); File partial = new File(target + ".partial"); JSONArray removed = new JSONArray();
        try { rewrite(original, partial, deadline, removed, sessionPatch, heldItem, quickControls, toolGrip, expanded, radial, runningFrames); }
        catch (Exception failure) { java.nio.file.Files.deleteIfExists(partial.toPath()); throw failure; }
        MobileModPolicy.inspect(partial); QuestPublicProfileResolver.contract(partial, contract);
        RuntimeFiles.move(partial, target);
        RuntimeFiles.write(receipt, new JSONObject().put("schemaVersion", 1).put("sourceSha256", source)
            .put("sha256", RuntimeFiles.sha256(target, deadline)).put("upstream", artifact)
            .put("adaptation", "STRIP_DESKTOP_NATIVES_AND_QUEST_SESSION_V3").put("removed", removed)
            .put("gameplayClassesModified", true).put("questSessionPatch", revision));
        return target;
    }
    /** Deterministic STORED output, without retaining all decompressed entries and a second output archive. */
    private static void rewrite(File file, File output, long deadline, JSONArray removed, boolean sessionPatch, boolean heldItem, boolean quickControls, boolean toolGrip, boolean expanded, boolean radial, boolean runningFrames) throws Exception {
        try (ZipFile source = new ZipFile(file)) {
            TreeMap<String, ZipEntry> entries = new TreeMap<>();
            Enumeration<? extends ZipEntry> iterator = source.entries();
            while (iterator.hasMoreElements()) {
                ZipEntry entry = iterator.nextElement(); String name = entry.getName(); ContentPolicy.archivePath(name);
                if (entry.isDirectory()) continue;
                if (desktop(name) || name.matches("(?i)META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) { removed.put(name); continue; }
                if (entries.putIfAbsent(name, entry) != null || entries.size() > 20000) throw new IOException("Duplicate/oversized Vivecraft archive");
                if (entry.getSize() < 0 || entry.getSize() > 48L*1024*1024) throw new IOException("Vivecraft entry budget exceeded");
            }
            Map<String, byte[]> changed = new HashMap<>();
            ZipEntry metadata = entries.get("fabric.mod.json");
            if (metadata != null) {
                JSONObject mod = new JSONObject(new String(smallEntry(source,metadata,1024*1024,deadline), StandardCharsets.UTF_8));
                JSONArray declared = mod.optJSONArray("jars"), kept = new JSONArray();
                if (declared != null) for (int i=0;i<declared.length();i++) { JSONObject row=declared.getJSONObject(i); if(entries.containsKey(row.getString("file")))kept.put(row); }
                mod.put("jars",kept); changed.put(metadata.getName(),mod.toString().getBytes(StandardCharsets.UTF_8));
            }
            String provider = QuestRadialActions.OPENXR + ".class";
            String renderer = "org/vivecraft/client_vr/provider/openxr/OpenXRStereoRenderer.class";
            boolean sessionGuard = false;
            if (sessionPatch && entries.containsKey(provider)) {
                byte[] original = classEntry(source, entries, provider, deadline);
                byte[] patched = runningFrames ? QuestRunningFramePatch.provider(original) : QuestStoppedFramePatch.apply(provider, original);
                sessionGuard = !runningFrames && radial && QuestStoppedFramePatch.hasSessionFlag(original);
                if (sessionGuard && patched == original)
                    patched = QuestStoppedFramePatch.guardFrames(patched, false);
                if (radial) patched = QuestRadialActions.cameraBinding(patched);
                changed.put(provider, QuestTemporaryStopPatch.apply(patched));
            }
            if (sessionPatch && entries.containsKey(renderer)) {
                byte[] original = classEntry(source, entries, renderer, deadline);
                byte[] patched = runningFrames ? QuestRunningFramePatch.renderer(original) : QuestStoppedFramePatch.apply(renderer, original);
                if (sessionGuard && patched == original)
                    patched = QuestStoppedFramePatch.guardFrames(patched, true);
                if (patched != original) changed.put(renderer, patched);
            }
            String bindings = QuestRadialActions.MCVR + ".class";
            String hud = "org/vivecraft/mixin/client_vr/gui/HudVRMixin.class";
            if (radial && entries.containsKey(bindings) && entries.containsKey(hud)) {
                byte[] original = classEntry(source, entries, bindings, deadline);
                byte[] patched = QuestRadialActions.playerList(original, classEntry(source, entries, hud, deadline));
                if (patched != original) changed.put(bindings, patched);
            }
            if(heldItem||quickControls){
                byte[] item=classEntry(source,entries,QuestHeldItemPose.ENTRY,deadline);
                if(heldItem)item=QuestHeldItemPose.apply(item);
                if(quickControls)item=QuestHeldItemPose.swordGrip(item, toolGrip);
                changed.put(QuestHeldItemPose.ENTRY,item);
            }
            byte[] quickScreen=null;
            if(quickControls){
                changed.put(QuestQuickSettings.PAUSE, QuestQuickSettings.pause(classEntry(source,entries,QuestQuickSettings.PAUSE,deadline)));
                quickScreen=QuestQuickSettings.screen(classEntry(source,entries,QuestQuickSettings.HUD,deadline),
                    classEntry(source,entries,QuestQuickSettings.OPTIONS+".class",deadline),
                    entries.containsKey("org/vivecraft/client/gui/settings/GuiBindings.class"),
                    entries.containsKey("org/vivecraft/client/gui/settings/GuiRadialSettings.class"), expanded,
                    entries.containsKey("org/vivecraft/client/gui/settings/GuiRenderOpticsSettings.class"),
                    expanded && entries.containsKey(QuestQuickSettings.VR_PROVIDER+".class")
                        && QuestQuickSettings.canRecenter(classEntry(source,entries,QuestQuickSettings.VR_PROVIDER+".class",deadline)));
            }
            long total=0;byte[] buffer=new byte[32768];
            try (OutputStream guarded=StorageGuard.output(output);
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(guarded,64*1024))) {
                for (Map.Entry<String,ZipEntry> row:entries.entrySet()) {
                    check(deadline);byte[] replacement=changed.get(row.getKey());ZipEntry original=row.getValue(),entry=new ZipEntry(row.getKey());
                    entry.setTime(946684800000L);entry.setMethod(ZipEntry.STORED);
                    CRC32 crc=new CRC32();if(replacement!=null)crc.update(replacement);
                    entry.setSize(replacement==null?original.getSize():replacement.length);entry.setCrc(replacement==null?original.getCrc():crc.getValue());
                    zip.putNextEntry(entry);
                    if(replacement!=null){total+=replacement.length;if(total>192L*1024*1024)throw new IOException("Vivecraft archive budget exceeded");zip.write(replacement);}
                    else try(InputStream in=source.getInputStream(original)) {
                        long length=0;int n;while((n=in.read(buffer))!=-1){check(deadline);length+=n;total+=n;if(length>48L*1024*1024||total>192L*1024*1024)throw new IOException("Vivecraft archive budget exceeded");crc.update(buffer,0,n);zip.write(buffer,0,n);}
                        if(length!=original.getSize()||crc.getValue()!=original.getCrc())throw new IOException("Vivecraft source entry integrity mismatch");
                    }
                    zip.closeEntry();
                }
                if(quickScreen!=null){
                    check(deadline);
                    if(total+quickScreen.length>192L*1024*1024)throw new IOException("Vivecraft archive budget exceeded");
                    ZipEntry screen=new ZipEntry(QuestQuickSettings.SCREEN+".class");
                    if(entries.containsKey(screen.getName()))throw new IOException("Duplicate Quest settings screen");
                    screen.setTime(946684800000L);screen.setMethod(ZipEntry.STORED);
                    CRC32 crc=new CRC32();crc.update(quickScreen);
                    screen.setSize(quickScreen.length);screen.setCrc(crc.getValue());
                    zip.putNextEntry(screen);zip.write(quickScreen);zip.closeEntry();
                }
            }
        }
    }
    private static byte[] classEntry(ZipFile source,Map<String,ZipEntry> entries,String name,long deadline)throws Exception {
        ZipEntry entry=entries.get(name);
        if(entry==null)throw new IOException("Missing Vivecraft class: "+name);
        return smallEntry(source,entry,4*1024*1024,deadline);
    }
    private static void check(long deadline)throws InterruptedIOException {if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Vivecraft adaptation deadline");}
    private static byte[] smallEntry(ZipFile source,ZipEntry entry,int limit,long deadline)throws Exception {
        if(entry.getSize()>limit)throw new IOException("Vivecraft patch input exceeds limit");
        try(InputStream in=source.getInputStream(entry);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;CRC32 crc=new CRC32();while((n=in.read(buffer))!=-1){check(deadline);if(out.size()+n>limit)throw new IOException("Vivecraft patch input exceeds limit");out.write(buffer,0,n);crc.update(buffer,0,n);}
            if(out.size()!=entry.getSize()||crc.getValue()!=entry.getCrc())throw new IOException("Vivecraft patch input integrity mismatch");return out.toByteArray();
        }
    }
}
