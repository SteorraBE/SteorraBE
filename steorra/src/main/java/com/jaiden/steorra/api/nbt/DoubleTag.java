package com.jaiden.steorra.api.nbt;
public record DoubleTag(double value) implements NbtTag { @Override public NbtType type() { return NbtType.DOUBLE; } }
