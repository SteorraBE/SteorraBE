package com.jaiden.steorra.core.world.generator;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;

final class Climate {
    private Climate() {}

    static int biome(int altitude, double continent, double channel, double heat, double rain,
                     double region, double hills) {
        if (altitude < 0) {
            if (continent > 0 && channel < .12) return heat < -.38 ? FROZEN_RIVER : RIVER;
            boolean deep = altitude < -15;
            if (heat < -.46) return deep ? DEEP_FROZEN_OCEAN : FROZEN_OCEAN;
            if (heat < -.16) return deep ? DEEP_COLD_OCEAN : COLD_OCEAN;
            if (heat > .46 && !deep) return WARM_OCEAN;
            if (heat > .16) return deep ? DEEP_LUKEWARM_OCEAN : LUKEWARM_OCEAN;
            return deep ? DEEP_OCEAN : OCEAN;
        }
        if (altitude <= 7 && heat > -.08 && rain > .28) {
            return heat > .32 ? MANGROVE_SWAMP : SWAMPLAND;
        }
        if (altitude <= 2 && continent < .16) {
            if (heat < -.38) return COLD_BEACH;
            return hills > .36 ? STONE_BEACH : BEACH;
        }
        if (altitude >= 69) {
            if (heat > .21) return STONY_PEAKS;
            return heat < -.12 ? FROZEN_PEAKS : JAGGED_PEAKS;
        }
        if (altitude >= 37) {
            if (heat < -.17 || altitude > 57 && heat < .1) return SNOWY_SLOPES;
            if (heat < .03 && rain > .08) return GROVE;
            return rain > .05 ? EXTREME_HILLS_PLUS_TREES : MOUNTAINS;
        }
        if (heat < -.38) return rain < -.06 ? ICE_PLAINS : COLD_TAIGA;
        if (heat < -.16) return region > .33 ? MEGA_TAIGA : TAIGA;
        if (heat > .26) {
            if (rain < -.19) {
                if (region < .19) return DESERT;
                return altitude >= 16 && rain > -.42 ? MESA_PLATEAU_STONE : MESA;
            }
            if (rain < .13) return altitude >= 19 ? SAVANNA_PLATEAU : SAVANNA;
            if (rain < .28) return JUNGLE_EDGE;
            return region > .38 ? BAMBOO_JUNGLE : JUNGLE;
        }
        if (altitude >= 20) return region > .32 && rain > 0 ? CHERRY_GROVE : MEADOW;
        if (rain < .02) return PLAINS;
        if (region < -.42) return FLOWER_FOREST;
        if (rain > .46) return ROOFED_FOREST;
        return region > .28 ? BIRCH_FOREST : FOREST;
    }

    static boolean snowy(int biome) {
        return switch (biome) {
            case COLD_BEACH, COLD_TAIGA, ICE_PLAINS, SNOWY_SLOPES, GROVE, FROZEN_PEAKS, JAGGED_PEAKS -> true;
            default -> false;
        };
    }

    static boolean frozen(int biome) {
        return biome == FROZEN_OCEAN || biome == DEEP_FROZEN_OCEAN || biome == FROZEN_RIVER;
    }

    static boolean badlands(int biome) {
        return biome == MESA || biome == MESA_PLATEAU_STONE;
    }
}
