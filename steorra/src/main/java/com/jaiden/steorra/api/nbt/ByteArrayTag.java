package com.jaiden.steorra.api.nbt;

import java.util.Arrays;
import java.util.Objects;

public final class ByteArrayTag implements NbtTag {
    private final byte[] value;
    public ByteArrayTag(byte[] value) { this.value = Objects.requireNonNull(value, "value").clone(); }
    public byte[] value() { return value.clone(); }
    @Override public NbtType type() { return NbtType.BYTE_ARRAY; }
    @Override public boolean equals(Object other) { return other instanceof ByteArrayTag tag && Arrays.equals(value, tag.value); }
    @Override public int hashCode() { return Arrays.hashCode(value); }
    @Override public String toString() { return "ByteArrayTag[length=" + value.length + "]"; }
}
