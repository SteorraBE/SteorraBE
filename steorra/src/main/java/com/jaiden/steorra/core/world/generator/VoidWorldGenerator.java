package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.generator.WorldGenerator;

public final class VoidWorldGenerator implements WorldGenerator {
    @Override
    public boolean saveUnmodifiedChunks() { return false; }

    @Override
    public void generate(GenerationContext context, Chunk chunk) {
    }
}
