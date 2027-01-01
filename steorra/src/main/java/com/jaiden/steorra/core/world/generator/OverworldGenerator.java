package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.chunk.SubChunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.generator.WorldGenerator;

public final class OverworldGenerator implements WorldGenerator {
    public enum Version {
        SURFACE, CAVES, BIOMES, LAVA_POOLS, NATURAL, FRONTIER, LANDSCAPE, DENSITY, CLIMATE, CAVERNS, DECORATED, STRUCTURES, RIDGES, FORESTS, CONTINENTS;

        boolean usesLandscape() {
            return this == LANDSCAPE || usesDensity();
        }

        boolean usesDensity() {
            return this == DENSITY || usesClimate();
        }

        boolean usesClimate() {
            return this == CLIMATE || usesCaverns();
        }

        boolean usesCaverns() {
            return this == CAVERNS || usesDecorations();
        }

        boolean usesDecorations() {
            return this == DECORATED || usesStructures();
        }

        boolean usesStructures() {
            return this == STRUCTURES || usesRidges();
        }

        boolean usesRidges() {
            return this == RIDGES || usesForests();
        }

        boolean usesForests() {
            return this == FORESTS || this == CONTINENTS;
        }
    }

    static final int TOPSOIL_DEPTH = 4;
    private static final int SPAWN_SEARCH_STEP = 8;
    private static final int SPAWN_SEARCH_RADIUS = 512;
    private final int seaLevel;
    private final Version version;
    private final Structures structures;

    public OverworldGenerator(int seaLevel) {
        this(seaLevel, Version.NATURAL);
    }

    public OverworldGenerator(int seaLevel, boolean cavesAndOres) {
        this(seaLevel, cavesAndOres ? Version.CAVES : Version.SURFACE);
    }

    public OverworldGenerator(int seaLevel, Version version) {
        validateSeaLevel(seaLevel);
        this.seaLevel = seaLevel;
        this.version = java.util.Objects.requireNonNull(version, "version");
        this.structures = version.usesStructures() ? new Structures(version) : null;
    }

    private boolean natural() {
        return version == Version.NATURAL || version == Version.FRONTIER || version.usesLandscape();
    }

    private boolean hasBiomes() {
        return version == Version.BIOMES || version == Version.LAVA_POOLS || natural();
    }

    public static void validateSeaLevel(int seaLevel) {
        int maxY = Chunk.OVERWORLD_MIN_Y + Chunk.OVERWORLD_HEIGHT - 1;
        if (seaLevel < Chunk.OVERWORLD_MIN_Y + 8 || seaLevel > maxY - 8) {
            throw new IllegalArgumentException("Overworld sea level is outside usable terrain bounds: " + seaLevel);
        }
    }

    @Override
    public boolean saveUnmodifiedChunks() { return false; }

    @Override
    public void generate(GenerationContext context, Chunk chunk) {
        if (seaLevel < chunk.minY() + 8 || seaLevel > chunk.maxY() - 8) {
            throw new IllegalArgumentException("Overworld sea level is outside chunk terrain bounds: " + seaLevel);
        }
        int[][] heights = new int[SubChunk.SIZE][SubChunk.SIZE];
        int[][] biomes = new int[SubChunk.SIZE][SubChunk.SIZE];
        boolean landscape = version.usesLandscape();
        long[][] gaps = version.usesDensity() ? new long[SubChunk.SIZE][SubChunk.SIZE] : null;
        boolean[][] snowCaps = landscape ? new boolean[SubChunk.SIZE][SubChunk.SIZE] : null;
        int lowest = chunk.maxY();
        int startX = chunk.x() * SubChunk.SIZE;
        int startZ = chunk.z() * SubChunk.SIZE;
        long seed = context.seed();
        for (int x = 0; x < SubChunk.SIZE; x++) {
            for (int z = 0; z < SubChunk.SIZE; z++) {
                if (landscape) {
                    var column = Landscape.sample(seed, startX + x, startZ + z, seaLevel, chunk.minY(), chunk.maxY(), version);
                    heights[x][z] = column.height();
                    biomes[x][z] = column.biome();
                    snowCaps[x][z] = column.snowy();
                    if (gaps != null) gaps[x][z] = column.gaps();
                    int depth = Long.SIZE - Long.numberOfLeadingZeros(column.gaps());
                    lowest = Math.min(lowest, column.height() - depth);
                    continue;
                }
                int height = surfaceHeight(seed, startX + x, startZ + z, chunk.minY(), chunk.maxY());
                heights[x][z] = height;
                biomes[x][z] = hasBiomes()
                        ? OverworldSurface.biome(seed, startX + x, startZ + z, height, seaLevel)
                        : height < seaLevel ? VanillaBiomeIds.OCEAN : context.settings().defaultBiomeId();
                if (version == Version.FRONTIER) {
                    if (height >= seaLevel + 57) biomes[x][z] = VanillaBiomeIds.MOUNTAINS;
                    else if (height < seaLevel && height >= seaLevel - 5) biomes[x][z] = VanillaBiomeIds.RIVER;
                    else if (biomes[x][z] == VanillaBiomeIds.ICE_PLAINS && height >= seaLevel + 9)
                        biomes[x][z] = VanillaBiomeIds.TAIGA;
                }
                lowest = Math.min(lowest, height);
            }
        }

        boolean[][] cliffs = null;
        if (version == Version.CONTINENTS) {
            cliffs = new boolean[16][16];
            java.util.function.IntBinaryOperator terrain = (x, z) ->
                    x >= 0 && x < 16 && z >= 0 && z < 16 ? heights[x][z]
                    : surfaceHeight(seed, startX + x, startZ + z, chunk.minY(), chunk.maxY());
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                cliffs[x][z] = heights[x][z] > seaLevel && ContinentalTerrain.steep(x, z, heights[x][z], terrain);
            }
        }

        var registry = context.blockStates();
        var climate = version.usesClimate() ? new ClimateBlocks(registry) : null;
        int stone = id(registry, "stone");
        int deepslate = id(registry, "deepslate");
        int sand = id(registry, "sand");
        int gravel = id(registry, "gravel");
        int grass = id(registry, "grass_block");
        int dirt = id(registry, "dirt");
        int water = id(registry, "water");
        int sandstone = hasBiomes() ? id(registry, "sandstone") : sand;
        int snow = natural() ? id(registry, "snow") : 0;
        int clay = landscape ? id(registry, "clay") : 0;
        int commonRockTop = lowest - TOPSOIL_DEPTH;
        chunk.fillBlockStateId(chunk.minY(), chunk.minY(), id(registry, "bedrock"));
        chunk.fillBlockStateId(chunk.minY() + 1, Math.min(-1, commonRockTop), deepslate);
        chunk.fillBlockStateId(Math.max(0, chunk.minY() + 1), commonRockTop, stone);

        for (int x = 0; x < SubChunk.SIZE; x++) {
            for (int z = 0; z < SubChunk.SIZE; z++) {
                int height = heights[x][z];
                long openings = gaps == null ? 0 : gaps[x][z];
                for (int y = commonRockTop + 1; y <= height - TOPSOIL_DEPTH; y++) {
                    int depth = height - y;
                    if (openings != 0 && depth < Long.SIZE && (openings & (1L << depth)) != 0) continue;
                    chunk.setBlockStateId(x, y, z, y < 0 ? deepslate : stone);
                }
                if (climate != null) {
                    for (int y = height + 1; y <= seaLevel; y++) chunk.setBlockStateId(x, y, z, water);
                    double patch = valueNoise(seed ^ 0xAC4DL, startX + x, startZ + z, 12);
                    climate.cover(chunk, x, z, height, seaLevel, biomes[x][z], patch, openings,
                            cliffs != null && cliffs[x][z]);
                    continue;
                }
                if (landscape) {
                    int biome = biomes[x][z];
                    double patch = valueNoise(seed ^ 0xAC4DL, startX + x, startZ + z, 12);
                    boolean sandBank = biome == VanillaBiomeIds.DESERT || biome == VanillaBiomeIds.BEACH;
                    int top = grass;
                    int soil = dirt;
                    if (height < seaLevel) {
                        top = biome == VanillaBiomeIds.RIVER && patch > .4 ? clay
                                : height < seaLevel - 8 || patch < -.22 ? gravel : sand;
                        soil = top == clay ? dirt : top;
                    } else if (sandBank) {
                        top = soil = sand;
                    } else if (biome == VanillaBiomeIds.MOUNTAINS && height > seaLevel + 43 + 10 * patch) {
                        soil = stone;
                        top = snowCaps[x][z] ? snow : patch < -.38 ? gravel : stone;
                    }
                    for (int depth = 1; depth < TOPSOIL_DEPTH; depth++) {
                        if ((openings & (1L << depth)) != 0) continue;
                        chunk.setBlockStateId(x, height - depth, z, sandBank && depth >= 2 ? sandstone : soil);
                    }
                    chunk.setBlockStateId(x, height, z, top);
                } else {
                    boolean desert = biomes[x][z] == VanillaBiomeIds.DESERT;
                    boolean alpine = natural() && height >= seaLevel + 79;
                    boolean rocky = natural() && height >= seaLevel + 57 && !desert;
                    int soil = desert ? sand : alpine ? stone : rocky ? gravel
                            : height > seaLevel + 2 ? dirt : height < seaLevel - 9 ? gravel : sand;
                    for (int y = height - TOPSOIL_DEPTH + 1; y < height; y++) {
                        chunk.setBlockStateId(x, y, z, desert && y < height - 1 ? sandstone : soil);
                    }
                    chunk.setBlockStateId(x, height, z, alpine ? snow : soil == dirt ? grass : soil);
                }
                for (int y = height + 1; y <= seaLevel; y++) chunk.setBlockStateId(x, y, z, water);
            }
        }
        Caverns caves = version.usesCaverns() ? new Caverns(context, chunk, heights, seaLevel, stone, deepslate) : null;
        if (version != Version.SURFACE) {
            new OverworldUnderground(chunk, heights, stone, deepslate)
                    .generate(context, seaLevel, version == Version.LAVA_POOLS || natural(),
                            version == Version.FRONTIER || landscape, caves, version.usesRidges() ? biomes : null);
        }
        if (version.usesRidges())
            new BiomeRelief(registry, seed, seaLevel).place(chunk, heights, biomes);
        SurfaceFeatures features = version.usesDecorations()
                ? new SurfaceFeatures(context, chunk, seaLevel, version) : null;
        if (features != null) features.place(chunk, heights);
        if (hasBiomes()) {
            new OverworldSurface(seed, seaLevel, (x, z) -> surfaceHeight(seed, x, z, chunk.minY(), chunk.maxY()),
                    natural(), version)
                    .decorate(chunk, registry, heights, biomes, features, cliffs);
        }
        if ((version == Version.FRONTIER || landscape) && (caves == null || !caves.hasEntrance())
                && (features == null || !features.intersectsRuin()))
            FrontierFeatures.decorate(context, chunk, heights, biomes, seaLevel, !landscape);
        if (features != null) features.settleSnow(chunk, heights, biomes);
        setBiomes(chunk, biomes, context.settings().defaultBiomeId());
        if (caves != null) caves.decorate();
        if (structures != null) {
            structures.generate(context, chunk, seaLevel, heights);
        }
    }

    public String structureChest(WorldSettings settings, BlockPosition pos) {
        return structures != null ? structures.chest(settings, seaLevel, pos) : null;
    }

    private void setBiomes(Chunk chunk, int[][] biomes, int defaultBiome) {
        int first = biomes[0][0];
        boolean uniform = true;
        for (int[] column : biomes) {
            for (int biome : column) uniform &= biome == first;
        }
        if (uniform && first == defaultBiome) return;
        for (int index = 0; index < chunk.sectionCount(); index++) {
            var section = chunk.subChunkByIndex(index);
            if (uniform) {
                section.biomes().fill(first);
                continue;
            }
            if (index > 0) {
                section.biomes().copyFrom(chunk.subChunkByIndex(0).biomes());
                continue;
            }
            for (int x = 0; x < SubChunk.SIZE; x++) {
                for (int z = 0; z < SubChunk.SIZE; z++) {
                    if (biomes[x][z] == defaultBiome) continue;
                    for (int y = 0; y < SubChunk.SIZE; y++) section.setBiomeId(x, y, z, biomes[x][z]);
                }
            }
        }
    }

    public BlockPosition spawnNear(long seed, int x, int z) {
        var surface = hasBiomes()
                ? new OverworldSurface(seed, seaLevel, (bx, bz) -> overworldSurface(seed, bx, bz),
                    natural(), version) : null;
        var exact = drySpawn(seed, x, z, surface);
        if (exact != null) return exact;
        int limit = version.usesLandscape() ? 2048 : SPAWN_SEARCH_RADIUS;
        for (int radius = SPAWN_SEARCH_STEP; radius <= limit; radius += SPAWN_SEARCH_STEP) {
            for (int offset = -radius; offset <= radius; offset += SPAWN_SEARCH_STEP) {
                var land = drySpawn(seed, x + offset, z - radius, surface);
                if (land != null) return land;
                land = drySpawn(seed, x + offset, z + radius, surface);
                if (land != null) return land;
                if (Math.abs(offset) == radius) continue;
                land = drySpawn(seed, x - radius, z + offset, surface);
                if (land != null) return land;
                land = drySpawn(seed, x + radius, z + offset, surface);
                if (land != null) return land;
            }
        }
        return new BlockPosition(x, seaLevel + 1, z);
    }

    private BlockPosition drySpawn(long seed, int x, int z, OverworldSurface surface) {
        int y = overworldSurface(seed, x, z);
        if (version.usesCaverns() && y > seaLevel) {
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                if (Caverns.openingDepth(seed, x + dx, z + dz, seaLevel, y + 2) > 0) return null;
            }
        }
        if (version.usesLandscape() && y > seaLevel) {
            if (Math.abs(overworldSurface(seed, x + 1, z) - y) > 1 || Math.abs(overworldSurface(seed, x - 1, z) - y) > 1
                    || Math.abs(overworldSurface(seed, x, z + 1) - y) > 1 || Math.abs(overworldSurface(seed, x, z - 1) - y) > 1)
                return null;
        }
        return y > seaLevel && (surface == null || surface.clearSpawn(x, z, y))
                ? new BlockPosition(x, y + 1, z) : null;
    }

    private int overworldSurface(long seed, int x, int z) {
        int minY = Chunk.OVERWORLD_MIN_Y;
        return surfaceHeight(seed, x, z, minY, minY + Chunk.OVERWORLD_HEIGHT - 1);
    }

    private int surfaceHeight(long seed, int x, int z, int minY, int maxY) {
        if (version.usesLandscape()) return Landscape.sample(seed, x, z, seaLevel, minY, maxY, version).height();
        if (natural()) {
            int y = NaturalTerrain.height(seed, x, z, seaLevel, minY, maxY);
            if (version != Version.FRONTIER || y <= seaLevel + 6) return y;
            double erosion = Math.clamp((y - seaLevel - 6) / 40.0, 0, 1);
            double ridge = Math.abs(valueNoise(seed ^ 0x712fcL, x, z, 36));
            int delta = (int) Math.round(erosion * (12 * ridge - 4 + 3 * valueNoise(seed, x, z, 8)));
            return Math.clamp(y + delta, minY + TOPSOIL_DEPTH + 2, maxY - 2);
        }
        double continent = 0.72 * valueNoise(seed, x, z, 192)
                + 0.28 * valueNoise(seed ^ 0x45B9D1A7L, x, z, 96);
        double hillWeight = smooth(Math.clamp((continent + 0.12) / 0.43, 0.0, 1.0));
        double hills = 21 * valueNoise(seed ^ 0x7A19B4C3L, x, z, 56)
                + 6 * valueNoise(seed ^ 0x52DCE729L, x, z, 24)
                + 2 * valueNoise(seed ^ 0x3845ABC1L, x, z, 10);
        int height = seaLevel + (int) Math.round(52 * continent + (0.25 + 0.75 * hillWeight) * hills);
        return Math.clamp(height, minY + TOPSOIL_DEPTH + 2, maxY - 2);
    }

    static double valueNoise(long seed, double x, double z, int scale) {
        double u = x / scale, v = z / scale;
        int gx = (int) Math.floor(u), gz = (int) Math.floor(v);
        double tx = smooth(u - gx);
        return interpolate(interpolate(gridValue(seed, gx, gz), gridValue(seed, gx + 1, gz), tx),
                interpolate(gridValue(seed, gx, gz + 1), gridValue(seed, gx + 1, gz + 1), tx), smooth(v - gz));
    }

    static double valueNoise(long seed, int x, int z, int scale) {
        int gridX = Math.floorDiv(x, scale);
        int gridZ = Math.floorDiv(z, scale);
        double tx = smooth(Math.floorMod(x, scale) / (double) scale);
        double tz = smooth(Math.floorMod(z, scale) / (double) scale);
        double north = interpolate(gridValue(seed, gridX, gridZ), gridValue(seed, gridX + 1, gridZ), tx);
        double south = interpolate(gridValue(seed, gridX, gridZ + 1), gridValue(seed, gridX + 1, gridZ + 1), tx);
        return interpolate(north, south, tz);
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }
    private static double interpolate(double a, double b, double t) { return a + (b - a) * t; }

    private static double gridValue(long seed, int x, int z) {
        return (coordinateSeed(seed, x, z) >>> 11) * 0x1.0p-52 - 1;
    }

    static long coordinateSeed(long seed, int x, int z) {
        long bits = seed ^ (0x9E3779B97F4A7C15L * x) ^ (0xD1B54A32D192ED03L * z);
        bits = (bits ^ (bits >>> 30)) * 0xBF58476D1CE4E5B9L;
        bits = (bits ^ (bits >>> 27)) * 0x94D049BB133111EBL;
        return bits ^ (bits >>> 31);
    }

    private static int id(BlockStateRegistry registry, String name) {
        return registry.stateId(registry.type("minecraft:" + name).defaultState());
    }
}
