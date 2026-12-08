package net.spudzware.processor;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipFile;
import java.util.zip.ZipEntry;
import java.io.DataInputStream;

/** Preserves Forge ZIP metadata while recovering the exact compression required by its checksums. */
final class ForgeProcessorArchive {
    private static final long LOCAL = 0x04034b50L;
    private static final long CENTRAL = 0x02014b50L;
    private static final long DESCRIPTOR = 0x08074b50L;
    private static final long END = 0x06054b50L;
    private static final long ZIP64_MARKER = 0xffffffffL;

    static File originalInput(String main, String[] args, File output) throws IOException {
        if (!"net.minecraftforge.jarsplitter.ConsoleTool".equals(main)) return null;
        File input = null;
        boolean splitOutput = false;
        File canonicalOutput = output.getCanonicalFile();
        for (int i = 0; i + 1 < args.length; i++) {
            switch (args[i]) {
                case "--input":
                    input = new File(args[++i]).getCanonicalFile();
                    break;
                case "--slim":
                case "--extra":
                case "--data":
                    splitOutput |= canonicalOutput.equals(new File(args[++i]).getCanonicalFile());
                    break;
                case "--srg":
                    i++;
                    break;
                default:
                    break;
            }
        }
        return splitOutput && !canonicalOutput.equals(input) ? input : null;
    }

    static void restoreCompression(File original, File split, Path candidate) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(original, "r")) {
            Directory source = readDirectory(input);
            byte[] buffer = new byte[65536];
            rewrite(split, candidate, (name, header, output) -> {
                byte[] originalHeader = source.entries.get(name);
                require(originalHeader != null
                        && (u16(originalHeader, 8) & 1) == 0
                        && u16(originalHeader, 10) == 8
                        && u32(header, 16) == u32(originalHeader, 16)
                        && u32(header, 24) == u32(originalHeader, 24)
                        && Arrays.equals(name(header), name(originalHeader)));
                byte[] originalLocal = readLocal(input, originalHeader);
                long originalSize = u32(originalHeader, 20);
                long originalStart = u32(originalHeader, 42) + originalLocal.length;
                require(originalStart + originalSize <= source.offset);
                input.seek(originalStart);
                for (long remaining = originalSize; remaining > 0;) {
                    int length = (int) Math.min(buffer.length, remaining);
                    input.readFully(buffer, 0, length);
                    output.write(buffer, 0, length);
                    remaining -= length;
                }
                return originalSize;
            });
        }
    }

    static boolean isPatchOutput(String main, String[] args, File output) throws IOException {
        if (!"net.minecraftforge.binarypatcher.ConsoleTool".equals(main)) return false;
        for (int i = 0; i + 1 < args.length; i++) {
            if ("--output".equals(args[i])) return output.getCanonicalFile().equals(new File(args[i + 1]).getCanonicalFile());
        }
        return false;
    }

    static void recompressPatchedClient(File patched, Path candidate) throws IOException {
        try (ZipFile zip = new ZipFile(patched)) {
            rewrite(patched, candidate, (name, header, output) -> {
                ZipEntry entry = zip.getEntry(name);
                require(entry != null && entry.getSize() == u32(header, 24) && entry.getSize() <= 16L * 1024 * 1024);
                byte[] content = new byte[(int) entry.getSize()];
                try (DataInputStream stream = new DataInputStream(zip.getInputStream(entry))) {
                    stream.readFully(content);
                    require(stream.read() == -1);
                }
                byte[] compressed = ForgeReferenceDeflate.compress(content);
                output.write(compressed);
                return compressed.length;
            });
        }
    }

    private interface Compression {
        long write(String name, byte[] central, RandomAccessFile output) throws IOException;
    }

    private static void rewrite(File archive, Path candidate, Compression compression) throws IOException {
        try (RandomAccessFile generated = new RandomAccessFile(archive, "r");
             RandomAccessFile output = new RandomAccessFile(candidate.toFile(), "rw")) {
            Directory target = readDirectory(generated);
            for (Map.Entry<String, byte[]> entry : target.entries.entrySet()) {
                byte[] header = entry.getValue();
                require(u16(header, 8) == 0x0808 && u16(header, 10) == 8);
                byte[] local = readLocal(generated, header);
                long descriptorStart = u32(header, 42) + local.length + u32(header, 20);
                require(descriptorStart + 16 <= target.offset);
                generated.seek(descriptorStart);
                byte[] descriptor = read(generated, 16);
                require(u32(descriptor, 0) == DESCRIPTOR
                        && u32(descriptor, 4) == u32(header, 16)
                        && u32(descriptor, 8) == u32(header, 20)
                        && u32(descriptor, 12) == u32(header, 24)
                        && u32(local, 18) == 0 && u32(local, 22) == 0);
                long localOffset = output.getFilePointer();
                output.write(local);
                long compressedSize = compression.write(entry.getKey(), header, output);
                put32(header, 42, localOffset);
                put32(header, 20, compressedSize);
                put32(descriptor, 8, compressedSize);
                output.write(descriptor);
            }
            long centralOffset = output.getFilePointer();
            for (byte[] header : target.entries.values()) output.write(header);
            put32(target.end, 12, output.getFilePointer() - centralOffset);
            put32(target.end, 16, centralOffset);
            output.write(target.end);
        }
    }

    private static Directory readDirectory(RandomAccessFile file) throws IOException {
        // Minecraft's client archive and the JDK splitter outputs use single-disk ZIP32.
        require(file.length() >= 22 && file.length() < ZIP64_MARKER);
        file.seek(file.length() - 22);
        byte[] end = read(file, 22);
        int count = u16(end, 10);
        long offset = u32(end, 16);
        long size = u32(end, 12);
        require(u32(end, 0) == END && u32(end, 4) == 0 && u16(end, 8) == count
                && count != 0xffff && u16(end, 20) == 0 && size <= 32L * 1024 * 1024
                && offset + size == file.length() - 22);
        file.seek(offset);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            byte[] header = read(file, 46);
            int tail = u16(header, 28) + u16(header, 30) + u16(header, 32);
            require(u32(header, 0) == CENTRAL && u16(header, 34) == 0
                    && u32(header, 20) < ZIP64_MARKER && u32(header, 24) < ZIP64_MARKER
                    && u32(header, 42) + 30 <= offset && file.getFilePointer() + tail <= offset + size);
            header = Arrays.copyOf(header, 46 + tail);
            file.readFully(header, 46, tail);
            require(entries.put(new String(name(header), StandardCharsets.UTF_8), header) == null);
        }
        require(file.getFilePointer() == offset + size);
        return new Directory(offset, end, entries);
    }

    private static byte[] readLocal(RandomAccessFile file, byte[] central) throws IOException {
        file.seek(u32(central, 42));
        byte[] header = read(file, 30);
        int nameLength = u16(header, 26);
        require(u32(header, 0) == LOCAL && u16(header, 6) == u16(central, 8)
                && u16(header, 8) == u16(central, 10) && nameLength == u16(central, 28));
        int tail = nameLength + u16(header, 28);
        header = Arrays.copyOf(header, 30 + tail);
        file.readFully(header, 30, tail);
        require(Arrays.equals(name(central), Arrays.copyOfRange(header, 30, 30 + nameLength)));
        return header;
    }

    private static byte[] name(byte[] central) {
        return Arrays.copyOfRange(central, 46, 46 + u16(central, 28));
    }

    private static byte[] read(RandomAccessFile file, int length) throws IOException {
        byte[] result = new byte[length];
        file.readFully(result);
        return result;
    }

    private static int u16(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8);
    }

    private static long u32(byte[] bytes, int offset) {
        return u16(bytes, offset) | ((long) u16(bytes, offset + 2) << 16);
    }

    private static void put32(byte[] bytes, int offset, long value) throws IOException {
        require(value < ZIP64_MARKER);
        for (int i = 0; i < 4; i++) bytes[offset + i] = (byte) (value >>> (8 * i));
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Unsupported or inconsistent Forge split ZIP");
    }

    private static final class Directory {
        final long offset;
        final byte[] end;
        final Map<String, byte[]> entries;

        Directory(long offset, byte[] end, Map<String, byte[]> entries) {
            this.offset = offset;
            this.end = end;
            this.entries = entries;
        }
    }
}
