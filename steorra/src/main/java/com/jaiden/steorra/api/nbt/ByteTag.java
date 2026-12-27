package com.jaiden.steorra.api.nbt;

public record ByteTag(byte value) implements NbtTag {
    public static ByteTag of(boolean value) { return new ByteTag((byte) (value ? 1 : 0)); }
    public boolean booleanValue() { return value != 0; }
    @Override public NbtType type() { return NbtType.BYTE; }
}
