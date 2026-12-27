package com.jaiden.steorra.api.nbt;

public sealed interface NbtTag permits ByteTag, ShortTag, IntTag, LongTag, FloatTag, DoubleTag,
        ByteArrayTag, StringTag, ListTag, CompoundTag, IntArrayTag, LongArrayTag {
    NbtType type();
}
