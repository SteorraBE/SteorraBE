package com.jaiden.steorra.api.world.chunk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PaletteStorage implements com.jaiden.steorra.core.network.bedrock.world.ChunkView.Storage {
    private final int size;
    private final List<Integer> palette = new ArrayList<>();
    private final Map<Integer, Integer> paletteIndexes = new HashMap<>();
    private PackedBitArray data;
    private boolean modified;
    private int lastIndex;
    private int lastValue;

    public PaletteStorage(int size, int defaultValue) {
        if (size <= 0) throw new IllegalArgumentException("size must be positive");
        this.size = size;
        lastValue = defaultValue;
        palette.add(defaultValue);
        paletteIndexes.put(defaultValue, 0);
        data = new PackedBitArray(size, 0);
    }

    public int size() { return size; }
    public int paletteSize() { return palette.size(); }
    public int bitsPerEntry() { return data.bitsPerEntry(); }
    public List<Integer> palette() { return List.copyOf(palette); }
    public int[] words() { return data.words(); }
    boolean modified() { return modified; }
    void markClean() { modified = false; }

    void copyValues(int[] destination) {
        if (destination.length != size) throw new IllegalArgumentException("Wrong palette destination size");
        if (palette.size() == 1) {
            Arrays.fill(destination, palette.getFirst());
            return;
        }
        for (int index = 0; index < size; index++) destination[index] = palette.get(data.get(index));
    }

    public int get(int index) {
        return palette.get(data.get(index));
    }

    public int getPaletteIndex(int index) {
        return data.get(index);
    }

    public void fill(int value) {
        if (palette.size() == 1 && palette.getFirst() == value) return;
        palette.clear();
        paletteIndexes.clear();
        palette.add(value);
        lastIndex = 0;
        lastValue = value;
        paletteIndexes.put(value, 0);
        data = new PackedBitArray(size, 0);
        modified = true;
    }

    public void set(int index, int value) {
        if (value == lastValue) {
            data.set(index, lastIndex);
            modified = true;
            return;
        }
        Integer paletteIndex = paletteIndexes.get(value);
        if (paletteIndex == null) {
            if (palette.size() >= 4096) throw new IllegalStateException("Palette is full");
            paletteIndex = palette.size();
            palette.add(value);
            paletteIndexes.put(value, paletteIndex);
            int requiredBits = PackedBitArray.bitsForPaletteSize(palette.size());
            if (requiredBits != data.bitsPerEntry()) data = data.repack(requiredBits);
        }
        lastIndex = paletteIndex;
        lastValue = value;
        data.set(index, lastIndex);
        modified = true;
    }

    public void copyFrom(PaletteStorage source) {
        if (size != source.size) throw new IllegalArgumentException("Mismatched palette sizes");
        if (source == this) return;
        palette.clear();
        palette.addAll(source.palette);
        paletteIndexes.clear();
        paletteIndexes.putAll(source.paletteIndexes);
        data = source.data.copy();
        lastValue = source.lastValue;
        lastIndex = source.lastIndex;
        modified = true;
    }

    public void compact() {
        LinkedHashMap<Integer, Integer> remap = new LinkedHashMap<>();
        int[] values = new int[size];
        for (int index = 0; index < size; index++) {
            int value = get(index);
            values[index] = value;
            remap.computeIfAbsent(value, ignored -> remap.size());
        }
        int bits = PackedBitArray.bitsForPaletteSize(remap.size());
        PackedBitArray compacted = new PackedBitArray(size, bits);
        for (int index = 0; index < size; index++) compacted.set(index, remap.get(values[index]));

        palette.clear();
        paletteIndexes.clear();
        for (Map.Entry<Integer, Integer> entry : remap.entrySet()) {
            palette.add(entry.getKey());
            paletteIndexes.put(entry.getKey(), entry.getValue());
        }
        lastIndex = 0;
        lastValue = palette.getFirst();
        data = compacted;
    }
}
