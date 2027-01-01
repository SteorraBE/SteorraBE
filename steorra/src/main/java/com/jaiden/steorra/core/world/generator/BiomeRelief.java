package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.chunk.Chunk;

import static com.jaiden.steorra.core.world.generator.OverworldGenerator.coordinateSeed;
import static com.jaiden.steorra.core.world.generator.OverworldGenerator.valueNoise;

/** Exposed mesa strata and submerged ice shelves are sampled in world space. */
final class BiomeRelief {
    private final BlockStateRegistry blocks;
    private final long seed;
    private final int sea;
    private int[] bands;
    private int stone, packed, blue, snow;

    BiomeRelief(BlockStateRegistry blocks, long seed, int sea) {
        this.blocks = blocks;
        this.seed = seed;
        this.sea = sea;
    }

    private int id(String material) {
        return blocks.stateId(blocks.type("minecraft:" + material).defaultState());
    }

    void place(Chunk chunk, int[][] heights, int[][] biomes) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int biome = biomes[x][z];
            int wx = chunk.x() * 16 + x, wz = chunk.z() * 16 + z;
            if (Climate.badlands(biome)) {
                layer(chunk, x, z, wx, wz, heights[x][z]);
            } else if (biome == VanillaBiomeIds.FROZEN_OCEAN || biome == VanillaBiomeIds.DEEP_FROZEN_OCEAN) {
                iceberg(chunk, x, z, wx, wz, heights[x][z]);
            }
        }
    }

    private void layer(Chunk chunk, int x, int z, int wx, int wz, int height) {
        if (bands == null) {
            stone = id("stone");
            int orange = id("orange_terracotta"), plain = id("hardened_clay");
            bands = new int[]{orange, plain, orange, id("red_terracotta"), plain, id("yellow_terracotta"),
                    orange, id("brown_terracotta"), plain, id("white_terracotta")};
        }
        int offset = (int) Math.round(4 * valueNoise(seed ^ 0x752EL, wx, wz, 58));
        for (int y = height - 1; y >= Math.max(chunk.minY() + 5, sea - 5); y--) {
            int state = chunk.blockStateId(x, y, z);
            if (state != stone && (height - y >= OverworldGenerator.TOPSOIL_DEPTH || state == chunk.airStateId()))
                continue;
            int band = Math.floorDiv(y + offset, 2);
            int index = Math.floorMod(coordinateSeed(seed ^ 0xBB8DL, band, 0), bands.length);
            chunk.setBlockStateId(x, y, z, bands[index]);
        }
    }

    private void iceberg(Chunk chunk, int x, int z, int wx, int wz, int ground) {
        double field = valueNoise(seed ^ 0xAA35L, wx, wz, 22)
                + .22 * valueNoise(seed ^ 0xAD4L, wx, wz, 6);
        if (field < .52 || ground > sea - 4) return;
        if (packed == 0) {
            packed = id("packed_ice");
            blue = id("blue_ice");
            snow = id("snow");
        }
        int rise = 1 + (int) (24 * (field - .52));
        int bottom = Math.max(ground + 1, sea - 2 * rise);
        int top = Math.min(chunk.maxY(), sea + rise);
        for (int y = bottom; y <= top; y++) {
            int material = y == top && rise > 3 ? snow : y < sea - 4 && field > .78 ? blue : packed;
            chunk.setBlockStateId(x, y, z, material);
        }
    }
}
