package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.chunk.SubChunk;

import java.util.SplittableRandom;
import java.util.function.IntBinaryOperator;

final class OverworldSurface {
    private static final int TREE_SPACING = 6;
    private static final int CANOPY_RADIUS = 2;
    private final long seed;
    private final int seaLevel;
    private final IntBinaryOperator height;
    private final boolean natural;

    OverworldSurface(long seed, int seaLevel, IntBinaryOperator height) {
        this(seed, seaLevel, height, false);
    }

    OverworldSurface(long seed, int seaLevel, IntBinaryOperator height, boolean natural) {
        this.seed = seed;
        this.seaLevel = seaLevel;
        this.height = height;
        this.natural = natural;
    }

    static int biome(long seed, int x, int z, int y, int seaLevel) {
        if (y < seaLevel) return VanillaBiomeIds.OCEAN;
        if (y <= seaLevel + 2) return VanillaBiomeIds.BEACH;
        double heat = 0.80 * OverworldGenerator.valueNoise(seed ^ 0xF0A1CD65L, x, z, 128)
                + 0.20 * OverworldGenerator.valueNoise(seed ^ 0x8C44BC7FL, x, z, 38);
        double moisture = 0.75 * OverworldGenerator.valueNoise(seed ^ 0x5C203A43L, x, z, 104)
                + 0.25 * OverworldGenerator.valueNoise(seed ^ 0x468D7F91L, x, z, 32);
        if (heat - Math.max(0, y - seaLevel - 16) * 0.008 < -0.26) return VanillaBiomeIds.ICE_PLAINS;
        if (heat > 0.24 && moisture < 0.17) return VanillaBiomeIds.DESERT;
        return moisture > 0.03 ? VanillaBiomeIds.FOREST : VanillaBiomeIds.PLAINS;
    }

    void decorate(Chunk chunk, BlockStateRegistry registry, int[][] heights, int[][] biomes) {
        var blocks = new SurfaceBlocks(registry);
        int startX = chunk.x() * SubChunk.SIZE;
        int startZ = chunk.z() * SubChunk.SIZE;
        int endX = startX + SubChunk.SIZE - 1;
        int endZ = startZ + SubChunk.SIZE - 1;
        for (int gx = treeCell(startX - CANOPY_RADIUS); gx <= treeCell(endX + CANOPY_RADIUS); gx++) {
            for (int gz = treeCell(startZ - CANOPY_RADIUS); gz <= treeCell(endZ + CANOPY_RADIUS); gz++) {
                Tree tree = tree(gx, gz);
                if (tree != null && tree.baseY() + tree.height() + 1 <= chunk.maxY()) {
                    placeTree(chunk, blocks, tree, startX, startZ);
                }
            }
        }
        for (int x = 0; x < SubChunk.SIZE; x++) {
            for (int z = 0; z < SubChunk.SIZE; z++) {
                int y = heights[x][z] + 1;
                int roll = plantRoll(startX + x, startZ + z);
                switch (biomes[x][z]) {
                    case VanillaBiomeIds.PLAINS, VanillaBiomeIds.FOREST -> {
                        int grassChance = biomes[x][z] == VanillaBiomeIds.PLAINS ? 30 : 15;
                        if (roll < grassChance) putIfAir(chunk, x, y, z, blocks.grass);
                        else if (roll < grassChance + 4) {
                            putIfAir(chunk, x, y, z, (roll & 1) == 0 ? blocks.dandelion : blocks.poppy);
                        }
                    }
                    case VanillaBiomeIds.DESERT -> {
                        if (roll < 4) {
                            for (int layer = 0; layer <= roll % 3; layer++) {
                                putIfAir(chunk, x, y + layer, z, blocks.cactus);
                            }
                        } else if (roll < 11) putIfAir(chunk, x, y, z, blocks.deadBush);
                    }
                    case VanillaBiomeIds.ICE_PLAINS -> {
                        if (roll < 86) putIfAir(chunk, x, y, z, blocks.snow);
                    }
                    default -> { }
                }
            }
        }
    }

    boolean clearSpawn(int x, int z, int y) {
        if (natural && y >= seaLevel + 57) return false;
        if (biome(seed, x, z, y, seaLevel) == VanillaBiomeIds.DESERT && plantRoll(x, z) < 4) return false;
        for (int gx = treeCell(x - CANOPY_RADIUS); gx <= treeCell(x + CANOPY_RADIUS); gx++) {
            for (int gz = treeCell(z - CANOPY_RADIUS); gz <= treeCell(z + CANOPY_RADIUS); gz++) {
                Tree tree = tree(gx, gz);
                if (tree != null && Math.abs(tree.x() - x) <= CANOPY_RADIUS
                        && Math.abs(tree.z() - z) <= CANOPY_RADIUS) return false;
            }
        }
        return true;
    }

    private Tree tree(int gx, int gz) {
        var random = new SplittableRandom(OverworldGenerator.coordinateSeed(seed ^ 0x6D3CF5B9L, gx, gz));
        int x = gx * TREE_SPACING + random.nextInt(1, TREE_SPACING - 1);
        int z = gz * TREE_SPACING + random.nextInt(1, TREE_SPACING - 1);
        int ground = height.applyAsInt(x, z);
        if (natural && ground >= seaLevel + 57) return null;
        int biome = biome(seed, x, z, ground, seaLevel);
        int density = switch (biome) {
            case VanillaBiomeIds.FOREST -> 9;
            case VanillaBiomeIds.PLAINS -> 1;
            case VanillaBiomeIds.ICE_PLAINS -> 4;
            default -> 0;
        };
        if (random.nextInt(12) >= density) return null;
        boolean spruce = biome == VanillaBiomeIds.ICE_PLAINS;
        return new Tree(x, ground, z, random.nextInt(4, 7) + (spruce ? 2 : 0), spruce);
    }

    private static void placeTree(Chunk chunk, SurfaceBlocks blocks, Tree tree, int startX, int startZ) {
        int x = tree.x() - startX;
        int z = tree.z() - startZ;
        int top = tree.baseY() + tree.height();
        int leaves = tree.spruce() ? blocks.spruceLeaves : blocks.oakLeaves;
        int log = tree.spruce() ? blocks.spruceLog : blocks.oakLog;
        if (local(x) && local(z)) {
            for (int y = tree.baseY() + 1; y <= top; y++) {
                int block = chunk.blockStateId(x, y, z);
                if (block == chunk.airStateId() || block == blocks.oakLeaves || block == blocks.spruceLeaves) {
                    chunk.setBlockStateId(x, y, z, log);
                }
            }
        }
        int canopyDepth = tree.spruce() ? 3 : 2;
        for (int y = top - canopyDepth; y <= top + 1; y++) {
            int radius = y >= top ? 1 : CANOPY_RADIUS;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > radius + 1) continue;
                    putIfAir(chunk, x + dx, y, z + dz, leaves);
                }
            }
        }
    }

    private static boolean local(int coordinate) {
        return coordinate >= 0 && coordinate < SubChunk.SIZE;
    }

    private static void putIfAir(Chunk chunk, int x, int y, int z, int state) {
        if (local(x) && local(z) && y <= chunk.maxY() && chunk.blockStateId(x, y, z) == chunk.airStateId()) {
            chunk.setBlockStateId(x, y, z, state);
        }
    }

    private int plantRoll(int x, int z) {
        return (int) Long.remainderUnsigned(OverworldGenerator.coordinateSeed(seed ^ 0xCC5037D1L, x, z), 100);
    }

    private static int treeCell(int coordinate) { return Math.floorDiv(coordinate, TREE_SPACING); }

    private record Tree(int x, int baseY, int z, int height, boolean spruce) {}

    private static final class SurfaceBlocks {
        private final int oakLog;
        private final int oakLeaves;
        private final int spruceLog;
        private final int spruceLeaves;
        private final int grass;
        private final int dandelion;
        private final int poppy;
        private final int snow;
        private final int cactus;
        private final int deadBush;

        SurfaceBlocks(BlockStateRegistry registry) {
            oakLog = id(registry, "oak_log");
            oakLeaves = id(registry, "oak_leaves");
            spruceLog = id(registry, "spruce_log");
            spruceLeaves = id(registry, "spruce_leaves");
            grass = id(registry, "short_grass");
            dandelion = id(registry, "dandelion");
            poppy = id(registry, "poppy");
            snow = id(registry, "snow_layer");
            cactus = id(registry, "cactus");
            deadBush = id(registry, "deadbush");
        }

        private static int id(BlockStateRegistry registry, String block) {
            return registry.stateId(registry.type("minecraft:" + block).defaultState());
        }
    }
}
