package com.jaiden.steorra.core.world.generator;

import static com.jaiden.steorra.core.world.generator.OverworldGenerator.valueNoise;

record TerrainDensity(int top, long gaps) {
    private static final int LAYER_HEIGHT = 11;
    private static final int MAX_DISPLACEMENT = (Long.SIZE - 6) / 2;

    static TerrainDensity sample(long seed, int x, int z, int sea, int minY, int maxY,
                                 double elevation, double strength) {
        int floor = minY + OverworldGenerator.TOPSOIL_DEPTH + 2;
        int ceiling = maxY - 2;
        double amplitude = MAX_DISPLACEMENT * Math.clamp(strength, 0, 1);
        if (amplitude < .5) {
            return new TerrainDensity(Math.clamp(Math.round(elevation), floor, ceiling), 0);
        }
        int bottom = Math.clamp((int) Math.floor(elevation - amplitude), Math.max(floor, sea), ceiling);
        int end = Math.min(ceiling, (int) Math.ceil(elevation + amplitude));
        int layer = Math.floorDiv(bottom, LAYER_HEIGHT);
        double lower = plane(seed, x, z, layer);
        double upper = plane(seed, x, z, layer + 1);
        long solid = 1;
        for (int y = bottom + 1; y <= end; y++) {
            if (y >= (layer + 1) * LAYER_HEIGHT) {
                layer++;
                lower = upper;
                upper = plane(seed, x, z, layer + 1);
            }
            double t = (y - layer * LAYER_HEIGHT) / (double) LAYER_HEIGHT;
            double noise = lower + (upper - lower) * t * t * (3 - 2 * t);
            double density = elevation - y + amplitude * noise;
            if (density >= 0) solid |= 1L << (y - bottom);
        }
        solid &= (solid << 1) | (solid >>> 1) | 1L;
        int highest = Long.SIZE - 1 - Long.numberOfLeadingZeros(solid);
        long gaps = Long.reverse(~solid) >>> (Long.SIZE - 1 - highest);
        return new TerrainDensity(bottom + highest, gaps);
    }

    private static double plane(long seed, int x, int z, int layer) {
        long salt = seed ^ (0x9E3779B97F4A7C15L * layer);
        return .72 * valueNoise(salt ^ 0x6DC23L, .8 * x - .6 * z, .6 * x + .8 * z, 26)
                + .28 * valueNoise(salt ^ 0x93B51L, x, z, 12);
    }
}
