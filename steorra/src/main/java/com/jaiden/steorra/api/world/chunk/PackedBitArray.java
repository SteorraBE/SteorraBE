package com.jaiden.steorra.api.world.chunk;

import java.util.Arrays;

public final class PackedBitArray {
    private static final int[] SUPPORTED_BITS = {0, 1, 2, 3, 4, 5, 6, 8, 16};

    private final int size;
    private final int bitsPerEntry;
    private final int entriesPerWord;
    private final int mask;
    private final int[] words;

    public PackedBitArray(int size, int bitsPerEntry) {
        if (size <= 0) throw new IllegalArgumentException("size must be positive");
        if (!isSupportedBits(bitsPerEntry)) {
            throw new IllegalArgumentException("Unsupported Bedrock palette width " + bitsPerEntry);
        }
        this.size = size;
        this.bitsPerEntry = bitsPerEntry;
        if (bitsPerEntry == 0) {
            this.entriesPerWord = 0;
            this.mask = 0;
            this.words = new int[0];
        } else {
            this.entriesPerWord = Integer.SIZE / bitsPerEntry;
            this.mask = (1 << bitsPerEntry) - 1;
            this.words = new int[(size + entriesPerWord - 1) / entriesPerWord];
        }
    }

    private PackedBitArray(int size, int bitsPerEntry, int[] words) {
        this(size, bitsPerEntry);
        if (this.words.length != words.length) {
            throw new IllegalArgumentException("Invalid word count for " + bitsPerEntry + " bits: expected "
                    + this.words.length + ", got " + words.length);
        }
        System.arraycopy(words, 0, this.words, 0, words.length);
    }

    public static PackedBitArray fromWords(int size, int bitsPerEntry, int[] words) {
        if (words == null) throw new NullPointerException("words");
        return new PackedBitArray(size, bitsPerEntry, words);
    }

    public int size() { return size; }
    public int bitsPerEntry() { return bitsPerEntry; }
    public int wordCount() { return words.length; }

    public int get(int index) {
        checkIndex(index);
        if (bitsPerEntry == 0) return 0;
        int wordIndex = index / entriesPerWord;
        int shift = (index % entriesPerWord) * bitsPerEntry;
        return (words[wordIndex] >>> shift) & mask;
    }

    public void set(int index, int value) {
        checkIndex(index);
        if (bitsPerEntry == 0) {
            if (value != 0) throw new IllegalArgumentException("Singleton packed array can only store palette index 0");
            return;
        }
        if (value < 0 || (value & ~mask) != 0) {
            throw new IllegalArgumentException("Value " + value + " does not fit in " + bitsPerEntry + " bits");
        }
        int wordIndex = index / entriesPerWord;
        int shift = (index % entriesPerWord) * bitsPerEntry;
        int shiftedMask = mask << shift;
        words[wordIndex] = (words[wordIndex] & ~shiftedMask) | (value << shift);
    }

    PackedBitArray copy() { return new PackedBitArray(size, bitsPerEntry, words); }

    public int[] words() {
        return words.clone();
    }

    public PackedBitArray repack(int newBitsPerEntry) {
        PackedBitArray result = new PackedBitArray(size, newBitsPerEntry);
        if (bitsPerEntry == 0) return result;
        if (newBitsPerEntry < bitsPerEntry) {
            for (int index = 0; index < size; index++) result.set(index, get(index));
            return result;
        }
        int index = 0;
        for (int word : words) {
            int end = Math.min(size, index + entriesPerWord);
            while (word != 0 && index < end) {
                int target = index / result.entriesPerWord;
                int shift = (index % result.entriesPerWord) * newBitsPerEntry;
                result.words[target] |= (word & mask) << shift;
                word >>>= bitsPerEntry;
                index++;
            }
            index = end;
        }
        return result;
    }

    public static int bitsForPaletteSize(int paletteSize) {
        if (paletteSize <= 0 || paletteSize > 4096) {
            throw new IllegalArgumentException("paletteSize must be between 1 and 4096");
        }
        if (paletteSize == 1) return 0;
        int required = Integer.SIZE - Integer.numberOfLeadingZeros(paletteSize - 1);
        for (int bits : SUPPORTED_BITS) {
            if (bits >= required) return bits;
        }
        throw new IllegalArgumentException("Palette size " + paletteSize + " exceeds supported Bedrock palette width");
    }

    public static boolean isSupportedBits(int bits) {
        return Arrays.binarySearch(SUPPORTED_BITS, bits) >= 0;
    }

    private void checkIndex(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index " + index + " outside [0," + size + ")");
        }
    }
}
