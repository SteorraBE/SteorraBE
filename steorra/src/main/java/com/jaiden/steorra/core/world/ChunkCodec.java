package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.SubChunk;
import com.jaiden.steorra.api.world.chunk.ChunkSnapshot;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.function.IntUnaryOperator;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class ChunkCodec {
    private static final int MAGIC = 0x53544348;
    private static final int LEGACY_VERSION = 1;
    private static final int DENSE_VERSION = 2;
    private static final int VERSION = 3;
    private static final int MAX_RAW_BYTES = 16 * 1024 * 1024;
    private static final int MAX_COMPRESSED_BYTES = 8 * 1024 * 1024;
    static final int MAX_FILE_BYTES = MAX_COMPRESSED_BYTES + 5 * Integer.BYTES;
    private static final int INFLATE_BUFFER_BYTES = 32 * 1024;

    private ChunkCodec() {}

    static byte[] encode(ChunkSnapshot snapshot, BlockStateRegistry registry) {
        try {
            byte[] raw = NativeChunkPayload.write(snapshot, registry);
            boundedLength(raw.length, MAX_RAW_BYTES, "raw payload");
            CRC32 checksum = new CRC32();
            checksum.update(raw);
            ByteArrayOutputStream compressedBytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(compressedBytes)) {
                gzip.write(raw);
            }
            boundedLength(compressedBytes.size(), MAX_COMPRESSED_BYTES, "compressed payload");

            ByteArrayOutputStream fileBytes = new ByteArrayOutputStream(compressedBytes.size() + 20);
            try (DataOutputStream output = new DataOutputStream(fileBytes)) {
                output.writeInt(MAGIC);
                output.writeInt(VERSION);
                output.writeInt(raw.length);
                output.writeInt((int) checksum.getValue());
                output.writeInt(compressedBytes.size());
                compressedBytes.writeTo(output);
            }
            return fileBytes.toByteArray();
        } catch (IOException exception) {
            throw new ChunkStorageException("Failed to encode chunk " + snapshot.x() + ',' + snapshot.z(), exception);
        }
    }

    static ChunkSnapshot decode(byte[] fileBytes, int expectedX, int expectedZ, IntUnaryOperator legacyStateIds,
                                BlockStateRegistry registry) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(fileBytes))) {
            if (input.readInt() != MAGIC) throw new ChunkStorageException("Invalid chunk file magic");
            int version = input.readInt();
            if (version != LEGACY_VERSION && version != DENSE_VERSION && version != VERSION) {
                throw new ChunkStorageException("Unsupported chunk file version " + version);
            }
            int rawLength = boundedLength(input.readInt(), MAX_RAW_BYTES, "raw payload");
            int expectedChecksum = input.readInt();
            int compressedLength = boundedLength(input.readInt(), MAX_COMPRESSED_BYTES, "compressed payload");
            if (compressedLength != input.available()) {
                throw new ChunkStorageException("Chunk file length does not match its header");
            }
            byte[] compressed = input.readNBytes(compressedLength);
            byte[] raw = inflate(compressed, rawLength);
            CRC32 checksum = new CRC32();
            checksum.update(raw);
            if ((int) checksum.getValue() != expectedChecksum) {
                throw new ChunkStorageException("Chunk checksum mismatch");
            }
            ChunkSnapshot snapshot = version == VERSION ? NativeChunkPayload.read(raw, registry)
                    : decodeDensePayload(raw, version == LEGACY_VERSION ? legacyStateIds : IntUnaryOperator.identity());
            if (snapshot.x() != expectedX || snapshot.z() != expectedZ) {
                throw new ChunkStorageException("Chunk coordinates do not match filename");
            }
            return snapshot;
        } catch (EOFException exception) {
            throw new ChunkStorageException("Truncated chunk file", exception);
        } catch (IOException exception) {
            throw new ChunkStorageException("Failed to decode chunk " + expectedX + ',' + expectedZ, exception);
        }
    }

    private static ChunkSnapshot decodeDensePayload(byte[] raw, IntUnaryOperator stateIds) {
        ByteBuffer input = ByteBuffer.wrap(raw);
        try {
            int x = input.getInt();
            int z = input.getInt();
            int minY = input.getInt();
            int height = input.getInt();
            int airStateId = readStateId(input, stateIds);
            if ((minY & 15) != 0 || height <= 0 || (height & 15) != 0 || height > 4096) {
                throw new ChunkStorageException("Invalid chunk world bounds");
            }
            int sectionCount = input.getInt();
            if (sectionCount != height / SubChunk.SIZE) {
                throw new ChunkStorageException("Invalid chunk section count " + sectionCount);
            }
            int[][][] blockLayers = new int[sectionCount][][];
            int[][] biomes = new int[sectionCount][SubChunk.BLOCK_COUNT];
            for (int sectionIndex = 0; sectionIndex < sectionCount; sectionIndex++) {
                int layerCount = input.getInt();
                if (layerCount <= 0 || layerCount > 8) {
                    throw new ChunkStorageException("Invalid block layer count " + layerCount);
                }
                blockLayers[sectionIndex] = new int[layerCount][SubChunk.BLOCK_COUNT];
                for (int layer = 0; layer < layerCount; layer++) {
                    int[] layerValues = blockLayers[sectionIndex][layer];
                    readSection(input, layerValues);
                    for (int index = 0; index < layerValues.length; index++) {
                        layerValues[index] = migrateStateId(layerValues[index], stateIds);
                    }
                }
                int[] biomeValues = biomes[sectionIndex];
                readSection(input, biomeValues);
                for (int id : biomeValues) nonNegative(id, "biome ID");
            }
            if (input.hasRemaining()) throw new ChunkStorageException("Trailing data in chunk payload");
            return new ChunkSnapshot(x, z, minY, height, airStateId, blockLayers, biomes);
        } catch (BufferUnderflowException exception) {
            throw new ChunkStorageException("Truncated chunk file", exception);
        }
    }

    private static int readStateId(ByteBuffer input, IntUnaryOperator stateIds) {
        return migrateStateId(input.getInt(), stateIds);
    }

    private static void readSection(ByteBuffer input, int[] values) {
        input.asIntBuffer().get(values);
        input.position(input.position() + values.length * Integer.BYTES);
    }

    private static int migrateStateId(int value, IntUnaryOperator stateIds) {
        int id = nonNegative(value, "block state ID");
        try {
            return stateIds.applyAsInt(id);
        } catch (IllegalArgumentException exception) {
            throw new ChunkStorageException("Cannot migrate legacy block state ID " + id, exception);
        }
    }

    private static byte[] inflate(byte[] compressed, int expectedLength) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed),
                Math.min(INFLATE_BUFFER_BYTES, compressed.length))) {
            byte[] raw = new byte[expectedLength];
            if (gzip.readNBytes(raw, 0, expectedLength) != expectedLength) {
                throw new ChunkStorageException("Chunk decompressed length does not match its header");
            }
            if (gzip.read() != -1) throw new ChunkStorageException("Chunk payload exceeds declared length");
            return raw;
        }
    }

    private static int boundedLength(int value, int maximum, String label) {
        if (value <= 0 || value > maximum) throw new ChunkStorageException("Invalid " + label + " length " + value);
        return value;
    }

    private static int nonNegative(int value, String label) {
        if (value < 0) throw new ChunkStorageException("Invalid negative " + label);
        return value;
    }
}
