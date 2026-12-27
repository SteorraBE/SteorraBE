package com.jaiden.steorra.api.nbt;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class CompoundTag implements NbtTag {
    private final Map<String, NbtTag> value;

    public CompoundTag(Map<String, ? extends NbtTag> value) {
        Objects.requireNonNull(value, "value");
        LinkedHashMap<String, NbtTag> copy = new LinkedHashMap<>();
        value.forEach((name, tag) -> copy.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(tag, "tag")));
        this.value = Collections.unmodifiableMap(copy);
    }

    public static CompoundTag empty() { return new CompoundTag(Map.of()); }
    public static Builder builder() { return new Builder(); }
    public Map<String, NbtTag> value() { return value; }
    public int size() { return value.size(); }
    public boolean contains(String name) { return value.containsKey(name); }
    public Optional<NbtTag> get(String name) { return Optional.ofNullable(value.get(name)); }

    public String getString(String name) { return require(name, StringTag.class).value(); }
    public int getInt(String name) { return require(name, IntTag.class).value(); }
    public long getLong(String name) { return require(name, LongTag.class).value(); }
    public byte getByte(String name) { return require(name, ByteTag.class).value(); }
    public boolean getBoolean(String name) { return require(name, ByteTag.class).booleanValue(); }
    public CompoundTag getCompound(String name) { return require(name, CompoundTag.class); }
    public ListTag getList(String name) { return require(name, ListTag.class); }

    private <T extends NbtTag> T require(String name, Class<T> type) {
        NbtTag tag = value.get(name);
        if (!type.isInstance(tag)) {
            throw new IllegalArgumentException("NBT field '" + name + "' is not " + type.getSimpleName());
        }
        return type.cast(tag);
    }

    @Override public NbtType type() { return NbtType.COMPOUND; }
    @Override public boolean equals(Object other) { return other instanceof CompoundTag tag && value.equals(tag.value); }
    @Override public int hashCode() { return value.hashCode(); }
    @Override public String toString() { return "CompoundTag" + value; }

    public static final class Builder {
        private final LinkedHashMap<String, NbtTag> value = new LinkedHashMap<>();
        public Builder put(String name, NbtTag tag) { value.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(tag, "tag")); return this; }
        public Builder putByte(String name, byte value) { return put(name, new ByteTag(value)); }
        public Builder putBoolean(String name, boolean value) { return put(name, ByteTag.of(value)); }
        public Builder putShort(String name, short value) { return put(name, new ShortTag(value)); }
        public Builder putInt(String name, int value) { return put(name, new IntTag(value)); }
        public Builder putLong(String name, long value) { return put(name, new LongTag(value)); }
        public Builder putFloat(String name, float value) { return put(name, new FloatTag(value)); }
        public Builder putDouble(String name, double value) { return put(name, new DoubleTag(value)); }
        public Builder putString(String name, String value) { return put(name, new StringTag(value)); }
        public Builder putByteArray(String name, byte[] value) { return put(name, new ByteArrayTag(value)); }
        public Builder putIntArray(String name, int[] value) { return put(name, new IntArrayTag(value)); }
        public Builder putLongArray(String name, long[] value) { return put(name, new LongArrayTag(value)); }
        public CompoundTag build() { return new CompoundTag(value); }
    }
}
