package com.jaiden.steorra.core.world.generator;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;
import static com.jaiden.steorra.core.world.generator.RidgeTerrain.*;

/** Continuous world-space fields. Elevations and river depths are relative to sea level. */
final class ContinentalTerrain {
    private ContinentalTerrain() {}

    // Use the same four neighbours for soil, canopy roots and chunk-edge columns.
    static boolean steep(int x, int z, int y, java.util.function.IntBinaryOperator height) {
        return Math.abs(height.applyAsInt(x + 1, z) - y) >= 3
                || Math.abs(height.applyAsInt(x - 1, z) - y) >= 3
                || Math.abs(height.applyAsInt(x, z + 1) - y) >= 3
                || Math.abs(height.applyAsInt(x, z - 1) - y) >= 3;
    }

    static Landscape sample(long seed, int x, int z, int sea, int minY, int maxY) {
        // Warp broad features gently. The smaller tributaries and ridges take separate paths.
        double u = .8 * x + .6 * z + 40 * noise(seed + 1, x, z, 210) + 9 * noise(seed + 3, x, z, 63);
        double v = .8 * z - .6 * x + 40 * noise(seed + 2, x, z, 210) + 9 * noise(seed + 4, x, z, 63);
        double c = .20 + .78 * field(seed + 10, u, v, 840) + .32 * field(seed + 13, u, v, 1880);
        double heat = field(seed + 20, u, v, 530);
        double rain = field(seed + 30, u, v, 410);
        double erosion = .72 * field(seed + 40, u, v, 380) + .36 * field(seed + 43, u, v, 720);
        double hills = field(seed + 60, u, v, 139);
        double detail = noise(seed + 70, x, z, 36);
        double region = noise(seed + 80, u, v, 173);
        double inland = ramp(.01, .35, c);
        double coast = ramp(-.14, .09, c);
        double sheltered = ramp(-.18, .3, erosion);
        double uplands = ramp(.02, .48, -erosion);
        double rugged = inland * uplands;

        // Separate continental shelf, slope, and abyssal basin, with submerged banks and islands.
        double basin = ramp(.08, .52, -c);
        double bank = noise(seed + 93, u, v, 93);
        double ocean = -9 - 10 * ramp(.01, .18, -c) - 20 * basin
                + (3 + 7 * basin) * hills + 3 * bank;
        double island = ramp(.31, .67, noise(seed + 92, u, v, 142)) * ramp(.20, .39, -c);
        ocean = mix(ocean, 9 + 5 * hills, island);

        // A broad backbone carries narrower intersecting spurs, saddles and broken summits.
        double fold = Math.abs(field(seed + 50, u, v, 325));
        double spine = 1 - ramp(.02, .56, Math.abs(fold - .56));
        double spur = 1 - Math.abs(field(seed + 53, u, v, 115));
        double crest = ramp(.1, 1, spine * .72 + spur * .28);
        double crag = 1 - Math.abs(noise(seed + 57, u, v, 45));
        double roughness = rugged * (.35 + .65 * crest);
        double mountains = rugged * (20 + 46 * spine + 77 * crest * crest
                + 24 * hills + 25 * (crag - .5) + 13 * detail);
        double foothills = (1 - ramp(-.01, .42, erosion)) * inland * (7 + 15 * ramp(-.48, .60, hills));
        double plains = 5 + 7 * inland + (9 - 5 * sheltered) * hills + 3 * region;
        double plateau = ramp(.17, .54, region) * inland * (1 - sheltered);
        double land = plains + foothills + mountains + plateau * (10 + 18 * ramp(-.08, .14, hills));

        // Dry basins have wind-shaped dunes. Eroded tablelands rise in separate steps.
        double arid = ramp(.16, .37, heat) * ramp(.08, .29, -rain);
        double mesa = arid * ramp(.04, .29, region) * inland * (1 - .7 * rugged);
        double bench = hills + .13 * detail;
        double terraces = 22 * ramp(-.30, -.18, bench) + 17 * ramp(-.04, .04, bench)
                + 13 * ramp(.22, .31, bench) + 12 * ramp(.44, .52, bench);
        double dunes = 6 * (1 - Math.abs(noise(seed + 90, u, v * 2.3 + 21 * hills, 44)));
        land = mix(land + arid * dunes, 8 + terraces, mesa);
        double wet = ramp(.20, .47, rain) * ramp(-.16, .04, heat) * ramp(.05, .38, erosion);
        land = mix(land, .7 + 2.2 * hills + 1.5 * detail, wet);

        // A separate meandering channel cuts through the foothills. Floodplains widen near mouths.
        double stream = Math.abs(.78 * noise(seed + 100, u, v, 340)
                + .19 * noise(seed + 101, u, v, 143) + .06 * noise(seed + 102, u, v, 67));
        double width = .009 + .008 * sheltered + .009 * (1 - inland);
        double bottom = -5.5 + 1.6 * detail + 1.2 * bank;
        double floodplain = ramp(width, width + .039, stream);
        double valley = ramp(width + .015, .235 + .30 * rugged + .08 * mesa, stream);
        // Terraces above narrow gorges retain more of their upland relief.
        double gorge = ramp(.1, .62, rugged + mesa) * ramp(-.24, .32, bank);
        valley = mix(valley, ramp(width + .028, .19, stream), .65 * gorge);
        double riverLand = mix(bottom, 2.5 + 1.5 * hills, floodplain);
        land = mix(riverLand, land, valley);
        double headland = ramp(.09, .48, -erosion) * (1 - inland) * ramp(-.17, .38, hills);
        double shore = mix(coast, ramp(-.04, .022, c), headland);
        double elevation = mix(ocean, land + 22 * headland * valley, shore);
        double grain = noise(seed + 91, x, z, 13);
        elevation += (.22 + .36 * valley + 3 * roughness * valley) * grain
                + (.42 + .76 * valley * (1 - wet)) * detail;

        double cliffs = (1.16 * roughness + .75 * headland + .32 * mesa) * valley * ramp(6, 39, elevation);
        var shape = TerrainDensity.sample(seed, x, z, sea, minY, maxY, sea + elevation, cliffs);
        int altitude = shape.top() - sea;
        int biome = Climate.biome(altitude, c, stream, heat, rain, region, hills);
        if (altitude >= 0 && island > .5) {
            biome = MUSHROOM_ISLAND;
        } else if (altitude > 0 && mesa > .34 && altitude < 86) {
            biome = altitude > 26 && rain > -.42 ? MESA_PLATEAU_STONE : MESA;
        } else if (altitude >= 0 && altitude <= 5 && c < .13 && headland > .42) {
            biome = STONE_BEACH;
        }
        return new Landscape(shape.top(), biome, Climate.snowy(biome), shape.gaps());
    }
}
