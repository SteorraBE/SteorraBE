package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.chunk.SubChunk;

import java.util.Locale;
import java.util.SplittableRandom;
import java.util.function.IntBinaryOperator;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;

final class OverworldSurface {
    private static final int TREE_SPACING = 6;
    private static final int CANOPY_RADIUS = 2;
    private final long seed;
    private final int seaLevel;
    private final IntBinaryOperator height;
    private final boolean natural;
    private final boolean landscape;
    private final OverworldGenerator.Version version;

    OverworldSurface(long seed, int seaLevel, IntBinaryOperator height) {
        this(seed, seaLevel, height, false);
    }

    OverworldSurface(long seed, int seaLevel, IntBinaryOperator height, boolean natural) {
        this(seed, seaLevel, height, natural, OverworldGenerator.Version.NATURAL);
    }

    OverworldSurface(long seed, int seaLevel, IntBinaryOperator height, boolean natural, OverworldGenerator.Version version) {
        this.version = version;
        this.landscape = version.usesLandscape();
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

    void decorate(Chunk chunk, BlockStateRegistry registry, int[][] heights, int[][] biomes, SurfaceFeatures features,
                  boolean[][] cliffs) {
        var blocks = new SurfaceBlocks(registry, version);
        int startX = chunk.x() * SubChunk.SIZE;
        int startZ = chunk.z() * SubChunk.SIZE;
        if (version.usesForests()) {
            new Forest(chunk, registry, seed, seaLevel, features, version).generate();
        } else {
            int endX = startX + SubChunk.SIZE - 1;
            int endZ = startZ + SubChunk.SIZE - 1;
            int reach = canopyReach();
            for (int gx = treeCell(startX - reach); gx <= treeCell(endX + reach); gx++) {
                for (int gz = treeCell(startZ - reach); gz <= treeCell(endZ + reach); gz++) {
                    Tree tree = tree(gx, gz);
                    if (tree != null && tree.baseY() + tree.height() + 1 <= chunk.maxY()) {
                        if (features != null && features.occupied(tree.x(), tree.z())) continue;
                        placeTree(chunk, blocks, tree, startX, startZ);
                    }
                }
            }
        }
        for (int x = 0; x < SubChunk.SIZE; x++) {
            for (int z = 0; z < SubChunk.SIZE; z++) {
                if (cliffs != null && cliffs[x][z]) continue;
                if (features != null && features.occupied(startX + x, startZ + z)) continue;
                int y = heights[x][z] + 1;
                if (version.usesRidges()
                        && (y <= seaLevel || y >= chunk.maxY())) continue;
                if (version.usesCaverns() && chunk.blockStateId(x, y - 1, z) == chunk.airStateId()) continue;
                int roll = plantRoll(startX + x, startZ + z);
                if (features != null && features.groundCover(chunk, x, y, z, biomes[x][z], roll, blocks.flowers, blocks.grass)) continue;
                if (version.usesClimate() && biomes[x][z] != DESERT) {
                    plant(chunk, blocks, x, y, z, biomes[x][z], roll);
                    continue;
                }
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
                    case VanillaBiomeIds.ICE_PLAINS, VanillaBiomeIds.TAIGA -> {
                        if (landscape || roll < 86) putIfAir(chunk, x, y, z, blocks.snow);
                    }
                    default -> { }
                }
            }
        }
    }

    private void plant(Chunk chunk, SurfaceBlocks blocks, int x, int y, int z, int biome, int roll) {
        if (Climate.snowy(biome)) {
            putIfAir(chunk, x, y, z, blocks.snow);
            return;
        }
        if (y <= seaLevel) return;
        int plant = switch (biome) {
            case MESA, MESA_PLATEAU_STONE -> roll < 6 ? blocks.deadBush : -1;
            case MUSHROOM_ISLAND -> roll < 11 ? blocks.mushrooms[roll % 2] : -1;
            case MEADOW, FLOWER_FOREST, CHERRY_GROVE -> roll < 23 ? blocks.flowers[roll % blocks.flowers.length]
                    : roll < 46 ? blocks.grass : -1;
            case MANGROVE_SWAMP, SWAMPLAND -> roll < 5 ? blocks.orchid : -1;
            case TAIGA, MEGA_TAIGA, JUNGLE, JUNGLE_EDGE, BAMBOO_JUNGLE -> roll < 17 ? blocks.fern : -1;
            case SAVANNA, SAVANNA_PLATEAU -> roll < 39 ? blocks.grass : -1;
            case FOREST, PLAINS, BIRCH_FOREST, ROOFED_FOREST, EXTREME_HILLS_PLUS_TREES ->
                    roll < 3 ? blocks.flowers[roll] : roll < (biome == PLAINS ? 34 : 16) ? blocks.grass : -1;
            default -> -1;
        };
        if (biome == BAMBOO_JUNGLE && roll < 8) {
            for (int h = 0; h < 4 + roll; h++) {
                if (y + h > chunk.maxY() || chunk.blockStateId(x, y + h, z) != chunk.airStateId()) break;
                chunk.setBlockStateId(x, y + h, z, blocks.bamboo);
            }
        } else if (plant >= 0) putIfAir(chunk, x, y, z, plant);
    }

    private Landscape sample(int x, int z) {
        return Landscape.sample(seed, x, z, seaLevel, Chunk.OVERWORLD_MIN_Y,
                Chunk.OVERWORLD_MIN_Y + Chunk.OVERWORLD_HEIGHT - 1, version);
    }

    private int canopyReach() {
        return version.usesDecorations() ? 3 : CANOPY_RADIUS;
    }

    boolean clearSpawn(int x, int z, int y) {
        if (natural && y >= seaLevel + 57) return false;
        int biome = landscape ? sample(x, z).biome() : biome(seed, x, z, y, seaLevel);
        if (biome == DESERT && plantRoll(x, z) < 4 || biome == BAMBOO_JUNGLE && plantRoll(x, z) < 8) return false;
        if (version.usesForests()) return true; // Forest reserves the actual spawn.
        int reach = canopyReach();
        for (int gx = treeCell(x - reach); gx <= treeCell(x + reach); gx++) {
            for (int gz = treeCell(z - reach); gz <= treeCell(z + reach); gz++) {
                Tree tree = tree(gx, gz);
                if (tree != null && Math.abs(tree.x() - x) <= reach
                        && Math.abs(tree.z() - z) <= reach) return false;
            }
        }
        return true;
    }

    private Tree tree(int gx, int gz) {
        var random = new SplittableRandom(OverworldGenerator.coordinateSeed(seed ^ 0x6D3CF5B9L, gx, gz));
        int x = gx * TREE_SPACING + random.nextInt(1, TREE_SPACING - 1);
        int z = gz * TREE_SPACING + random.nextInt(1, TREE_SPACING - 1);
        var column = landscape ? sample(x, z) : null;
        int ground = landscape ? column.height() : height.applyAsInt(x, z);
        if (natural && ground >= seaLevel + 57) return null;
        if (version.usesCaverns() && Caverns.openingDepth(seed, x, z, seaLevel, ground) > 0) return null;
        int biome = landscape ? column.biome() : biome(seed, x, z, ground, seaLevel);
        if (version.usesClimate()) {
            int density = switch (biome) {
                case JUNGLE, ROOFED_FOREST, MEGA_TAIGA -> 12;
                case FOREST, BIRCH_FOREST, TAIGA, COLD_TAIGA, MANGROVE_SWAMP, GROVE -> 9;
                case JUNGLE_EDGE, BAMBOO_JUNGLE, CHERRY_GROVE, FLOWER_FOREST -> 7;
                case SWAMPLAND, EXTREME_HILLS_PLUS_TREES -> 5;
                case SAVANNA, SAVANNA_PLATEAU, MESA_PLATEAU_STONE -> 2;
                case MEADOW, PLAINS -> 1;
                default -> 0;
            };
            if (random.nextInt(12) >= density) return null;
            Wood wood = switch (biome) {
                case MEGA_TAIGA, TAIGA, COLD_TAIGA, GROVE, EXTREME_HILLS_PLUS_TREES -> Wood.SPRUCE;
                case BIRCH_FOREST -> Wood.BIRCH;
                case ROOFED_FOREST -> Wood.DARK_OAK;
                case JUNGLE, JUNGLE_EDGE, BAMBOO_JUNGLE -> Wood.JUNGLE;
                case SAVANNA, SAVANNA_PLATEAU -> Wood.ACACIA;
                case MANGROVE_SWAMP -> Wood.MANGROVE;
                case CHERRY_GROVE -> Wood.CHERRY;
                case FOREST, FLOWER_FOREST -> random.nextInt(4) == 0 ? Wood.BIRCH : Wood.OAK;
                default -> Wood.OAK;
            };
            int extra = switch (biome) {
                case MEGA_TAIGA, JUNGLE -> random.nextInt(5, 11);
                case COLD_TAIGA, TAIGA, GROVE, ROOFED_FOREST -> 2;
                default -> 0;
            };
            return new Tree(x, ground, z, random.nextInt(4, 7) + extra, wood);
        }
        int density = switch (biome) {
            case VanillaBiomeIds.FOREST -> 9;
            case VanillaBiomeIds.PLAINS -> 1;
            case VanillaBiomeIds.ICE_PLAINS -> landscape ? 1 : 4;
            case VanillaBiomeIds.TAIGA -> 9;
            default -> 0;
        };
        if (random.nextInt(12) >= density) return null;
        boolean spruce = biome == VanillaBiomeIds.ICE_PLAINS || biome == VanillaBiomeIds.TAIGA;
        boolean birch = landscape && biome == VanillaBiomeIds.FOREST && random.nextInt(4) == 0;
        return new Tree(x, ground, z, random.nextInt(4, 7) + (spruce ? 2 : birch ? 1 : 0), spruce ? Wood.SPRUCE : birch ? Wood.BIRCH : Wood.OAK);
    }

    private void placeTree(Chunk chunk, SurfaceBlocks blocks, Tree tree, int startX, int startZ) {
        int x = tree.x() - startX;
        int z = tree.z() - startZ;
        int top = tree.baseY() + tree.height();
        int leaves = blocks.leaves[tree.wood().ordinal()];
        int log = blocks.logs[tree.wood().ordinal()];
        if (local(x) && local(z)) {
            for (int y = tree.baseY() + 1; y <= top; y++) {
                int block = chunk.blockStateId(x, y, z);
                if (block == chunk.airStateId() || blocks.isLeaf(block)) {
                    chunk.setBlockStateId(x, y, z, log);
                }
            }
        }
        if (version.usesDecorations()) {
            crown(chunk, tree, x, z, top, leaves, log);
            return;
        }
        int canopyDepth = tree.wood() == Wood.SPRUCE ? 3 : tree.wood() == Wood.ACACIA ? 1 : 2;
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

    private void crown(Chunk chunk, Tree tree, int x, int z, int top, int leaves, int log) {
        long shape = OverworldGenerator.coordinateSeed(seed ^ 0xA127L, tree.x(), tree.z());
        int direction = (shape & 1) == 0 ? 1 : -1;
        boolean alongX = (shape & 2) == 0;
        int dx = alongX ? direction : 0, dz = alongX ? 0 : direction;
        switch (tree.wood()) {
            case SPRUCE -> {
                int depth = Math.min(8, tree.height() - 2);
                for (int i = 0; i <= depth; i++) {
                    int radius = i < 2 ? 1 : Math.min(3, 1 + i / 2 - (i & 1));
                    disk(chunk, x, top - i, z, radius, leaves);
                }
                putIfAir(chunk, x, top + 1, z, leaves);
            }
            case ACACIA -> {
                putIfAir(chunk, x + dx, top, z + dz, log);
                putIfAir(chunk, x - dx, top - 2, z - dz, log);
                disk(chunk, x + dx, top, z + dz, 2, leaves);
                disk(chunk, x + dx, top + 1, z + dz, 1, leaves);
                disk(chunk, x - dx, top - 2, z - dz, 2, leaves);
                disk(chunk, x - dx, top - 1, z - dz, 1, leaves);
            }
            case CHERRY, DARK_OAK, JUNGLE, MANGROVE -> {
                for (int side = -1; side <= 1; side += 2) {
                    int bx = x + dx * side, bz = z + dz * side;
                    putIfAir(chunk, bx, top - 2, bz, log);
                    disk(chunk, bx, top - 2, bz, 2, leaves);
                }
                disk(chunk, x, top - 1, z, 3, leaves);
                disk(chunk, x, top, z, 3, leaves);
                disk(chunk, x, top + 1, z, 2, leaves);
            }
            case BIRCH, OAK -> {
                int depth = tree.wood() == Wood.BIRCH ? 3 : 2;
                for (int i = depth; i >= 0; i--) disk(chunk, x, top - i, z, i == 0 ? 1 : 2, leaves);
                disk(chunk, x, top + 1, z, 1, leaves);
            }
        }
    }

    private static void disk(Chunk chunk, int x, int y, int z, int radius, int leaves) {
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
            if (dx * dx + dz * dz <= radius * radius + 1) putIfAir(chunk, x + dx, y, z + dz, leaves);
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

    private enum Wood { OAK, SPRUCE, BIRCH, DARK_OAK, JUNGLE, ACACIA, MANGROVE, CHERRY }

    private record Tree(int x, int baseY, int z, int height, Wood wood) {}

    private static final class SurfaceBlocks {
        private final int[] logs, leaves, flowers, mushrooms;
        private final int grass, dandelion, poppy, snow, cactus, deadBush, bamboo, orchid, fern;

        boolean isLeaf(int block) {
            for (int leaf : leaves) if (leaf == block) return true;
            return false;
        }

        SurfaceBlocks(BlockStateRegistry registry, OverworldGenerator.Version version) {
            boolean climate = version.usesClimate();
            int count = climate ? Wood.values().length : version.usesLandscape() ? 3 : 2;
            logs = new int[count];
            leaves = new int[count];
            for (Wood wood : Wood.values()) {
                if (wood.ordinal() >= count) break;
                String name = wood.name().toLowerCase(Locale.ROOT);
                logs[wood.ordinal()] = id(registry, name + "_log");
                leaves[wood.ordinal()] = id(registry, name + "_leaves");
            }
            bamboo = climate ? id(registry, "bamboo") : -1;
            orchid = climate ? id(registry, "blue_orchid") : -1;
            fern = climate ? id(registry, "fern") : -1;
            mushrooms = climate ? new int[]{id(registry, "red_mushroom"), id(registry, "brown_mushroom")} : null;
            grass = id(registry, "short_grass");
            dandelion = id(registry, "dandelion");
            poppy = id(registry, "poppy");
            flowers = climate ? new int[]{dandelion, poppy, id(registry, "allium"), id(registry, "cornflower"),
                    id(registry, "oxeye_daisy"), id(registry, "azure_bluet")} : null;
            snow = id(registry, "snow_layer");
            cactus = id(registry, "cactus");
            deadBush = id(registry, "deadbush");
        }

        private static int id(BlockStateRegistry registry, String block) {
            return registry.stateId(registry.type("minecraft:" + block).defaultState());
        }
    }
}
