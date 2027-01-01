package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.VanillaBiomeIds;

import static com.jaiden.steorra.core.world.generator.OverworldGenerator.coordinateSeed;

/** All fields use absolute coordinates, including samples outside a structure's owning chunk. */
final class RidgeTerrain {
    private RidgeTerrain() {}

    static Landscape sample(long seed, int x, int z, int sea, int minY, int maxY) {
        double u = .8 * x + .6 * z + 55 * noise(seed + 1, x, z, 174);
        double v = .8 * z - .6 * x + 55 * noise(seed + 2, x, z, 174);
        double continent = .17 + field(seed + 10, u, v, 840);
        double heat = field(seed + 20, u, v, 530);
        double rain = field(seed + 30, u, v, 410);
        double erosion = field(seed + 40, u, v, 380);
        double fold = Math.abs(field(seed + 50, u, v, 325));
        double hills = field(seed + 60, u, v, 91);
        double detail = noise(seed + 70, x, z, 24);
        double region = noise(seed + 80, u, v, 173);

        // The middle of each fold forms a valley. Peaks flank the valley on both sides.
        double coast = ramp(-.10, .14, continent);
        double inland = ramp(.06, .46, continent);
        double ridge = 1 - ramp(.03, .61, Math.abs(fold - .62));
        double mountains = inland * ramp(.02, .57, -erosion);
        double channel = fold * .74;
        double valley = ramp(.018, .11 + .21 * mountains, channel);
        double floor = -6 - 14 * ramp(.03, .28, -continent) - 20 * ramp(.27, .65, -continent);
        double upland = 7 + 10 * inland + 8 * hills + 8 * ridge - 8 * erosion;
        double relief = mountains * (26 + 117 * ridge * ridge + 22 * hills + 11 * detail);
        double arid = ramp(.17, .42, heat) * ramp(.10, .34, -rain);
        double mesa = arid * ramp(.04, .31, region) * inland;
        double terraces = 32 * ramp(-.26, .08, hills) + 13 * ramp(.14, .42, hills);
        double dunes = 6 * (1 - Math.abs(noise(seed + 90, u, v * 2, 35)));
        double wetland = ramp(.18, .4, rain) * ramp(-.16, .03, heat) * ramp(.05, .38, erosion);
        double land = upland + relief + mesa * terraces + arid * (1 - mesa) * dunes;
        land += wetland * (1.3 + 3 * hills - land);
        double river = -5 + 2 * detail;
        double elevation = mix(floor + 5 * hills, mix(river, land, valley), coast);
        elevation += (.6 + 2.2 * Math.abs(2 * coast - 1)) * detail
                + (.8 + 3 * mountains) * noise(seed + 91, x, z, 9);
        double island = ramp(.3, .64, noise(seed + 92, u, v, 142)) * ramp(.20, .32, -continent);
        elevation = mix(elevation, 10 + 5 * hills, island);
        double cliffs = mountains * valley * ramp(13, 46, elevation);
        var shape = TerrainDensity.sample(seed, x, z, sea, minY, maxY, sea + elevation, cliffs);
        int altitude = shape.top() - sea;
        int biome = island > .5 && altitude >= 0 ? VanillaBiomeIds.MUSHROOM_ISLAND
                : Climate.biome(altitude, continent, channel, heat, rain, region, hills);
        if (mesa > .34 && altitude > 0 && altitude < 76) {
            biome = altitude > 26 && rain > -.42 ? VanillaBiomeIds.MESA_PLATEAU_STONE : VanillaBiomeIds.MESA;
        }
        return new Landscape(shape.top(), biome, Climate.snowy(biome), shape.gaps());
    }

    private static double field(long seed, double x, double z, double scale) {
        return .70 * noise(seed, x, z, scale) + .22 * noise(seed + 1, x, z, scale * .46)
                + .08 * noise(seed + 2, x, z, scale * .19);
    }

    private static double mix(double a, double b, double t) { return a + t * (b - a); }

    private static double ramp(double low, double high, double value) {
        double t = Math.clamp((value - low) / (high - low), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double fade(double t) { return t * t * t * (t * (6 * t - 15) + 10); }

    private static double noise(long seed, double x, double z, double scale) {
        // Offset each lattice independently so world origin isn't a zero of every octave.
        long offset = coordinateSeed(seed, 17, 41);
        double u = x / scale + (offset & 65535) / 256.0;
        double v = z / scale + ((offset >>> 16) & 65535) / 256.0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double dx = u - i, dz = v - j, tx = fade(dx);
        double a = mix(dot(seed, i, j, dx, dz), dot(seed, i + 1, j, dx - 1, dz), tx);
        double b = mix(dot(seed, i, j + 1, dx, dz - 1), dot(seed, i + 1, j + 1, dx - 1, dz - 1), tx);
        return 1.85 * mix(a, b, fade(dz));
    }

    private static double dot(long seed, int i, int j, double x, double z) {
        return switch ((int) coordinateSeed(seed, i, j) & 7) {
            case 0 -> x;
            case 1 -> -x;
            case 2 -> z;
            case 3 -> -z;
            case 4 -> (x + z) * .7071067811865476;
            case 5 -> (x - z) * .7071067811865476;
            case 6 -> (z - x) * .7071067811865476;
            default -> -(x + z) * .7071067811865476;
        };
    }
}
