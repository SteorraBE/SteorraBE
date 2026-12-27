package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.generator.WorldGenerator;
import com.jaiden.steorra.core.gameplay.Crop;
import com.jaiden.steorra.core.gameplay.WheatFarming;

import java.util.SplittableRandom;

public final class SurvivalFlatWorldGenerator implements WorldGenerator {
    private final FlatWorldGenerator flat;

    public SurvivalFlatWorldGenerator(int surfaceY) {
        flat = new FlatWorldGenerator(surfaceY);
    }

    @Override public boolean saveUnmodifiedChunks() { return false; }

    @Override
    public void generate(GenerationContext context, Chunk chunk) {
        flat.generate(context, chunk);
        var registry = context.blockStates();
        int surface = flat.surfaceY();
        var random = new SplittableRandom(context.seed() ^ (chunk.x() * 341873128712L) ^ (chunk.z() * 132897987541L));
        int stoneTop = surface - 4;
        int depth = stoneTop - chunk.minY();
        if (depth >= 3) {
            vein(chunk, random, stoneTop, id(registry, "minecraft:coal_ore"));
            vein(chunk, random, stoneTop - depth / 3, id(registry, "minecraft:iron_ore"));
            vein(chunk, random, stoneTop - 2 * depth / 3, id(registry, "minecraft:diamond_ore"));
        }
        if (surface + 5 > chunk.maxY()) return;

        int x = random.nextInt(4, 12);
        int z = random.nextInt(4, 12);
        int logs = id(registry, "minecraft:oak_log");
        int leaves = id(registry, "minecraft:oak_leaves");
        for (int y = 1; y <= 4; y++) chunk.setBlockStateId(x, surface + y, z, logs);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx != 0 || dz != 0) chunk.setBlockStateId(x + dx, surface + 4, z + dz, leaves);
                if (Math.abs(dx) + Math.abs(dz) <= 1) {
                    chunk.setBlockStateId(x + dx, surface + 5, z + dz, leaves);
                }
            }
        }
        int farmland = id(registry, WheatFarming.FARMLAND);
        var crops = Crop.values();
        for (int plot = 1; plot <= crops.length; plot++) {
            chunk.setBlockStateId(plot, surface, 1, farmland);
            chunk.setBlockStateId(plot, surface + 1, 1, registry.stateId(crops[plot - 1].state(registry, Crop.MATURE)));
        }
    }

    private static void vein(Chunk chunk, SplittableRandom random, int y, int ore) {
        int x = random.nextInt(2, 12);
        int z = random.nextInt(2, 14);
        for (int dx = 0; dx < 4; dx++) {
            for (int dz = 0; dz < 2; dz++) chunk.setBlockStateId(x + dx, y, z + dz, ore);
        }
    }

    private static int id(BlockStateRegistry registry, String name) {
        return registry.stateId(registry.type(name).defaultState());
    }
}
