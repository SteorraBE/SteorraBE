package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import java.util.SplittableRandom;

final class FrontierFeatures {
    private FrontierFeatures() {}

    static void decorate(GenerationContext context, Chunk chunk, int[][] heights, int[][] biomes, int sea, boolean addSpruce) {
        var spawn = context.settings().spawn();
        if (Math.abs(chunk.x() - (spawn.x() >> 4)) <= 1 && Math.abs(chunk.z() - (spawn.z() >> 4)) <= 1) return;
        var random = new SplittableRandom(OverworldGenerator.coordinateSeed(context.seed() ^ 0x234bcL,
                chunk.x(), chunk.z()));
        int y = heights[8][8];
        if (random.nextInt(45) == 0 && y > sea + 2 && y + 6 < chunk.maxY() && level(heights, y)) {
            ruin(context, chunk, heights, y, random);
            return;
        }
        if (!addSpruce) return;
        for (int x = 3; x <= 12; x += 5) for (int z = 3; z <= 12; z += 5) {
            if (biomes[x][z] != VanillaBiomeIds.TAIGA || !random.nextBoolean()) continue;
            int base = heights[x][z], height = random.nextInt(5, 9);
            if (base + height + 1 > chunk.maxY()) continue;
            int log = id(context, "spruce_log"), leaves = id(context, "spruce_leaves");
            for (int h = 1; h <= height; h++) {
                chunk.setBlockStateId(x, base + h, z, log);
                if (h < 3) continue;
                int width = h >= height - 1 ? 1 : 2;
                for (int i = x - width; i <= x + width; i++) for (int j = z - width; j <= z + width; j++) {
                    if (Math.abs(i - x) + Math.abs(j - z) > width + 1) continue;
                    if (chunk.blockStateId(i, base + h, j) == chunk.airStateId())
                        chunk.setBlockStateId(i, base + h, j, leaves);
                }
            }
            chunk.setBlockStateId(x, base + height + 1, z, leaves);
        }
    }

    private static boolean level(int[][] heights, int y) {
        for (int x = 5; x <= 11; x++) for (int z = 5; z <= 11; z++)
            if (Math.abs(heights[x][z] - y) > 2) return false;
        return true;
    }

    private static void ruin(GenerationContext context, Chunk chunk, int[][] heights, int y, SplittableRandom random) {
        int brick = id(context, "stone_bricks"), moss = id(context, "mossy_stone_bricks");
        for (int x = 5; x <= 11; x++) for (int z = 5; z <= 11; z++) {
            int dx = Math.abs(x - 8), dz = Math.abs(z - 8);
            int height = dx == 3 && dz == 3 ? 4 : (dx == 3 || dz == 3) && x != 8 ? random.nextInt(1, 4) : 0;
            for (int h = Math.min(heights[x][z], y); h <= y + 5; h++)
                chunk.setBlockStateId(x, h, z, h > y + height ? chunk.airStateId() :
                        random.nextInt(4) == 0 ? moss : brick);
        }
    }

    private static int id(GenerationContext context, String type) {
        var states = context.blockStates();
        return states.stateId(states.type("minecraft:" + type).defaultState());
    }
}
