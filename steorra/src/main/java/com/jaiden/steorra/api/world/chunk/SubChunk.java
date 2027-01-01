package com.jaiden.steorra.api.world.chunk;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class SubChunk implements com.jaiden.steorra.core.network.bedrock.world.ChunkView.Section {
    public static final int SIZE = 16;
    public static final int BLOCK_COUNT = SIZE * SIZE * SIZE;

    private final int airStateId;
    private final List<PaletteStorage> blockLayers = new ArrayList<>();
    private final PaletteStorage biomes;
    private int nonAirBlockCount;
    private long revision;
    private boolean dirty;

    public SubChunk(int airStateId, int defaultBiomeId) {
        this.airStateId = airStateId;
        this.blockLayers.add(new PaletteStorage(BLOCK_COUNT, airStateId));
        this.biomes = new PaletteStorage(BLOCK_COUNT, defaultBiomeId);
    }

    public int blockStateId(int x, int y, int z) {
        return blockLayers.getFirst().get(index(x, y, z));
    }

    public BlockState blockState(int x, int y, int z, BlockStateRegistry registry) {
        return Objects.requireNonNull(registry, "registry").state(blockStateId(x, y, z));
    }

    public void setBlockStateId(int x, int y, int z, int stateId) {
        int index = index(x, y, z);
        PaletteStorage layer = blockLayers.getFirst();
        int old = layer.get(index);
        if (old == stateId) return;
        if (old == airStateId) nonAirBlockCount++;
        else if (stateId == airStateId) nonAirBlockCount--;
        layer.set(index, stateId);
        markDirty();
    }

    public void setBlockState(int x, int y, int z, BlockState state, BlockStateRegistry registry) {
        Objects.requireNonNull(registry, "registry");
        setBlockStateId(x, y, z, registry.stateId(Objects.requireNonNull(state, "state")));
    }

    public void fillBlockStateId(int stateId) {
        PaletteStorage layer = blockLayers.getFirst();
        if (layer.paletteSize() == 1 && layer.get(0) == stateId) return;
        layer.fill(stateId);
        nonAirBlockCount = stateId == airStateId ? 0 : BLOCK_COUNT;
        markDirty();
    }

    public int biomeId(int x, int y, int z) {
        return biomes.get(index(x, y, z));
    }

    public void setBiomeId(int x, int y, int z, int biomeId) {
        int index = index(x, y, z);
        if (biomes.get(index) == biomeId) return;
        biomes.set(index, biomeId);
        markDirty();
    }

    public PaletteStorage blockLayer(int layer) {
        if (layer < 0 || layer >= blockLayers.size()) throw new IndexOutOfBoundsException("block layer " + layer);
        return blockLayers.get(layer);
    }

    public int blockLayerCount() { return blockLayers.size(); }
    public List<PaletteStorage> blockLayers() { return List.copyOf(blockLayers); }
    public PaletteStorage biomes() { return biomes; }
    public boolean isEmpty() { return nonAirBlockCount == 0; }
    public int nonAirBlockCount() { return nonAirBlockCount; }
    public long revision() { return revision; }
    public boolean dirty() {
        if (dirty || biomes.modified()) return true;
        for (PaletteStorage layer : blockLayers) {
            if (layer.modified()) return true;
        }
        return false;
    }

    public void markClean() {
        dirty = false;
        biomes.markClean();
        for (PaletteStorage layer : blockLayers) layer.markClean();
    }

    public int addBlockLayer(int defaultStateId) {
        blockLayers.add(new PaletteStorage(BLOCK_COUNT, defaultStateId));
        markDirty();
        return blockLayers.size() - 1;
    }

    public static int index(int x, int y, int z) {
        checkCoordinate(x, "x");
        checkCoordinate(y, "y");
        checkCoordinate(z, "z");
        return (x << 8) | (z << 4) | y;
    }

    private void markDirty() {
        revision++;
        dirty = true;
    }

    private static void checkCoordinate(int value, String axis) {
        if (value < 0 || value >= SIZE) throw new IndexOutOfBoundsException(axis + "=" + value + " outside [0,16)");
    }
}
