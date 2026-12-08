package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.runtime.RuntimeLease;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class PhoneWorldExport {
    static final int REQUEST = 732;

    private PhoneWorldExport() {}

    static File[] worlds(NativeInstances instances, String id) throws Exception {
        File saves = new File(instances.gameDirectory(id), "saves");
        if (Files.isSymbolicLink(saves.toPath())) throw new IOException("Unsafe saves directory.");
        File[] result = saves.listFiles(world -> world.isDirectory()
            && !Files.isSymbolicLink(world.toPath()) && new File(world, "level.dat").isFile());
        if (result == null) return new File[0];
        Arrays.sort(result, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    static Intent destination(String name) {
        return new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "Minecraft - " + name + ".zip");
    }

    static void export(Activity activity, NativeInstances instances, String id, String name, Uri uri)
        throws Exception {
        try (RuntimeLease lease = RuntimeLease.acquire(instances.directory(id))) {
            File world = Arrays.stream(worlds(instances, id)).filter(folder -> name.equals(folder.getName()))
                .findFirst().orElseThrow(() -> new IOException("This world is no longer available."));
            try (var destination = activity.getContentResolver().openOutputStream(uri, "w")) {
                if (destination == null) throw new IOException("Could not open the selected destination.");
                try (var archive = new ZipOutputStream(new BufferedOutputStream(destination))) {
                    writeWorld(world.toPath(), archive);
                }
            }
        }
    }

    private static void writeWorld(Path world, ZipOutputStream archive) throws IOException {
        var remaining = new ArrayDeque<Path>();
        remaining.add(world);
        int entries = 0;
        while (!remaining.isEmpty()) {
            if (++entries > 100_000 || Thread.currentThread().isInterrupted())
                throw new IOException("World export was interrupted or contains too many files.");
            Path path = remaining.removeFirst();
            if (Files.isSymbolicLink(path)) throw new IOException("World contains a symbolic link.");
            if (Files.isDirectory(path)) {
                try (var children = Files.newDirectoryStream(path)) {
                    for (Path child : children) remaining.add(child);
                }
                continue;
            }
            if (path.equals(world.resolve("session.lock"))) continue;
            if (!Files.isRegularFile(path)) throw new IOException("World contains an unsupported file.");
            String name = world.getFileName() + "/" + world.relativize(path).toString().replace(File.separatorChar, '/');
            if (name.indexOf((char) 92) >= 0) throw new IOException("World contains an unsupported filename.");
            archive.putNextEntry(new ZipEntry(name));
            Files.copy(path, archive);
            archive.closeEntry();
        }
    }
}
