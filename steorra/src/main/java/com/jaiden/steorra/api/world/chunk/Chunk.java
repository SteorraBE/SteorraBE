package com.jaiden.steorra.api.world.chunk;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;

import java.util.Objects;
import java.util.function.Supplier;

public final class Chunk implements com.jaiden.steorra.core.network.bedrock.world.ChunkView {
    public static final int OVERWORLD_MIN_Y = -64;
    public static final int OVERWORLD_HEIGHT = 384;

    private final int x;
    private final int z;
    private final int minY;
    private final int height;
    private final int minSectionY;
    private final int airStateId;
    private final SubChunk[] subChunks;
    private final Object stateLock = new Object();
    private long revision;
    private boolean dirty;

    public Chunk(int x, int z, int minY, int height, int airStateId, int defaultBiomeId) {
        if ((minY & 15) != 0) throw new IllegalArgumentException("minY must be aligned to 16 blocks");
        if (height <= 0 || (height & 15) != 0) throw new IllegalArgumentException("height must be a positive multiple of 16");
        this.x = x;
        this.z = z;
        this.minY = minY;
        this.height = height;
        this.minSectionY = Math.floorDiv(minY, SubChunk.SIZE);
        this.airStateId = airStateId;
        this.subChunks = new SubChunk[height / SubChunk.SIZE];
        for (int index = 0; index < subChunks.length; index++) {
            subChunks[index] = new SubChunk(airStateId, defaultBiomeId);
        }
    }

    public static Chunk overworld(int x, int z, int airStateId, int defaultBiomeId) {
        return new Chunk(x, z, OVERWORLD_MIN_Y, OVERWORLD_HEIGHT, airStateId, defaultBiomeId);
    }

    public int x() { return x; }
    public int z() { return z; }
    public int minY() { return minY; }
    public int maxY() { return minY + height - 1; }
    public int height() { return height; }
    public int minSectionY() { return minSectionY; }
    public int sectionCount() { return subChunks.length; }
    public int airStateId() { return airStateId; }
    public long revision() {
        synchronized (stateLock) {
            return revision;
        }
    }

    public <T> T readConsistently(Supplier<T> reader) {
        synchronized (stateLock) {
            return reader.get();
        }
    }

    public boolean dirty() {
        synchronized (stateLock) {
            if (dirty) return true;
            for (SubChunk subChunk : subChunks) {
                if (subChunk.dirty()) return true;
            }
            return false;
        }
    }

    public SubChunk subChunkByIndex(int index) {
        if (index < 0 || index >= subChunks.length) throw new IndexOutOfBoundsException("subchunk index " + index);
        return subChunks[index];
    }

    public boolean isSectionEmpty(int index) {
        synchronized (stateLock) {
            return subChunkByIndex(index).isEmpty();
        }
    }

    public SubChunk subChunk(int sectionY) {
        int index = sectionY - minSectionY;
        if (index < 0 || index >= subChunks.length) throw new IndexOutOfBoundsException("subchunk Y " + sectionY);
        return subChunks[index];
    }

    public int blockStateId(int localX, int y, int localZ) {
        synchronized (stateLock) {
            int sectionIndex = sectionIndexForBlockY(y);
            return subChunks[sectionIndex].blockStateId(localX, Math.floorMod(y, 16), localZ);
        }
    }

    public BlockState blockState(int localX, int y, int localZ, BlockStateRegistry registry) {
        synchronized (stateLock) {
            return Objects.requireNonNull(registry, "registry").state(blockStateId(localX, y, localZ));
        }
    }

    public void setBlockStateId(int localX, int y, int localZ, int stateId) {
        replaceBlockStateId(localX, y, localZ, null, stateId);
    }

    public BlockStateUpdate replaceBlockStateId(int localX, int y, int localZ, Integer expectedStateId, int stateId) {
        synchronized (stateLock) {
            int sectionIndex = sectionIndexForBlockY(y);
            SubChunk subChunk = subChunks[sectionIndex];
            int localY = Math.floorMod(y, 16);
            int previousId = subChunk.blockStateId(localX, localY, localZ);
            if (previousId == stateId || (expectedStateId != null && previousId != expectedStateId)) return null;
            subChunk.setBlockStateId(localX, localY, localZ, stateId);
            markDirty();
            return new BlockStateUpdate(previousId, revision);
        }
    }

    public record BlockStateUpdate(int previousStateId, long revision) {}

    public boolean replaceVerticalPair(int x, int y, int z, int expectedLower, int expectedUpper,
                                       int lower, int upper) {
        synchronized (stateLock) {
            if (blockStateId(x, y, z) != expectedLower || blockStateId(x, y + 1, z) != expectedUpper) return false;
            setBlockStateId(x, y, z, lower);
            setBlockStateId(x, y + 1, z, upper);
            return true;
        }
    }

    public void setBlockState(int localX, int y, int localZ, BlockState state, BlockStateRegistry registry) {
        synchronized (stateLock) {
            Objects.requireNonNull(registry, "registry");
            setBlockStateId(localX, y, localZ, registry.stateId(Objects.requireNonNull(state, "state")));
        }
    }

    public void fillBlockStateId(int fromY, int toY, int stateId) {
        synchronized (stateLock) {
            if (fromY > toY) return;
            if (fromY < minY || toY > maxY()) {
                throw new IndexOutOfBoundsException("fill Y range [" + fromY + ',' + toY + "] outside [" + minY + ',' + maxY() + "]");
            }

            int y = fromY;
            while (y <= toY) {
                int sectionIndex = sectionIndexForBlockY(y);
                int localY = Math.floorMod(y, SubChunk.SIZE);
                int remainingInSection = SubChunk.SIZE - localY;
                int run = Math.min(remainingInSection, toY - y + 1);
                SubChunk subChunk = subChunks[sectionIndex];

                if (localY == 0 && run == SubChunk.SIZE) {
                    subChunk.fillBlockStateId(stateId);
                } else {
                    int endLocalY = localY + run;
                    for (int x = 0; x < SubChunk.SIZE; x++) {
                        for (int z = 0; z < SubChunk.SIZE; z++) {
                            for (int sliceY = localY; sliceY < endLocalY; sliceY++) {
                                subChunk.setBlockStateId(x, sliceY, z, stateId);
                            }
                        }
                    }
                }
                y += run;
            }
            markDirty();
        }
    }

    public void markClean() {
        synchronized (stateLock) {
            markCleanInternal();
        }
    }

    public boolean markClean(long expectedRevision) {
        synchronized (stateLock) {
            if (revision != expectedRevision) return false;
            markCleanInternal();
            return true;
        }
    }

    public int serializedSubChunkCount() {
        synchronized (stateLock) {
            for (int index = subChunks.length - 1; index >= 0; index--) {
                if (!subChunks[index].isEmpty()) return index + 1;
            }
            return 0;
        }
    }

    ChunkSnapshot captureSnapshot() {
        synchronized (stateLock) {
            int[][][] blockLayers = new int[subChunks.length][][];
            int[][] biomes = new int[subChunks.length][SubChunk.BLOCK_COUNT];
            for (int sectionIndex = 0; sectionIndex < subChunks.length; sectionIndex++) {
                SubChunk section = subChunks[sectionIndex];
                blockLayers[sectionIndex] = new int[section.blockLayerCount()][SubChunk.BLOCK_COUNT];
                for (int layer = 0; layer < section.blockLayerCount(); layer++) {
                    section.blockLayer(layer).copyValues(blockLayers[sectionIndex][layer]);
                }
                section.biomes().copyValues(biomes[sectionIndex]);
            }
            return new ChunkSnapshot(blockLayers, biomes, x, z, minY, height, airStateId);
        }
    }

    private void markDirty() {
        revision++;
        dirty = true;
    }

    private void markCleanInternal() {
        dirty = false;
        for (SubChunk subChunk : subChunks) subChunk.markClean();
    }

    private int sectionIndexForBlockY(int y) {
        if (y < minY || y >= minY + height) {
            throw new IndexOutOfBoundsException("y=" + y + " outside [" + minY + ',' + (minY + height) + ")");
        }
        return Math.floorDiv(y - minY, SubChunk.SIZE);
    }
}
