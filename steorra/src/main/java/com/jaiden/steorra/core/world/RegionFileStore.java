package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.world.ChunkPos;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.CRC32;

final class RegionFileStore {
    private static final int MAGIC = 0x53545247;
    private static final int VERSION = 1;
    private static final int REGION_WIDTH = 16;
    private static final int SLOTS = REGION_WIDTH * REGION_WIDTH;
    private static final int HEADER_BYTES = 4 * Integer.BYTES;
    private static final int RECORD_BYTES = 3 * Integer.BYTES;
    private static final int MAX_CACHED_REGIONS = 128;
    private static final long COMPACT_AT_BYTES = 1024 * 1024;

    private final Path directory;
    private static final Object[] LOCKS = new Object[256];
    static { Arrays.setAll(LOCKS, ignored -> new Object()); }

    static Object fileLock(Path file) {
        return LOCKS[Math.floorMod(file.toAbsolutePath().normalize().hashCode(), LOCKS.length)];
    }
    private final LinkedHashMap<Long, Index> indexes = new LinkedHashMap<>(16, 0.75f, true);

    RegionFileStore(Path directory) {
        this.directory = directory;
    }

    boolean contains(int x, int z) throws IOException {
        Region region = Region.of(x, z);
        synchronized (lock(region)) {
            Index index = loadIndex(region);
            return index != null && index.entries[slot(x, z)] != null;
        }
    }

    byte[] read(int x, int z) throws IOException {
        Region region = Region.of(x, z);
        synchronized (lock(region)) {
            Index index = loadIndex(region);
            Entry entry = index == null ? null : index.entries[slot(x, z)];
            if (entry == null) return null;
            try (FileChannel channel = FileChannel.open(path(region), StandardOpenOption.READ)) {
                return readAt(channel, entry.offset, entry.length).array();
            }
        }
    }

    record ChunkWrite(int x, int z, byte[] bytes) {}

    void writeBatch(Region region, List<ChunkWrite> chunks) throws IOException {
        if (chunks.isEmpty()) return;
        for (ChunkWrite chunk : chunks) {
            if (!region.equals(Region.of(chunk.x, chunk.z))) {
                throw new ChunkStorageException("Chunk outside target region");
            }
            if (chunk.bytes.length == 0 || chunk.bytes.length > ChunkCodec.MAX_FILE_BYTES) {
                throw new ChunkStorageException("Invalid region chunk length");
            }
        }
        synchronized (lock(region)) {
            Index index = loadIndex(region);
            if (index == null) index = new Index();
            Files.createDirectories(directory);
            long offset = Math.max(index.end, HEADER_BYTES);
            try (FileChannel channel = FileChannel.open(path(region), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                channel.truncate(index.end);
                channel.position(index.end);
                if (index.end == 0) writeHeader(channel, region);
                for (ChunkWrite chunk : chunks) {
                    writeRecordHeader(channel, slot(chunk.x, chunk.z), chunk.bytes.length);
                    writeFully(channel, ByteBuffer.wrap(chunk.bytes));
                }
                channel.force(true);
            }
            for (ChunkWrite chunk : chunks) {
                index.record(slot(chunk.x, chunk.z), offset + RECORD_BYTES, chunk.bytes.length);
                offset = index.end;
            }
            putIndex(region, index);
            if (index.end >= COMPACT_AT_BYTES && index.end - HEADER_BYTES > 2 * index.liveBytes) {
                compact(region, index);
            }
        }
    }

    private Index loadIndex(Region region) throws IOException {
        synchronized (indexes) {
            Index cached = indexes.get(region.key());
            if (cached != null) return cached;
        }
        Path file = path(region);
        if (!Files.isRegularFile(file)) return null;
        var index = new Index();
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            long size = channel.size();
            if (size >= HEADER_BYTES) {
                ByteBuffer header = readAt(channel, 0, HEADER_BYTES);
                if (header.getInt() != MAGIC || header.getInt() != VERSION
                        || header.getInt() != region.x || header.getInt() != region.z) {
                    throw new ChunkStorageException("Invalid region header in " + file.getFileName());
                }
                index.end = HEADER_BYTES;
                while (size - index.end >= RECORD_BYTES) {
                    ByteBuffer record = readAt(channel, index.end, RECORD_BYTES);
                    int slot = record.getInt();
                    int length = record.getInt();
                    if (slot < 0 || slot >= SLOTS || length <= 0 || length > ChunkCodec.MAX_FILE_BYTES
                            || record.getInt() != recordChecksum(slot, length)) {
                        if (zeroTail(channel, index.end, size)) break;
                        throw new ChunkStorageException("Invalid record header in " + file.getFileName());
                    }
                    long dataOffset = index.end + RECORD_BYTES;
                    if (size - dataOffset < length) break;
                    index.record(slot, dataOffset, length);
                }
            }
        }
        putIndex(region, index);
        return index;
    }

    private static boolean zeroTail(FileChannel channel, long offset, long size) throws IOException {
        while (offset < size) {
            int length = (int) Math.min(8192, size - offset);
            ByteBuffer bytes = readAt(channel, offset, length);
            while (bytes.hasRemaining()) if (bytes.get() != 0) return false;
            offset += length;
        }
        return true;
    }

    private void compact(Region region, Index original) throws IOException {
        Path file = path(region);
        Path temporary = Files.createTempFile(directory, "region-", ".tmp");
        var replacement = new Index();
        try {
            try (FileChannel source = FileChannel.open(file, StandardOpenOption.READ);
                 FileChannel target = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                writeHeader(target, region);
                for (int slot = 0; slot < original.entries.length; slot++) {
                    Entry entry = original.entries[slot];
                    if (entry == null) continue;
                    writeRecordHeader(target, slot, entry.length);
                    long offset = target.position();
                    writeFully(target, readAt(source, entry.offset, entry.length));
                    replacement.record(slot, offset, entry.length);
                }
                target.force(true);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                putIndex(region, replacement);
            } catch (AtomicMoveNotSupportedException ignored) {
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void putIndex(Region region, Index index) {
        synchronized (indexes) {
            indexes.put(region.key(), index);
            if (indexes.size() > MAX_CACHED_REGIONS) indexes.pollFirstEntry();
        }
    }

    private Object lock(Region region) {
        return fileLock(path(region));
    }

    private Path path(Region region) {
        return directory.resolve("r." + region.x + "." + region.z + ".str");
    }

    private static int slot(int x, int z) {
        return Math.floorMod(z, REGION_WIDTH) * REGION_WIDTH + Math.floorMod(x, REGION_WIDTH);
    }

    private static void writeHeader(FileChannel channel, Region region) throws IOException {
        writeFully(channel, ByteBuffer.allocate(HEADER_BYTES)
                .putInt(MAGIC).putInt(VERSION).putInt(region.x).putInt(region.z).flip());
    }

    private static void writeRecordHeader(FileChannel channel, int slot, int length) throws IOException {
        writeFully(channel, ByteBuffer.allocate(RECORD_BYTES)
                .putInt(slot).putInt(length).putInt(recordChecksum(slot, length)).flip());
    }

    private static int recordChecksum(int slot, int length) {
        var crc = new CRC32();
        crc.update(ByteBuffer.allocate(2 * Integer.BYTES).putInt(slot).putInt(length).flip());
        return (int) crc.getValue();
    }

    private static ByteBuffer readAt(FileChannel channel, long offset, int bytes) throws IOException {
        ByteBuffer output = ByteBuffer.allocate(bytes);
        while (output.hasRemaining()) {
            if (channel.read(output, offset + output.position()) < 0) throw new EOFException("Truncated region file");
        }
        return output.flip();
    }

    private static void writeFully(FileChannel channel, ByteBuffer input) throws IOException {
        while (input.hasRemaining()) {
            if (channel.write(input) == 0) throw new IOException("Region file write made no progress");
        }
    }

    record Region(int x, int z) {
        static Region of(int chunkX, int chunkZ) {
            return new Region(Math.floorDiv(chunkX, REGION_WIDTH), Math.floorDiv(chunkZ, REGION_WIDTH));
        }

        long key() { return ChunkPos.key(x, z); }
    }

    private record Entry(long offset, int length) {}

    private static final class Index {
        private final Entry[] entries = new Entry[SLOTS];
        private long end;
        private long liveBytes;

        void record(int slot, long offset, int length) {
            Entry previous = entries[slot];
            if (previous != null) liveBytes -= RECORD_BYTES + previous.length;
            entries[slot] = new Entry(offset, length);
            liveBytes += RECORD_BYTES + length;
            end = offset + length;
        }
    }
}
