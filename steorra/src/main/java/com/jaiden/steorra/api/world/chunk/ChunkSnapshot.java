package com.jaiden.steorra.api.world.chunk;

import java.util.Objects;

public final class ChunkSnapshot {
    private final int x;
    private final int z;
    private final int minY;
    private final int height;
    private final int airStateId;
    private final int[][][] blockLayers;
    private final int[][] biomes;

    public ChunkSnapshot(int x,
                         int z,
                         int minY,
                         int height,
                         int airStateId,
                         int[][][] blockLayers,
                         int[][] biomes) {
        this(copyBlockLayers(blockLayers, height), copySections(biomes, height), x, z, minY, height, airStateId);
    }

    ChunkSnapshot(int[][][] blockLayers, int[][] biomes, int x, int z, int minY, int height, int airStateId) {
        this.x = x;
        this.z = z;
        this.minY = minY;
        this.height = height;
        this.airStateId = airStateId;
        this.blockLayers = blockLayers;
        this.biomes = biomes;
    }

    public static ChunkSnapshot capture(Chunk chunk) {
        return Objects.requireNonNull(chunk, "chunk").captureSnapshot();
    }

    public Chunk restore() {
        int defaultBiomeId = biomes[0][0];
        Chunk chunk = new Chunk(x, z, minY, height, airStateId, defaultBiomeId);
        for (int sectionIndex = 0; sectionIndex < blockLayers.length; sectionIndex++) {
            int[] primary = blockLayers[sectionIndex][0];
            int[] biomeValues = biomes[sectionIndex];
            SubChunk restoredSection = chunk.subChunkByIndex(sectionIndex);
            boolean uniformBlocks = uniform(primary);
            boolean uniformBiomes = uniform(biomeValues);
            if (uniformBlocks) restoredSection.fillBlockStateId(primary[0]);
            if (uniformBiomes) restoredSection.biomes().fill(biomeValues[0]);
            if (!uniformBlocks || !uniformBiomes) {
                for (int index = 0; index < SubChunk.BLOCK_COUNT; index++) {
                    int localX = index >>> 8;
                    int localZ = (index >>> 4) & 15;
                    int localY = index & 15;
                    if (!uniformBlocks && primary[index] != airStateId) {
                        restoredSection.setBlockStateId(localX, localY, localZ, primary[index]);
                    }
                    if (!uniformBiomes && biomeValues[index] != defaultBiomeId) {
                        restoredSection.setBiomeId(localX, localY, localZ, biomeValues[index]);
                    }
                }
            }
            for (int layer = 1; layer < blockLayers[sectionIndex].length; layer++) {
                int defaultStateId = blockLayers[sectionIndex][layer][0];
                int restoredLayer = restoredSection.addBlockLayer(defaultStateId);
                for (int index = 0; index < SubChunk.BLOCK_COUNT; index++) {
                    int stateId = blockLayers[sectionIndex][layer][index];
                    if (stateId != defaultStateId) restoredSection.blockLayer(restoredLayer).set(index, stateId);
                }
            }
        }
        chunk.markClean();
        return chunk;
    }

    public int x() { return x; }
    public int z() { return z; }
    public int minY() { return minY; }
    public int height() { return height; }
    public int airStateId() { return airStateId; }
    public int sectionCount() { return blockLayers.length; }
    public int layerCount(int sectionIndex) { return blockLayers[sectionIndex].length; }
    public int blockStateId(int sectionIndex, int layer, int index) {
        return blockLayers[sectionIndex][layer][index];
    }
    public int biomeId(int sectionIndex, int index) { return biomes[sectionIndex][index]; }

    private static boolean uniform(int[] values) {
        for (int value : values) if (value != values[0]) return false;
        return true;
    }

    private static int[][] copySections(int[][] source, int height) {
        Objects.requireNonNull(source, "source");
        int expectedSections = height / SubChunk.SIZE;
        if (source.length != expectedSections) {
            throw new IllegalArgumentException("Expected " + expectedSections + " sections, got " + source.length);
        }
        int[][] copy = new int[source.length][];
        for (int index = 0; index < source.length; index++) {
            if (source[index] == null || source[index].length != SubChunk.BLOCK_COUNT) {
                throw new IllegalArgumentException("Invalid section data at index " + index);
            }
            copy[index] = source[index].clone();
        }
        return copy;
    }

    private static int[][][] copyBlockLayers(int[][][] source, int height) {
        Objects.requireNonNull(source, "source");
        int expectedSections = height / SubChunk.SIZE;
        if (source.length != expectedSections) {
            throw new IllegalArgumentException("Expected " + expectedSections + " sections, got " + source.length);
        }
        int[][][] copy = new int[source.length][][];
        for (int section = 0; section < source.length; section++) {
            if (source[section] == null || source[section].length == 0 || source[section].length > 8) {
                throw new IllegalArgumentException("Invalid block layers at section " + section);
            }
            copy[section] = new int[source[section].length][];
            for (int layer = 0; layer < source[section].length; layer++) {
                if (source[section][layer] == null || source[section][layer].length != SubChunk.BLOCK_COUNT) {
                    throw new IllegalArgumentException("Invalid block layer " + layer + " at section " + section);
                }
                copy[section][layer] = source[section][layer].clone();
            }
        }
        return copy;
    }
}
