package com.jaiden.steorra.api.nbt;
public record IntTag(int value) implements NbtTag { @Override public NbtType type() { return NbtType.INT; } }
