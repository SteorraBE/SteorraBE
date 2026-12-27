package com.jaiden.steorra.core.world.generator;

final class NaturalTerrain {
    private NaturalTerrain() {}

    static int height(long seed, int x, int z, int seaLevel, int minY, int maxY) {
        double warpX = 44 * noise(seed ^ 0x15A4C38DL, x, z, 256);
        double warpZ = 44 * noise(seed ^ 0x6F34D21BL, x, z, 256);
        int wx = x + (int) Math.round(warpX);
        int wz = z + (int) Math.round(warpZ);

        double continent = 0.76 * noise(seed ^ 0x2C17B94EL, wx, wz, 512)
                + 0.24 * noise(seed ^ 0x57AD2041L, wx, wz, 256);
        double inland = smooth(Math.clamp((continent + 0.09) / 0.25, 0, 1));
        double highland = smooth(Math.clamp((noise(seed ^ 0x75A814E3L, wx, wz, 384) - 0.08) / 0.30, 0, 1));
        double ridge = 1 - Math.abs(noise(seed ^ 0x3D27B16FL, wx, wz, 112));
        ridge *= ridge;
        double foothills = 11 * noise(seed ^ 0x1A7B921DL, wx, wz, 96);
        double detail = 5 * noise(seed ^ 0x5F398ABCL, x, z, 32)
                + 2 * noise(seed ^ 0x7C1092EDL, x, z, 12);
        double land = seaLevel + 73 * continent + inland * (foothills + detail)
                + inland * highland * (35 + 82 * ridge);

        double river = Math.abs(noise(seed ^ 0x4AD31B87L, wx, wz, 176)
                + 0.20 * noise(seed ^ 0x2389FCE1L, wx, wz, 48));
        double channel = 1 - smooth(Math.clamp((river - 0.025) / 0.085, 0, 1));
        double riverBed = seaLevel - 3 + 2 * noise(seed ^ 0x19D9C721L, x, z, 48);
        land -= Math.max(0, land - riverBed) * channel * inland;
        return Math.clamp((int) Math.round(land), minY + OverworldGenerator.TOPSOIL_DEPTH + 2, maxY - 2);
    }

    private static double noise(long seed, int x, int z, int scale) {
        return OverworldGenerator.valueNoise(seed, x, z, scale);
    }

    private static double smooth(double value) { return value * value * (3 - 2 * value); }
}
