package com.jaiden.steorra.api.nbt;

import java.util.Arrays;
import java.util.Objects;

public final class LongArrayTag implements NbtTag {
    private final long[] value;
    public LongArrayTag(long[] value) { this.value = Objects.requireNonNull(value, "value").clone(); }
    public long[] value() { return value.clone(); }
    @Override public NbtType type() { return NbtType.LONG_ARRAY; }
    @Override public boolean equals(Object other) { return other instanceof LongArrayTag tag && Arrays.equals(value, tag.value); }
    @Override public int hashCode() { return Arrays.hashCode(value); }
    @Override public String toString() { return "LongArrayTag[length=" + value.length + "]"; }
}
