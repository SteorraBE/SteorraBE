package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;

final class ClimateBlocks {
    private final int ice, packedIce, mud, podzol, mycelium, redSand, stone, gravel, snow, grass, dirt, sand, sandstone, clay;
    private final int[] terracotta;

    ClimateBlocks(BlockStateRegistry registry) {
        ice = id(registry, "ice");
        packedIce = id(registry, "packed_ice");
        mud = id(registry, "mud");
        podzol = id(registry, "podzol");
        mycelium = id(registry, "mycelium");
        redSand = id(registry, "red_sand");
        stone = id(registry, "stone");
        gravel = id(registry, "gravel");
        snow = id(registry, "snow");
        grass = id(registry, "grass_block");
        dirt = id(registry, "dirt");
        sand = id(registry, "sand");
        sandstone = id(registry, "sandstone");
        clay = id(registry, "clay");
        int orange = id(registry, "orange_terracotta");
        int plain = id(registry, "hardened_clay");
        terracotta = new int[]{orange, orange, plain, id(registry, "brown_terracotta"), plain, orange,
                id(registry, "yellow_terracotta"), plain};
    }

    private static int id(BlockStateRegistry registry, String name) {
        return registry.stateId(registry.type("minecraft:" + name).defaultState());
    }

    void cover(Chunk chunk, int x, int z, int y, int sea, int biome, double patch, long openings, boolean steep) {
        int top = switch (biome) {
            case STONE_BEACH, STONY_PEAKS -> patch < -.3 ? gravel : stone;
            case MOUNTAINS -> patch < -.35 ? gravel : y > sea + 43 ? stone : grass;
            case GROVE, SNOWY_SLOPES, JAGGED_PEAKS -> snow;
            case FROZEN_PEAKS -> patch > .15 ? packedIce : snow;
            case MANGROVE_SWAMP -> mud;
            case SWAMPLAND -> patch > .1 ? mud : grass;
            case MEGA_TAIGA -> patch > -.4 ? podzol : grass;
            case MUSHROOM_ISLAND -> mycelium;
            case MESA -> redSand;
            case MESA_PLATEAU_STONE -> patch < -.2 ? redSand : grass;
            case BEACH, COLD_BEACH, DESERT, WARM_OCEAN, LUKEWARM_OCEAN -> sand;
            case RIVER, FROZEN_RIVER -> patch > .4 ? clay : patch < -.22 ? gravel : sand;
            default -> y >= sea ? grass : y < sea - 8 || patch < -.22 ? gravel : sand;
        };
        if (steep && !Climate.badlands(biome)) {
            top = biome == DESERT ? sandstone : patch < -.52 ? gravel : stone;
        }
        int soil = top == sandstone ? sandstone : top == stone || top == packedIce || top == snow ? stone
                : top == sand || top == gravel ? top : dirt;
        chunk.setBlockStateId(x, y, z, top);
        for (int depth = 1; depth < OverworldGenerator.TOPSOIL_DEPTH; depth++) {
            if ((openings & (1L << depth)) != 0) continue;
            int block = soil;
            if (Climate.badlands(biome)) block = terracotta[Math.floorMod(y - depth, terracotta.length)];
            else if (soil == sand && depth >= 2 && y >= sea) block = sandstone;
            chunk.setBlockStateId(x, y - depth, z, block);
        }
        if (Climate.frozen(biome)) chunk.setBlockStateId(x, sea, z, ice);
    }
}
