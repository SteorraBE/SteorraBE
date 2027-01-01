package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;

import java.util.BitSet;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;
import static com.jaiden.steorra.core.world.generator.OverworldGenerator.*;

/** Replay the same tree in every intersected chunk. Only writes are clipped to the chunk. */
final class Forest {
    static final int REACH = 7;
    private static final int CELL = 5;
    private static final int[] DX = {0, -1, 0, 1}, DZ = {1, 0, -1, 0};
    enum Form {
        OAK, LARGE_OAK, SWAMP_OAK, BIRCH, SPRUCE, PINE, GIANT_SPRUCE, GIANT_PINE,
        DARK_OAK, PALE_OAK, JUNGLE, GIANT_JUNGLE, SHRUB, ACACIA, MANGROVE, CHERRY, AZALEA;

        boolean wide() {
            return this == GIANT_JUNGLE || this == GIANT_SPRUCE || this == GIANT_PINE
                    || this == DARK_OAK || this == PALE_OAK;
        }

        String wood() {
            return switch (this) {
                case LARGE_OAK, SWAMP_OAK, AZALEA -> "oak";
                case PINE, GIANT_PINE, GIANT_SPRUCE -> "spruce";
                case GIANT_JUNGLE, SHRUB -> "jungle";
                default -> name().toLowerCase(Locale.ROOT);
            };
        }
    }

    private record Timber(int trunk, int eastWest, int northSouth, int leaves) {}
    private final EnumMap<Form, Timber> materials = new EnumMap<>(Form.class);
    private final BitSet foliage = new BitSet();
    private final Chunk chunk;
    private final BlockStateRegistry blocks;
    private final long seed;
    private final int sea, startX, startZ;
    private final SurfaceFeatures features;
    private final Version version;
    private Timber wood;
    private Form form;
    private long shape;
    private SplittableRandom random;

    Forest(Chunk chunk, BlockStateRegistry blocks, long seed, int sea, SurfaceFeatures features, Version version) {
        this.version = version;
        this.chunk = chunk;
        this.blocks = blocks;
        this.seed = seed;
        this.sea = sea;
        this.features = features;
        startX = chunk.x() * 16;
        startZ = chunk.z() * 16;
    }

    private int state(String name, Map<String, ?> values) {
        var type = blocks.type("minecraft:" + name);
        return blocks.stateId(values.isEmpty() ? type.defaultState() : type.state(values));
    }

    private Timber timber(Form type) {
        String log = type.wood() + "_log";
        String leaf = type == Form.AZALEA ? "azalea" : type == Form.SHRUB ? "oak" : type.wood();
        int leaves = state(leaf + "_leaves", Map.of());
        foliage.set(leaves);
        return new Timber(state(log, Map.of("pillar_axis", "y")), state(log, Map.of("pillar_axis", "x")),
                state(log, Map.of("pillar_axis", "z")), leaves);
    }

    private Landscape sample(int x, int z) {
        return Landscape.sample(seed, x, z, sea, chunk.minY(), chunk.maxY(), version);
    }

    void generate() {
        for (int gx = Math.floorDiv(startX - REACH, CELL); gx <= Math.floorDiv(startX + 15 + REACH, CELL); gx++) {
            for (int gz = Math.floorDiv(startZ - REACH, CELL); gz <= Math.floorDiv(startZ + 15 + REACH, CELL); gz++) {
                var pick = new SplittableRandom(coordinateSeed(seed ^ 0x374BFAL, gx, gz));
                int x = gx * CELL + pick.nextInt(1, 4), z = gz * CELL + pick.nextInt(1, 4);
                if (x < startX - REACH || x > startX + 15 + REACH || z < startZ - REACH || z > startZ + 15 + REACH
                        || features.nearSpawn(x, z) || features.occupied(x, z)) continue;
                var column = sample(x, z);
                int y = column.height();
                if (y < sea || y + 6 > chunk.maxY()) continue;
                Form type = choose(column.biome(), x, z, pick);
                if (type == null || Caverns.openingDepth(seed, x, z, sea, y) > 0) continue;
                if (steep(x, y, z)) continue;
                if (type.wide() && !supportsSquare(x, y, z)) continue;
                grow(type, x, y, z);
            }
        }
    }

    private boolean steep(int x, int y, int z) {
        return version == Version.CONTINENTS && ContinentalTerrain.steep(x, z, y,
                (wx, wz) -> sample(wx, wz).height());
    }

    private boolean supportsSquare(int x, int y, int z) {
        for (int i = 1; i <= 3; i++) {
            int wx = x + (i & 1), wz = z + (i >> 1);
            int floor = sample(wx, wz).height();
            if (floor < sea || Math.abs(y - floor) > 1 || steep(wx, floor, wz) || features.occupied(wx, wz)
                    || Caverns.openingDepth(seed, wx, wz, sea, floor) > 0) return false;
        }
        return true;
    }

    private Form choose(int biome, int x, int z, SplittableRandom pick) {
        int density = switch (biome) {
            case JUNGLE, ROOFED_FOREST -> 100;
            case FOREST, BIRCH_FOREST, TAIGA, COLD_TAIGA, MEGA_TAIGA -> 86;
            case MANGROVE_SWAMP, GROVE, CHERRY_GROVE, FLOWER_FOREST -> 65;
            case BAMBOO_JUNGLE, JUNGLE_EDGE, EXTREME_HILLS_PLUS_TREES -> 42;
            case SWAMPLAND -> 32;
            case SAVANNA, SAVANNA_PLATEAU, MESA_PLATEAU_STONE -> 15;
            case PLAINS, MEADOW -> 4;
            default -> 0;
        };
        if (density == 0 || pick.nextInt(100) >= density + density * .35 * valueNoise(seed ^ 9182, x, z, 38))
            return null;
        int roll = pick.nextInt(100);
        return switch (biome) {
            case MEGA_TAIGA -> roll < 24 ? Form.GIANT_SPRUCE : roll < 47 ? Form.GIANT_PINE : Form.SPRUCE;
            case GROVE, TAIGA, COLD_TAIGA, EXTREME_HILLS_PLUS_TREES -> roll < 30 ? Form.PINE : Form.SPRUCE;
            case BIRCH_FOREST -> Form.BIRCH;
            case ROOFED_FOREST -> valueNoise(seed ^ 12412, x, z, 70) > .56 ? Form.PALE_OAK
                    : roll < 80 ? Form.DARK_OAK : roll < 90 ? Form.OAK : Form.BIRCH;
            case SWAMPLAND -> Form.SWAMP_OAK;
            case MANGROVE_SWAMP -> Form.MANGROVE;
            case CHERRY_GROVE -> Form.CHERRY;
            case JUNGLE, JUNGLE_EDGE, BAMBOO_JUNGLE -> roll < 27 ? Form.SHRUB
                    : biome == JUNGLE && roll >= 76 ? Form.GIANT_JUNGLE : Form.JUNGLE;
            case SAVANNA, SAVANNA_PLATEAU -> roll < 85 ? Form.ACACIA : Form.OAK;
            case FOREST, FLOWER_FOREST -> roll < 3 ? Form.AZALEA : roll < 28 ? Form.BIRCH
                    : roll < 42 ? Form.LARGE_OAK : Form.OAK;
            default -> roll < 12 ? Form.LARGE_OAK : Form.OAK;
        };
    }

    void grow(Form type, int x, int ground, int z) {
        form = type;
        wood = materials.computeIfAbsent(type, this::timber);
        shape = coordinateSeed(seed ^ 0xB472L, x, z);
        random = new SplittableRandom(shape);
        int height = switch (type) {
            case GIANT_JUNGLE -> random.nextInt(15, 31);
            case GIANT_PINE, GIANT_SPRUCE -> random.nextInt(13, 28);
            case SPRUCE, PINE -> random.nextInt(6, 13);
            case JUNGLE, LARGE_OAK -> random.nextInt(8, 14);
            case MANGROVE -> random.nextInt(7, 13);
            case BIRCH -> random.nextInt(5, 8) + (random.nextInt(6) == 0 ? 4 : 0);
            case DARK_OAK, PALE_OAK, CHERRY -> random.nextInt(6, 10);
            case SHRUB -> 1;
            default -> random.nextInt(4, 7);
        };
        int top = ground + height;
        if (top + 3 > chunk.maxY()) return;
        int direction = random.nextInt(4);
        if (type == Form.MANGROVE) roots(x, ground, z);
        int width = type.wide() ? 2 : 1;
        for (int dx = 0; dx < width; dx++) for (int dz = 0; dz < width; dz++) {
            int base = type == Form.MANGROVE ? ground + 3 : type.wide() ? ground : ground + 1;
            for (int y = base; y <= top; y++) place(x + dx, y, z + dz, wood.trunk, true);
        }
        switch (type) {
            case OAK, BIRCH -> {
                layer(x, top - 2, z, 2, false);
                layer(x, top - 1, z, 2, false);
                layer(x, top, z, 1, false);
                layer(x, top + 1, z, 1, false);
            }
            case SHRUB -> dome(x, top, z, 2);
            case SWAMP_OAK -> {
                layer(x, top - 2, z, 3, false);
                dome(x, top, z, 3);
            }
            case SPRUCE, PINE, GIANT_PINE, GIANT_SPRUCE -> conifer(x, top, z, height);
            case DARK_OAK, PALE_OAK -> {
                for (int i = 0; i < 4; i++) {
                    int bx = x + (DX[i] > 0 ? 1 : 0), bz = z + (DZ[i] > 0 ? 1 : 0);
                    branch(bx, top - 2, bz, i, 1, 0, 2);
                }
                layer(x, top - 1, z, 3, true);
                layer(x, top, z, 3, true);
                layer(x, top + 1, z, 2, true);
            }
            case ACACIA -> {
                branch(x, top, z, direction, random.nextInt(2, 5), 2, 0);
                branch(x, top - 2, z, (direction + 2) % 4, 2, 1, 0);
            }
            case CHERRY, LARGE_OAK, MANGROVE, AZALEA -> {
                int arms = type == Form.AZALEA ? 1 : random.nextInt(2, 5);
                for (int i = 0; i < arms; i++) {
                    int d = (direction + (i == 1 ? 2 : i == 2 ? 1 : i)) % 4;
                    int length = type == Form.AZALEA ? 1 : random.nextInt(2, 4);
                    branch(x, top - random.nextInt(2, 4), z, d, length, 2, type == Form.CHERRY ? 3 : 2);
                }
                dome(x, top + 1, z, type == Form.AZALEA ? 2 : 3);
            }
            case JUNGLE, GIANT_JUNGLE -> {
                if (type.wide()) {
                    for (int y = top - 4; y > ground + height / 2; y -= random.nextInt(3, 6)) {
                        branch(x, y, z, direction, 4, 1, 2);
                        direction = (direction + 1) % 4;
                    }
                }
                layer(x, top - 1, z, type.wide() ? 4 : 2, type.wide());
                layer(x, top, z, 3, type.wide());
                layer(x, top + 1, z, 2, type.wide());
            }
        }
    }

    private void conifer(int x, int top, int z, int height) {
        boolean pine = form == Form.PINE || form == Form.GIANT_PINE;
        boolean giant = form.wide();
        int depth = pine ? (giant ? 7 : 4) : Math.min(height - 3, giant ? 16 : 9);
        int max = giant ? 4 : 2;
        for (int i = depth; i >= 0; i--) {
            int radius = Math.min(max, 1 + i * max / depth);
            if (!pine && i % 3 == 1) radius--;
            layer(x, top - i, z, Math.max(1, radius), giant);
        }
        layer(x, top + 1, z, 0, giant);
        if (pine) layer(x, top + 2, z, 0, false);
    }

    private void roots(int x, int ground, int z) {
        int root = state("mangrove_roots", Map.of());
        for (int i = 1; i <= 3; i++) place(x, ground + i, z, root, true);
        for (int d = 0; d < 4; d++) {
            int span = random.nextInt(2, 4);
            int y = ground + 4;
            for (int step = 1; step <= span; step++) {
                int bx = x + DX[d] * step, bz = z + DZ[d] * step;
                place(bx, y, bz, root, true);
                if (step < span) {
                    place(bx, --y, bz, root, true);
                } else {
                    int floor = Math.max(ground - 6, sample(bx, bz).height());
                    while (--y > floor) place(bx, y, bz, root, true);
                }
            }
        }
    }

    private void branch(int x, int y, int z, int d, int length, int rise, int radius) {
        int axis = DX[d] == 0 ? wood.northSouth : wood.eastWest;
        int base = y;
        for (int step = 1; step <= length; step++) {
            x += DX[d];
            z += DZ[d];
            place(x, y, z, axis, true);
            while (y < base + step * rise / length) place(x, ++y, z, wood.trunk, true);
        }
        if (radius == 0) {
            layer(x, y, z, 3, false);
            layer(x, y + 1, z, 1, false);
        } else dome(x, y, z, radius);
    }

    private void dome(int x, int y, int z, int radius) {
        layer(x, y - 1, z, radius, false);
        layer(x, y, z, radius, false);
        layer(x, y + 1, z, radius - 1, false);
    }

    private void layer(int x, int y, int z, int radius, boolean wide) {
        int extra = wide ? 1 : 0;
        for (int dx = -radius; dx <= radius + extra; dx++) for (int dz = -radius; dz <= radius + extra; dz++) {
            int a = Math.max(-dx, dx - extra), b = Math.max(-dz, dz - extra);
            int wx = x + dx, wz = z + dz;
            long bits = coordinateSeed(shape + y, wx, wz);
            if (radius > 0 && a == radius && b == radius && (radius > 2 || (bits & 1) == 0)) continue;
            if (a * a + b * b > radius * radius + 2 + (bits & 1)) continue;
            int leaf = form == Form.AZALEA && (bits & 3) == 0
                    ? state("azalea_leaves_flowered", Map.of()) : wood.leaves;
            foliage.set(leaf);
            if (!place(wx, y, wz, leaf, false)) continue;
            if (a == radius || b == radius) {
                int inward = a > b ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
                hang(wx, y, wz, bits, inward);
            }
        }
    }

    private void hang(int x, int y, int z, long bits, int inward) {
        if ((bits & 7) != 0) return;
        if (form == Form.MANGROVE && (bits & 8) == 0) {
            pendant(x, y - 1, z, state("mangrove_propagule", Map.of("hanging", true, "propagule_stage", 4)));
            return;
        }
        if (form == Form.CHERRY) {
            place(x, y - 1, z, wood.leaves, false);
            return;
        }
        boolean moss = form == Form.PALE_OAK;
        if (!moss && form != Form.MANGROVE && form != Form.JUNGLE
                && form != Form.GIANT_JUNGLE && form != Form.SWAMP_OAK) return;
        int length = 1 + (int) ((bits >>> 4) & 3);
        for (int i = 1; i <= length; i++) {
            int block = moss ? state("pale_hanging_moss", Map.of("tip", i == length))
                    : state("vine", Map.of("vine_direction_bits", 1 << inward));
            if (!pendant(x, y - i, z, block)) break;
        }
    }

    private boolean pendant(int x, int y, int z, int id) {
        foliage.set(id);
        return place(x, y, z, id, false);
    }

    private boolean place(int x, int y, int z, int id, boolean solid) {
        int lx = x - startX, lz = z - startZ;
        if (lx < 0 || lx >= 16 || lz < 0 || lz >= 16 || y < chunk.minY() || y > chunk.maxY()) return false;
        int current = chunk.blockStateId(lx, y, lz);
        if (current != chunk.airStateId() && !(solid && foliage.get(current))) return false;
        chunk.setBlockStateId(lx, y, lz, id);
        return true;
    }
}
