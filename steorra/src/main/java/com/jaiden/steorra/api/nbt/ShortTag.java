package com.jaiden.steorra.api.nbt;
public record ShortTag(short value) implements NbtTag { @Override public NbtType type() { return NbtType.SHORT; } }
