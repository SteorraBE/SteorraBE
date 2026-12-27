package com.jaiden.steorra.api.nbt;

import java.util.Arrays;
import java.util.Objects;

public final class IntArrayTag implements NbtTag {
    private final int[] value;
    public IntArrayTag(int[] value) { this.value = Objects.requireNonNull(value, "value").clone(); }
    public int[] value() { return value.clone(); }
    @Override public NbtType type() { return NbtType.INT_ARRAY; }
    @Override public boolean equals(Object other) { return other instanceof IntArrayTag tag && Arrays.equals(value, tag.value); }
    @Override public int hashCode() { return Arrays.hashCode(value); }
    @Override public String toString() { return "IntArrayTag[length=" + value.length + "]"; }
}
