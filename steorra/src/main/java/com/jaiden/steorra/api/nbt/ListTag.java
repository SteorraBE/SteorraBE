package com.jaiden.steorra.api.nbt;

import java.util.List;
import java.util.Objects;

public final class ListTag implements NbtTag {
    private final NbtType elementType;
    private final List<NbtTag> value;

    public ListTag(NbtType elementType, List<? extends NbtTag> value) {
        this.elementType = Objects.requireNonNull(elementType, "elementType");
        Objects.requireNonNull(value, "value");
        if (elementType == NbtType.END && !value.isEmpty()) {
            throw new IllegalArgumentException("TAG_End is only valid for an empty TAG_List");
        }
        for (NbtTag tag : value) {
            Objects.requireNonNull(tag, "list element");
            if (tag.type() != elementType) {
                throw new IllegalArgumentException("Mixed NBT list types: expected " + elementType + ", got " + tag.type());
            }
        }
        this.value = List.copyOf(value);
    }

    public static ListTag empty() { return new ListTag(NbtType.END, List.of()); }
    public static ListTag empty(NbtType elementType) { return new ListTag(elementType, List.of()); }
    public NbtType elementType() { return elementType; }
    public List<NbtTag> value() { return value; }
    public int size() { return value.size(); }
    public NbtTag get(int index) { return value.get(index); }
    @Override public NbtType type() { return NbtType.LIST; }
    @Override public boolean equals(Object other) { return other instanceof ListTag tag && elementType == tag.elementType && value.equals(tag.value); }
    @Override public int hashCode() { return 31 * elementType.hashCode() + value.hashCode(); }
    @Override public String toString() { return "ListTag[type=" + elementType + ", size=" + value.size() + "]"; }
}
