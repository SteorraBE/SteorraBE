package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.generator.WorldGenerator;

public final class FlatWorldGenerator implements WorldGenerator {
    private final int surfaceY;

    public FlatWorldGenerator(int surfaceY) {
        this.surfaceY = surfaceY;
    }

    public int surfaceY() {
        return surfaceY;
    }

    @Override
    public boolean saveUnmodifiedChunks() { return false; }

    @Override
    public void generate(GenerationContext context, Chunk chunk) {
        if (surfaceY < chunk.minY() + 4 || surfaceY > chunk.maxY()) {
            throw new IllegalStateException("Flat surface Y " + surfaceY + " is outside usable chunk bounds");
        }

        BlockStateRegistry registry = context.blockStates();
        int bedrock = defaultStateId(registry, "minecraft:bedrock");
        int stone = defaultStateId(registry, "minecraft:stone");
        int dirt = defaultStateId(registry, "minecraft:dirt");
        int grass = defaultStateId(registry, "minecraft:grass_block");

        chunk.fillBlockStateId(chunk.minY(), chunk.minY(), bedrock);
        chunk.fillBlockStateId(chunk.minY() + 1, surfaceY - 4, stone);
        chunk.fillBlockStateId(surfaceY - 3, surfaceY - 1, dirt);
        chunk.fillBlockStateId(surfaceY, surfaceY, grass);
    }

    private static int defaultStateId(BlockStateRegistry registry, String identifier) {
        return registry.stateId(registry.type(identifier).defaultState());
    }
}
