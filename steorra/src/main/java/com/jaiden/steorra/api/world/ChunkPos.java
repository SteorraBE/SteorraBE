package com.jaiden.steorra.api.world;

public record ChunkPos(int x, int z) {
    public long key() {
        return key(x, z);
    }

    public static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFF_FFFFL);
    }

    public static ChunkPos fromKey(long key) {
        return new ChunkPos((int) (key >> 32), (int) key);
    }
}
