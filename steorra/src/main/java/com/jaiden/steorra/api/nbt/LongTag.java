package com.jaiden.steorra.api.nbt;
public record LongTag(long value) implements NbtTag { @Override public NbtType type() { return NbtType.LONG; } }
