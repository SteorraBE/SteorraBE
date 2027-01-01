package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import java.util.SplittableRandom;

import static com.jaiden.steorra.core.world.generator.OverworldGenerator.coordinateSeed;

final class RockLayers {
    private enum Zone { ALL, HIGHLAND, BADLANDS }

    private record Deposit(String name, int low, int high, int attempts, int length, boolean uniform, Zone zone) {}

    private static final Deposit[] DEPOSITS = {
            new Deposit("coal_ore", 0, 192, 19, 12, false, Zone.ALL),
            new Deposit("coal_ore", 136, 319, 22, 12, true, Zone.ALL),
            new Deposit("iron_ore", -24, 56, 12, 7, false, Zone.ALL),
            new Deposit("iron_ore", -64, 72, 8, 4, true, Zone.ALL),
            new Deposit("iron_ore", 80, 384, 57, 8, false, Zone.ALL),
            new Deposit("copper_ore", -16, 112, 15, 10, false, Zone.ALL),
            new Deposit("gold_ore", -64, 32, 5, 7, false, Zone.ALL),
            new Deposit("gold_ore", 32, 256, 40, 8, true, Zone.BADLANDS),
            new Deposit("lapis_ore", -32, 32, 2, 6, false, Zone.ALL),
            new Deposit("lapis_ore", -64, 64, 3, 5, true, Zone.ALL),
            new Deposit("redstone_ore", -64, 15, 4, 8, true, Zone.ALL),
            new Deposit("redstone_ore", -96, -32, 8, 8, false, Zone.ALL),
            new Deposit("emerald_ore", -16, 480, 64, 2, false, Zone.HIGHLAND),
            new Deposit("diamond_ore", -144, 16, 10, 5, false, Zone.ALL),
            new Deposit("tuff", -64, 0, 3, 24, true, Zone.ALL),
            new Deposit("granite", 0, 96, 3, 30, true, Zone.ALL),
            new Deposit("andesite", 0, 96, 3, 30, true, Zone.ALL),
            new Deposit("diorite", 0, 96, 3, 30, true, Zone.ALL)
    };

    private final long seed;
    private final BlockStateRegistry registry;
    private final Chunk chunk;
    private final int stone, deep, startX, startZ;

    RockLayers(GenerationContext context, Chunk chunk, int stone, int deep) {
        seed = context.seed();
        registry = context.blockStates();
        this.chunk = chunk;
        this.stone = stone;
        this.deep = deep;
        startX = chunk.x() * 16;
        startZ = chunk.z() * 16;
    }

    private int id(String name) { return registry.stateId(registry.type("minecraft:" + name).defaultState()); }

    void generate(int[][] heights, int[][] biomes) {
        int bedrock = id("bedrock");
        int top = chunk.minY();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            top = Math.max(top, heights[x][z]);
            var random = new SplittableRandom(coordinateSeed(seed ^ 0xD653L, startX + x, startZ + z));
            for (int i = 1; i < 5; i++) {
                if (random.nextInt(5) >= i) chunk.setBlockStateId(x, chunk.minY() + i, z, bedrock);
            }
            for (int y = Math.max(0, chunk.minY() + 5); y < 8 && y <= chunk.maxY(); y++) {
                if (random.nextInt(8) >= y && chunk.blockStateId(x, y, z) == stone)
                    chunk.setBlockStateId(x, y, z, deep);
            }
        }
        for (int i = 0; i < DEPOSITS.length; i++) {
            Deposit d = DEPOSITS[i];
            if (d.low > top + 6 || d.high < chunk.minY() - 6) continue;
            int normal = id(d.name);
            int lower = d.name.endsWith("_ore") ? id("deepslate_" + d.name) : normal;
            // Replay source cells in stable order. Veins extend less than one chunk beyond their origin.
            for (int cx = chunk.x() - 1; cx <= chunk.x() + 1; cx++)
                for (int cz = chunk.z() - 1; cz <= chunk.z() + 1; cz++)
                    scatter(coordinateSeed(seed + 0xD73AB5L * (i + 1), cx, cz), cx, cz, d, normal, lower, top, biomes);
        }
    }

    private void scatter(long salt, int cx, int cz, Deposit d, int normal, int lower, int top, int[][] biomes) {
        var random = new SplittableRandom(salt);
        for (int n = 0; n < d.attempts; n++) {
            int x = cx * 16 + random.nextInt(16) - startX;
            int z = cz * 16 + random.nextInt(16) - startZ;
            int y = random.nextInt(d.low, d.high + 1);
            if (!d.uniform) y = Math.floorDiv(y + random.nextInt(d.low, d.high + 1), 2);
            long vein = random.nextLong();
            if (x < -9 || x > 24 || z < -9 || z > 24 || y < chunk.minY() - 6 || y > top + 6) continue;
            var path = new SplittableRandom(vein);
            int steps = path.nextInt(Math.max(1, d.length / 2), d.length + 1);
            int dx = 0, dy = 0, dz = 0;
            for (int step = 0; step < steps; step++) {
                int bx = x + dx, by = y + dy, bz = z + dz;
                if (bx >= 0 && bx < 16 && bz >= 0 && bz < 16 && by >= Math.max(chunk.minY(), d.low)
                        && by <= Math.min(chunk.maxY(), d.high) && allowed(d.zone, biomes[bx][bz])) {
                    int state = chunk.blockStateId(bx, by, bz);
                    if (state == stone || state == deep)
                        chunk.setBlockStateId(bx, by, bz, state == deep ? lower : normal);
                }
                int delta = path.nextBoolean() ? 1 : -1;
                switch (path.nextInt(3)) {
                    case 0 -> dx = Math.clamp(dx + delta, -9, 9);
                    case 1 -> dy = Math.clamp(dy + delta, -6, 6);
                    default -> dz = Math.clamp(dz + delta, -9, 9);
                }
            }
        }
    }

    private static boolean allowed(Zone zone, int biome) {
        if (zone == Zone.ALL) return true;
        if (zone == Zone.BADLANDS) return Climate.badlands(biome);
        return switch (biome) {
            case VanillaBiomeIds.MOUNTAINS, VanillaBiomeIds.STONY_PEAKS, VanillaBiomeIds.JAGGED_PEAKS,
                    VanillaBiomeIds.FROZEN_PEAKS, VanillaBiomeIds.GROVE, VanillaBiomeIds.MEADOW,
                    VanillaBiomeIds.SNOWY_SLOPES, VanillaBiomeIds.EXTREME_HILLS_PLUS_TREES -> true;
            default -> false;
        };
    }
}
