package com.jaiden.steorra.api.world.provider;

import com.jaiden.steorra.api.world.chunk.Chunk;

import java.util.Optional;

public interface WorldProvider extends AutoCloseable {
    Optional<Chunk> loadChunk(int chunkX, int chunkZ);

    void saveChunk(Chunk chunk);

    boolean hasChunk(int chunkX, int chunkZ);

    default void flush() {}

    @Override
    default void close() {}
}
