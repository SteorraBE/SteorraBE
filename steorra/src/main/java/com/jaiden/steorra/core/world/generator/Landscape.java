package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.VanillaBiomeIds;

import static com.jaiden.steorra.core.world.generator.OverworldGenerator.valueNoise;

record Landscape(int height, int biome, boolean snowy, long gaps) {
    static Landscape sample(long seed, int x, int z, int sea, int minY, int maxY, OverworldGenerator.Version version) {
        if (version == OverworldGenerator.Version.CONTINENTS)
            return ContinentalTerrain.sample(seed, x, z, sea, minY, maxY);
        if (version.usesRidges())
            return RidgeTerrain.sample(seed, x, z, sea, minY, maxY);
        double u = .8 * x + .6 * z + 42 * valueNoise(seed ^ 0x9123L, x, z, 117);
        double v = .8 * z - .6 * x + 42 * valueNoise(seed ^ 0x4DE1L, x, z, 117);
        double continentalness = .22 + .68 * valueNoise(seed ^ 0xA320L, u, v, 435)
                + .24 * valueNoise(seed ^ 0xE754L, u, v, 158)
                + .08 * valueNoise(seed ^ 0xC237L, u, v, 54);
        double inland = ramp(-.035, .22, continentalness);
        double heat = .8 * valueNoise(seed ^ 0xB43EL, u, v, 280)
                + .2 * valueNoise(seed ^ 0x753AL, x, z, 67);
        double rain = .75 * valueNoise(seed ^ 0x38C1L, u, v, 205)
                + .25 * valueNoise(seed ^ 0x259DL, x, z, 59);
        double dry = ramp(.14, .45, heat) * ramp(-.14, .25, -rain);
        double roughness = valueNoise(seed ^ 0xD427L, u, v, 258);
        double mountain = ramp(.14, .83, roughness) * ramp(.07, .44, continentalness);
        double ridge = 1 - Math.abs(valueNoise(seed ^ 0x73BFL, u, v, 95)
                + .22 * valueNoise(seed ^ 0xF3D1L, x, z, 33));
        double strength = 0;
        if (version.usesDensity()) {
            double erosion = .72 * valueNoise(seed ^ 0x3827CL, u, v, 310) - .28 * roughness;
            double weirdness = .72 * valueNoise(seed ^ 0x937ABL, u, v, 192)
                    + .22 * valueNoise(seed ^ 0x3491L, u, v, 71)
                    + .06 * valueNoise(seed ^ 0xA37FL, x, z, 28);
            ridge = 1 - ramp(0, .68, Math.abs(weirdness));
            double highlands = ramp(.06, .38, continentalness) * ramp(-.21, .63, -erosion);
            mountain = highlands * (.43 + .57 * ridge);
            strength = highlands * (.65 + .35 * ridge);
        }
        double hills = valueNoise(seed ^ 0xDA2EL, u, v, 73);
        double detail = valueNoise(seed ^ 0xE057L, x, z, 23);
        double dunes = 5 * dry * (1 - Math.abs(valueNoise(seed ^ 0x69A5L, u, v * 2.5, 39)));
        double land = inland * (9 + 9 * continentalness + 7 * hills + dunes)
                + mountain * (32 + 90 * ridge * ridge + 14 * detail);
        double channel = Math.abs(valueNoise(seed ^ 0xA1D3L, u, v, 176)
                + .21 * valueNoise(seed ^ 0x109EL, x, z, 68));
        double valley = ramp(.012, .16 + mountain * .24, channel);
        double river = -5 * (1 - ramp(.008, .078, channel));
        double shelf = 35 * Math.min(0, continentalness) - 15 * ramp(.08, .44, -continentalness);
        double texture = .26 + .74 * ramp(0, .15, Math.abs(continentalness));
        double relief = shelf + land * valley + river * ramp(-.14, .02, continentalness)
                + texture * (2.6 * detail + (1 + 4 * mountain * valley) * valueNoise(seed ^ 0x58AEL, x, z, 9));
        boolean island = false;
        if (version.usesClimate() && continentalness < -.12) {
            double uplift = ramp(.55, .88, valueNoise(seed ^ 0xBD73FL, u, v, 106))
                    * ramp(.12, .29, -continentalness);
            relief += uplift * (8 + 4 * hills - relief);
            island = relief >= -.5;
        }
        int y = Math.clamp(sea + Math.round(relief), minY + OverworldGenerator.TOPSOIL_DEPTH + 2, maxY - 2);
        long gaps = 0;
        if (version.usesDensity()) {
            var shape = TerrainDensity.sample(seed, x, z, sea, minY, maxY, sea + relief,
                    strength * valley * ramp(12, 36, relief));
            y = shape.top();
            gaps = shape.gaps();
        }
        int altitude = y - sea;
        if (version.usesClimate()) {
            double region = valueNoise(seed ^ 0xDA8BFL, u, v, 144);
            int id = island ? VanillaBiomeIds.MUSHROOM_ISLAND : Climate.biome(altitude, continentalness, channel, heat, rain, region, hills);
            return new Landscape(y, id, Climate.snowy(id), gaps);
        }
        int biome;
        if (altitude < 0) biome = continentalness > 0 && channel < .12 ? VanillaBiomeIds.RIVER : VanillaBiomeIds.OCEAN;
        else if (altitude <= 2 && continentalness < .16) biome = VanillaBiomeIds.BEACH;
        else if (altitude >= 36) biome = VanillaBiomeIds.MOUNTAINS;
        else if (heat < -.28) biome = rain < -.1 ? VanillaBiomeIds.ICE_PLAINS : VanillaBiomeIds.TAIGA;
        else if (heat > .24 && rain < .04) biome = VanillaBiomeIds.DESERT;
        else biome = rain > .08 ? VanillaBiomeIds.FOREST : VanillaBiomeIds.PLAINS;
        return new Landscape(y, biome, altitude >= 71 + 23 * heat + 5 * detail, gaps);
    }

    private static double ramp(double low, double high, double value) {
        double t = Math.clamp((value - low) / (high - low), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
