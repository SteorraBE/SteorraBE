package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.ChunkSnapshot;
import com.jaiden.steorra.api.world.chunk.SubChunk;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;

final class NativeChunkPayload {
    private static final int UNIFORM = 0;
    private static final int RUNS = 1;
    private static final int INDEXED = 2;
    private static final int CELLS = SubChunk.BLOCK_COUNT;
    private static final int MAX_SECTIONS = 256;
    private static final int MAX_LAYERS = 8;
    private static final int MAX_STATES = MAX_SECTIONS * MAX_LAYERS * CELLS + 1;

    private NativeChunkPayload() {}

    static byte[] write(ChunkSnapshot chunk, BlockStateRegistry registry) throws IOException {
        if (chunk.sectionCount() < 1 || chunk.sectionCount() > MAX_SECTIONS) {
            throw new ChunkStorageException("Invalid chunk section count " + chunk.sectionCount());
        }
        var dictionary = new LinkedHashMap<Integer, Integer>();
        IntUnaryOperator blockKey = registry == null ? IntUnaryOperator.identity()
                : id -> dictionary.computeIfAbsent(id, ignored -> dictionary.size());
        int air = blockKey.applyAsInt(chunk.airStateId());
        var payload = new ByteArrayOutputStream();
        var sections = new DataOutputStream(payload);
        for (int section = 0; section < chunk.sectionCount(); section++) {
            int layerCount = chunk.layerCount(section);
            if (layerCount < 1 || layerCount > MAX_LAYERS) throw new ChunkStorageException("Invalid block layer count");
            sections.writeByte(layerCount);
            for (int layer = 0; layer < layerCount; layer++) {
                int sectionIndex = section;
                int layerIndex = layer;
                writeCells(sections, cell -> chunk.blockStateId(sectionIndex, layerIndex, cell), blockKey);
            }
            int sectionIndex = section;
            writeCells(sections, cell -> chunk.biomeId(sectionIndex, cell), IntUnaryOperator.identity());
        }

        var bytes = new ByteArrayOutputStream(payload.size() + 32);
        var output = new DataOutputStream(bytes);
        output.writeInt(chunk.x());
        output.writeInt(chunk.z());
        output.writeInt(chunk.minY());
        output.writeInt(chunk.height());
        output.writeInt(air);
        output.writeInt(dictionary.size());
        for (int stateId : dictionary.keySet()) writeState(output, registry.state(stateId));
        payload.writeTo(output);
        return bytes.toByteArray();
    }

    private static void writeCells(DataOutputStream output, IntUnaryOperator valueAt, IntUnaryOperator storedValue)
            throws IOException {
        int first = valueAt.applyAsInt(0);
        int different = 1;
        while (different < CELLS && valueAt.applyAsInt(different) == first) different++;
        if (different == CELLS) {
            output.writeByte(UNIFORM);
            output.writeInt(storedValue.applyAsInt(first));
            return;
        }

        var palette = new LinkedHashMap<Integer, Integer>();
        palette.put(first, 0);
        int[] indices = new int[CELLS];
        int previous = 0;
        int runs = 1;
        for (int cell = different; cell < CELLS; cell++) {
            int index = palette.computeIfAbsent(valueAt.applyAsInt(cell), ignored -> palette.size());
            indices[cell] = index;
            if (index != previous) runs++;
            previous = index;
        }

        boolean narrow = palette.size() <= 256;
        boolean useRuns = Integer.BYTES * runs < CELLS * (narrow ? 1 : 2);
        output.writeByte(useRuns ? RUNS : INDEXED);
        output.writeShort(palette.size());
        for (int value : palette.keySet()) output.writeInt(storedValue.applyAsInt(value));
        if (useRuns) {
            int start = 0;
            for (int end = 1; end <= CELLS; end++) {
                if (end < CELLS && indices[start] == indices[end]) continue;
                output.writeShort(end - start);
                output.writeShort(indices[start]);
                start = end;
            }
        } else {
            byte[] packed = new byte[CELLS * (narrow ? 1 : 2)];
            for (int cell = 0, offset = 0; cell < CELLS; cell++) {
                int index = indices[cell];
                if (!narrow) packed[offset++] = (byte) (index >>> 8);
                packed[offset++] = (byte) index;
            }
            output.write(packed);
        }
    }

    static ChunkSnapshot read(byte[] payload, BlockStateRegistry registry) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(payload));
        int x = input.readInt();
        int z = input.readInt();
        int minY = input.readInt();
        int height = input.readInt();
        if ((minY & 15) != 0 || height < SubChunk.SIZE || (height & 15) != 0
                || height > MAX_SECTIONS * SubChunk.SIZE || minY > Integer.MAX_VALUE - height) {
            throw new ChunkStorageException("Invalid chunk world bounds");
        }
        int airKey = input.readInt();
        int stateCount = input.readInt();
        if (stateCount < 0 || stateCount > MAX_STATES || stateCount > input.available() / 4) {
            throw new ChunkStorageException("Invalid chunk block state table");
        }
        IntUnaryOperator blockValue = NativeChunkPayload::nonNegative;
        if (stateCount != 0) {
            if (registry == null) throw new ChunkStorageException("This chunk requires a block state registry");
            int[] states = new int[stateCount];
            for (int index = 0; index < states.length; index++) states[index] = readState(input, registry);
            blockValue = index -> lookup(states, index);
        }
        int air = blockValue.applyAsInt(airKey);
        int sectionCount = height / SubChunk.SIZE;
        int[][][] blocks = new int[sectionCount][][];
        int[][] biomes = new int[sectionCount][];
        for (int section = 0; section < sectionCount; section++) {
            int layerCount = input.readUnsignedByte();
            if (layerCount < 1 || layerCount > MAX_LAYERS) throw new ChunkStorageException("Invalid block layer count");
            blocks[section] = new int[layerCount][];
            for (int layer = 0; layer < layerCount; layer++) blocks[section][layer] = readCells(input, blockValue);
            biomes[section] = readCells(input, NativeChunkPayload::nonNegative);
        }
        if (input.available() != 0) throw new ChunkStorageException("Trailing data in chunk payload");
        return new ChunkSnapshot(x, z, minY, height, air, blocks, biomes);
    }

    private static int[] readCells(DataInputStream input, IntUnaryOperator resolvedValue) throws IOException {
        int mode = input.readUnsignedByte();
        int[] values = new int[CELLS];
        if (mode == UNIFORM) {
            Arrays.fill(values, resolvedValue.applyAsInt(input.readInt()));
            return values;
        }
        if (mode != RUNS && mode != INDEXED) throw new ChunkStorageException("Unknown chunk storage mode " + mode);
        int paletteSize = input.readUnsignedShort();
        if (paletteSize < 2 || paletteSize > CELLS) throw new ChunkStorageException("Invalid chunk palette size");
        int[] palette = new int[paletteSize];
        for (int index = 0; index < paletteSize; index++) palette[index] = resolvedValue.applyAsInt(input.readInt());

        if (mode == RUNS) {
            int cell = 0;
            while (cell < CELLS) {
                int length = input.readUnsignedShort();
                if (length == 0 || length > CELLS - cell) throw new ChunkStorageException("Invalid chunk run length");
                int value = lookup(palette, input.readUnsignedShort());
                Arrays.fill(values, cell, cell + length, value);
                cell += length;
            }
        } else {
            boolean narrow = paletteSize <= 256;
            int size = CELLS * (narrow ? 1 : 2);
            byte[] packed = input.readNBytes(size);
            if (packed.length != size) throw new EOFException("Truncated chunk indices");
            for (int cell = 0, offset = 0; cell < CELLS; cell++) {
                int index = Byte.toUnsignedInt(packed[offset++]);
                if (!narrow) index = (index << 8) | Byte.toUnsignedInt(packed[offset++]);
                values[cell] = lookup(palette, index);
            }
        }
        return values;
    }

    private static void writeState(DataOutputStream output, BlockState state) throws IOException {
        output.writeUTF(state.identifier());
        var properties = state.properties();
        if (properties.size() > 65535) throw new ChunkStorageException("Too many block state properties");
        output.writeShort(properties.size());
        for (var property : properties.entrySet()) {
            output.writeUTF(property.getKey());
            switch (property.getValue()) {
                case Boolean value -> { output.writeByte(0); output.writeBoolean(value); }
                case Integer value -> { output.writeByte(1); output.writeInt(value); }
                case String value -> { output.writeByte(2); output.writeUTF(value); }
                default -> throw new ChunkStorageException("Unsupported property type for " + property.getKey());
            }
        }
    }

    private static int readState(DataInputStream input, BlockStateRegistry registry) throws IOException {
        String identifier = input.readUTF();
        int count = input.readUnsignedShort();
        Map<String, Object> properties = new HashMap<>();
        for (int index = 0; index < count; index++) {
            String name = input.readUTF();
            Object value = switch (input.readUnsignedByte()) {
                case 0 -> input.readBoolean();
                case 1 -> input.readInt();
                case 2 -> input.readUTF();
                default -> throw new ChunkStorageException("Unknown block state property type");
            };
            if (properties.putIfAbsent(name, value) != null) throw new ChunkStorageException("Duplicate block state property");
        }
        try {
            return registry.stateId(registry.requireState(identifier, properties));
        } catch (IllegalArgumentException exception) {
            throw new ChunkStorageException("Saved block state is missing from the registry: " + identifier + properties, exception);
        }
    }

    private static int lookup(int[] values, int index) {
        if (index < 0 || index >= values.length) throw new ChunkStorageException("Invalid chunk palette index " + index);
        return values[index];
    }

    private static int nonNegative(int value) {
        if (value < 0) throw new ChunkStorageException("Invalid negative chunk value");
        return value;
    }
}
