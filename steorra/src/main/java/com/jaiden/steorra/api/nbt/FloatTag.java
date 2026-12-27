package com.jaiden.steorra.api.nbt;
public record FloatTag(float value) implements NbtTag { @Override public NbtType type() { return NbtType.FLOAT; } }
