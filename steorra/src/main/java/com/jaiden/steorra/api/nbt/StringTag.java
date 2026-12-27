package com.jaiden.steorra.api.nbt;
import java.util.Objects;
public record StringTag(String value) implements NbtTag {
    public StringTag { Objects.requireNonNull(value, "value"); }
    @Override public NbtType type() { return NbtType.STRING; }
}
