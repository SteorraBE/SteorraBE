package com.jaiden.steorra.api.nbt;

import java.util.Objects;

public record NbtDocument(String name, NbtTag root) {
    public NbtDocument {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(root, "root");
    }
    public static NbtDocument unnamed(NbtTag root) { return new NbtDocument("", root); }
}
