package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;
import static com.jaiden.steorra.core.world.generator.OverworldGenerator.*;

final class SurfaceFeatures {
    private static final int GRID = 20;
    private static final int JITTER = 4;
    private final int startX, startZ, sea, spawnX, spawnZ;
    private final long seed;
    private final Version version;
    private final BlockStateRegistry blocks;
    private final List<Feature> features = new ArrayList<>();
    private final int[] snow = new int[4];

    private enum Kind { POND, LOG, ROCK }

    private record Feature(Kind kind, int x, int z, int y, int rx, int rz, int biome) {
        boolean contains(int wx, int wz) {
            return Math.abs(wx - x) <= rx && Math.abs(wz - z) <= rz;
        }
    }

    SurfaceFeatures(GenerationContext context, Chunk chunk, int sea, Version version) {
        this.version = version;
        this.sea = sea;
        seed = context.seed();
        startX = chunk.x() * 16;
        startZ = chunk.z() * 16;
        blocks = context.blockStates();
        var spawn = context.settings().spawn();
        spawnX = spawn.x();
        spawnZ = spawn.z();
        for (var state : blocks.type("minecraft:snow_layer").states()) {
            int height = ((Number) state.get("height")).intValue();
            if (height < snow.length && Boolean.FALSE.equals(state.get("covered_bit"))) snow[height] = blocks.stateId(state);
        }
        // Include obstacles under distant roots even when only the canopy enters this chunk.
        int range = version == Version.FORESTS ? Forest.REACH + 3 + 5 : 8;
        int margin = range + JITTER;
        for (int gx = Math.floorDiv(startX - margin, GRID); gx <= Math.floorDiv(startX + 15 + margin, GRID); gx++) {
            for (int gz = Math.floorDiv(startZ - margin, GRID); gz <= Math.floorDiv(startZ + 15 + margin, GRID); gz++) {
                var random = new SplittableRandom(coordinateSeed(seed ^ 0x4FBC12L, gx, gz));
                int x = gx * GRID + random.nextInt(-JITTER, JITTER + 1);
                int z = gz * GRID + random.nextInt(-JITTER, JITTER + 1);
                if (Math.abs(x - spawnX) <= 9 && Math.abs(z - spawnZ) <= 9) continue;
                if (x < startX - range || x > startX + 15 + range || z < startZ - range || z > startZ + 15 + range) continue;
                var feature = choose(x, z, random);
                if (feature != null) features.add(feature);
            }
        }
    }

    private Landscape sample(int x, int z) {
        return Landscape.sample(seed, x, z, sea, Chunk.OVERWORLD_MIN_Y,
                Chunk.OVERWORLD_MIN_Y + Chunk.OVERWORLD_HEIGHT - 1, version);
    }

    private Feature choose(int x, int z, SplittableRandom random) {
        var center = sample(x, z);
        int y = center.height(), biome = center.biome();
        if (y < sea + 3 || y > Chunk.OVERWORLD_MIN_Y + Chunk.OVERWORLD_HEIGHT - 6) return null;
        boolean wooded = switch (biome) {
            case FOREST, BIRCH_FOREST, ROOFED_FOREST, FLOWER_FOREST, TAIGA, MEGA_TAIGA, COLD_TAIGA,
                    JUNGLE, JUNGLE_EDGE, CHERRY_GROVE, GROVE -> true;
            default -> false;
        };
        int roll = random.nextInt(100);
        if (roll < 20 && (wooded || biome == PLAINS || biome == MEADOW || biome == ICE_PLAINS
                || biome == SWAMPLAND || biome == SAVANNA)) {
            int rx = random.nextInt(3, 6), rz = random.nextInt(3, 6);
            int low = y, high = y;
            for (int dx = -rx - 1; dx <= rx + 1; dx++) for (int dz = -rz - 1; dz <= rz + 1; dz++) {
                var column = sample(x + dx, z + dz);
                low = Math.min(low, column.height());
                high = Math.max(high, column.height());
                if (low <= sea + 1 || high - low > 2 || column.gaps() != 0
                        || Caverns.openingDepth(seed, x + dx, z + dz, sea, column.height()) != 0) return null;
            }
            return new Feature(Kind.POND, x, z, low, rx, rz, biome);
        }
        if (wooded && roll < 62) {
            int length = random.nextInt(1, 3);
            boolean alongX = random.nextBoolean();
            for (int i = -length; i <= length; i++) {
                int wx = alongX ? x + i : x, wz = alongX ? z : z + i;
                if (sample(wx, wz).height() != y || Caverns.openingDepth(seed, wx, wz, sea, y) != 0) return null;
            }
            return new Feature(Kind.LOG, x, z, y, alongX ? length : 0, alongX ? 0 : length, biome);
        }
        if (roll >= (wooded || y > sea + 30 ? 85 : 30) || biome == DESERT || Climate.badlands(biome)) return null;
        int radius = random.nextInt(1, 3);
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
            var column = sample(x + dx, z + dz);
            if (Math.abs(column.height() - y) > 1 || column.gaps() != 0
                    || Caverns.openingDepth(seed, x + dx, z + dz, sea, column.height()) != 0) return null;
        }
        return new Feature(Kind.ROCK, x, z, y, radius, radius, biome);
    }

    boolean nearSpawn(int x, int z) {
        return Math.abs(x - spawnX) <= Forest.REACH && Math.abs(z - spawnZ) <= Forest.REACH;
    }

    boolean occupied(int x, int z) {
        for (int i = 0; i < features.size(); i++) {
            if (features.get(i).contains(x, z)) return true;
        }
        return false;
    }

    boolean intersectsRuin() {
        for (var f : features) {
            if (Math.abs(f.x - startX - 8) <= f.rx + 3 && Math.abs(f.z - startZ - 8) <= f.rz + 3) return true;
        }
        return false;
    }

    private int id(String type) {
        return blocks.stateId(blocks.type("minecraft:" + type).defaultState());
    }

    private int fallenLog(Feature f) {
        String wood = switch (f.biome) {
            case BIRCH_FOREST -> "birch";
            case TAIGA, COLD_TAIGA, MEGA_TAIGA, GROVE -> "spruce";
            case JUNGLE, JUNGLE_EDGE -> "jungle";
            case CHERRY_GROVE -> "cherry";
            case ROOFED_FOREST -> "dark_oak";
            default -> "oak";
        };
        String axis = f.rx > 0 ? "x" : "z";
        for (var state : blocks.type("minecraft:" + wood + "_log").states()) {
            if (axis.equals(state.get("pillar_axis"))) return blocks.stateId(state);
        }
        throw new IllegalStateException("Missing log axis for " + wood);
    }

    void place(Chunk chunk, int[][] heights) {
        for (var f : features) {
            int log = f.kind == Kind.LOG ? fallenLog(f) : 0;
            for (int dx = -f.rx; dx <= f.rx; dx++) for (int dz = -f.rz; dz <= f.rz; dz++) {
                int wx = f.x + dx, wz = f.z + dz, x = wx - startX, z = wz - startZ;
                if (x < 0 || x >= 16 || z < 0 || z >= 16) continue;
                int ground = heights[x][z];
                long bits = coordinateSeed(seed ^ 0xA13B7L, wx, wz);
                if (f.kind == Kind.POND) {
                    double distance = (double) (dx * dx) / (f.rx * f.rx) + (double) (dz * dz) / (f.rz * f.rz);
                    distance += .16 * valueNoise(seed ^ 0xB2D3L, wx, wz, 3);
                    if (distance >= 1) continue;
                    int bed = f.y - (distance < .44 ? 2 : 1);
                    chunk.setBlockStateId(x, bed, z, id((bits & 3) == 0 ? "clay" : "gravel"));
                    for (int y = bed + 1; y <= ground; y++) {
                        int material = y > f.y ? chunk.airStateId() : id(y == f.y && Climate.snowy(f.biome) ? "ice" : "water");
                        chunk.setBlockStateId(x, y, z, material);
                    }
                    if (!Climate.snowy(f.biome) && (bits & 31) == 0) chunk.setBlockStateId(x, f.y + 1, z, id("waterlily"));
                } else if (f.kind == Kind.LOG) {
                    chunk.setBlockStateId(x, ground + 1, z, log);
                    if ((bits & 7) == 0 && !Climate.snowy(f.biome)) chunk.setBlockStateId(x, ground + 2, z, id("brown_mushroom"));
                } else {
                    int remaining = f.rx * f.rx + 1 - dx * dx - dz * dz;
                    if (remaining <= 0) continue;
                    int top = f.y + (int) Math.sqrt(remaining) + (int) (bits & 1);
                    for (int y = ground; y <= top; y++) {
                        chunk.setBlockStateId(x, y, z, id((bits & 6) == 0 ? "mossy_cobblestone" : "andesite"));
                    }
                }
            }
        }
    }

    boolean groundCover(Chunk chunk, int x, int y, int z, int biome, int roll, int[] flowers, int grass) {
        if (Climate.snowy(biome)) return true;
        if (biome != FLOWER_FOREST && biome != MEADOW && biome != PLAINS && biome != CHERRY_GROVE) return false;
        if (chunk.blockStateId(x, y, z) != chunk.airStateId()) return true;
        int wx = startX + x, wz = startZ + z;
        double field = valueNoise(seed ^ 0x829DCL, wx, wz, 10);
        int chance = biome == PLAINS ? 14 : 37;
        if (roll < chance + field * chance * 1.6) {
            double color = valueNoise(seed ^ 0x217FAL, wx, wz, 8);
            int index = Math.clamp((int) ((color + 1) * flowers.length / 2), 0, flowers.length - 1);
            chunk.setBlockStateId(x, y, z, flowers[index]);
        } else if (roll < chance + 29) chunk.setBlockStateId(x, y, z, grass);
        return true;
    }

    void settleSnow(Chunk chunk, int[][] heights, int[][] biomes) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            if (!Climate.snowy(biomes[x][z]) || (startX + x == spawnX && startZ + z == spawnZ)) continue;
            int ground = heights[x][z];
            int y = Math.min(chunk.maxY(), ground + (version == Version.FORESTS ? 40 : 19));
            while (y >= ground && chunk.blockStateId(x, y, z) == chunk.airStateId()) y--;
            if (y < ground || y == chunk.maxY()) continue;
            double drift = valueNoise(seed ^ 0x392AFL, startX + x, startZ + z, 7);
            int depth = Math.clamp((int) ((1 + drift) * 1.6), 0, snow.length - 1);
            chunk.setBlockStateId(x, y + 1, z, snow[depth]);
        }
    }
}
