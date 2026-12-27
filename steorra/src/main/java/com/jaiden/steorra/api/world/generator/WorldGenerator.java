package com.jaiden.steorra.api.world.generator;

import com.jaiden.steorra.api.world.chunk.Chunk;

@FunctionalInterface
public interface WorldGenerator {
    void generate(GenerationContext context, Chunk chunk);

    default boolean saveUnmodifiedChunks() { return true; }
}
