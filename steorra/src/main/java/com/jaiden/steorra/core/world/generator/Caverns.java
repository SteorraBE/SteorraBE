package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;
import static com.jaiden.steorra.core.world.generator.OverworldGenerator.*;

final class Caverns {
    private static final int STEP = 12;
    private static final int WATER_FLOOR = OverworldUnderground.LAVA_LEVEL + 1;
    private static final int DRY = Integer.MIN_VALUE;
    private final long seed;
    private final Chunk chunk;
    private final int[][] heights;
    private final int sea, startX, startZ, stone, deep, air, water;
    private final int moss, carpet, azalea, roots, blossom, dripstone;
    private final int[][] points = new int[2][3];
    private boolean entrance;

    Caverns(GenerationContext context, Chunk chunk, int[][] heights, int sea, int stone, int deep) {
        this.chunk = chunk;
        this.heights = heights;
        this.sea = sea;
        this.stone = stone;
        this.deep = deep;
        seed = context.seed();
        startX = chunk.x() * 16;
        startZ = chunk.z() * 16;
        air = chunk.airStateId();
        var blocks = context.blockStates();
        water = id(blocks, "water");
        moss = id(blocks, "moss_block");
        carpet = id(blocks, "moss_carpet");
        azalea = id(blocks, "azalea");
        roots = id(blocks, "hanging_roots");
        blossom = id(blocks, "spore_blossom");
        dripstone = id(blocks, "dripstone_block");
        for (var state : blocks.type("minecraft:pointed_dripstone").states()) {
            int part = switch (state.get("dripstone_thickness").toString()) {
                case "tip" -> 0;
                case "frustum" -> 1;
                case "base" -> 2;
                default -> -1;
            };
            if (part >= 0) points[Boolean.TRUE.equals(state.get("hanging")) ? 1 : 0][part] = blocks.stateId(state);
        }
    }

    private static int id(BlockStateRegistry blocks, String block) {
        return blocks.stateId(blocks.type("minecraft:" + block).defaultState());
    }

    boolean hasEntrance() { return entrance; }

    static int openingDepth(long seed, int x, int z, int sea, int height) {
        if (height < sea + 6) return 0;
        double zone = valueNoise(seed ^ 0x8ABC43L, x, z, 105);
        if (zone > .39) {
            double fault = Math.abs(valueNoise(seed ^ 0x83BF31L, x, z, 74)
                    + .085 * valueNoise(seed ^ 0x919EL, x, z, 21));
            double width = Math.min(.065, (zone - .39) * .42);
            if (fault < width) return 18 + (int) (34 * (1 - fault / width));
        }
        if (zone < -.34) {
            double sink = valueNoise(seed ^ 0x54E61L, x, z, 22);
            if (sink > .68) return 9 + (int) ((sink - .68) * 64);
        }
        return 0;
    }

    private int table(int x, int z) {
        double wet = valueNoise(seed ^ 0xDE541L, x, z, 84);
        if (wet < .17) return DRY;
        return sea - (wet > .57 ? 31 : wet > .36 ? 52 : 76);
    }

    private boolean boundary(int x, int z, int level) {
        if (level == DRY) return false;
        return table(x - 1, z) != level || table(x + 1, z) != level
                || table(x, z - 1) != level || table(x, z + 1) != level;
    }

    void carve() {
        var samples = new Samples();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int wx = startX + x, wz = startZ + z;
            int height = heights[x][z];
            int depth = openingDepth(seed, wx, wz, sea, height);
            int bottom = chunk.minY() + 2;
            if (depth > 0) {
                entrance = true;
                for (int y = height; y > Math.max(bottom, height - depth); y--) chunk.setBlockStateId(x, y, z, air);
            }
            if (height >= sea + 6 && valueNoise(seed ^ 0x8ABC43L, wx, wz, 105) < -.23) {
                double sink = valueNoise(seed ^ 0x54E61L, wx, wz, 22);
                if (sink > .27) {
                    int center = height - 17 - (int) (5 * valueNoise(seed ^ 0x3CE1L, wx, wz, 35));
                    int radius = (int) ((sink - .27) * 16);
                    for (int y = Math.max(bottom, center - radius); y <= Math.min(height - 8, center + radius); y++)
                        chunk.setBlockStateId(x, y, z, air);
                }
            }
            int top = Math.min(height - 8, sea + 48);
            if (top < bottom) continue;
            int level = table(wx, wz);
            boolean boundary = boundary(wx, wz, level);
            int layer = Math.floorDiv(bottom, STEP);
            var low = samples.lower;
            var high = samples.upper;
            samples.column(x, z, layer, low);
            while (layer * STEP <= top) {
                samples.column(x, z, layer + 1, high);
                int base = layer * STEP;
                for (int y = Math.max(bottom, base); y <= Math.min(top, base + STEP - 1); y++) {
                    double t = (y - base) / (double) STEP;
                    t = t * t * (3 - 2 * t);
                    boolean flooded = y <= level && y >= WATER_FLOOR;
                    boolean hollow = low.open(high, t);
                    if (!hollow && !flooded) continue;
                    int current = chunk.blockStateId(x, y, z);
                    if (flooded && (boundary || y == WATER_FLOOR)) {
                        if (current == air) chunk.setBlockStateId(x, y, z, y < 0 ? deep : stone);
                    } else if ((hollow && (current == stone || current == deep)) || (flooded && current == air)) {
                        chunk.setBlockStateId(x, y, z, flooded ? water : air);
                    }
                }
                var previous = low;
                low = high;
                high = previous;
                layer++;
            }
        }
    }

    private final class Samples {
        private final int first = Math.floorDiv(chunk.minY() + 2, STEP);
        private final Slice[] lattice = new Slice[(Math.floorDiv(Math.min(chunk.maxY(), sea + 48), STEP) - first + 2) * 25];

        private final Slice lower = new Slice(), upper = new Slice(), north = new Slice(), south = new Slice();

        void column(int x, int z, int layer, Slice result) {
            int gx = x >> 2, gz = z >> 2;
            double u = (x & 3) * .25, v = (z & 3) * .25;
            north.mix(node(gx, gz, layer), node(gx + 1, gz, layer), u);
            south.mix(node(gx, gz + 1, layer), node(gx + 1, gz + 1, layer), u);
            result.mix(north, south, v);
        }

        private Slice node(int x, int z, int layer) {
            int index = (layer - first) * 25 + z * 5 + x;
            if (lattice[index] == null) lattice[index] = slice(startX + x * 4, startZ + z * 4, layer);
            return lattice[index];
        }
    }

    private Slice slice(int x, int z, int layer) {
        long key = seed ^ 0xD1B54A32D192ED03L * layer;
        return new Slice(valueNoise(key ^ 0x7331L, x, z, 34),
                valueNoise(key ^ 0xC83FL, x, z, 24), valueNoise(key ^ 0x113AL, x, z, 24),
                valueNoise(key ^ 0xA6E7L, x, z, 13), valueNoise(key ^ 0xD792L, x, z, 13));
    }

    private static final class Slice {
        private double chamber, a, b, c, d;

        Slice() {}

        Slice(double chamber, double a, double b, double c, double d) {
            this.chamber = chamber;
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
        }

        void mix(Slice left, Slice right, double t) {
            chamber = left.chamber + (right.chamber - left.chamber) * t;
            a = left.a + (right.a - left.a) * t;
            b = left.b + (right.b - left.b) * t;
            c = left.c + (right.c - left.c) * t;
            d = left.d + (right.d - left.d) * t;
        }

        boolean open(Slice next, double t) {
            if (chamber + t * (next.chamber - chamber) > .52) return true;
            double u = a + t * (next.a - a), v = b + t * (next.b - b);
            if (u * u + v * v < .021) return true;
            double p = c + t * (next.c - c), q = d + t * (next.d - d);
            return p * p + q * q < .009;
        }
    }

    void decorate() {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int wx = startX + x, wz = startZ + z;
            double humidity = valueNoise(seed ^ 0x6ED19L, wx, wz, 95);
            int biome = humidity > .24 ? LUSH_CAVES : humidity < -.24 ? DRIPSTONE_CAVES : -1;
            if (biome == -1) continue;
            int center = sea - 52 + (int) Math.round(24 * valueNoise(seed ^ 0x519ACL, wx, wz, 73));
            int radius = (int) (14 + 24 * Math.abs(humidity));
            int min = Math.max(chunk.minY() + 4, center - radius);
            int max = Math.min(heights[x][z] - 9, center + radius);
            for (int y = min; y <= max; y++) {
                chunk.subChunk(y >> 4).setBiomeId(x, y & 15, z, biome);
                if (chunk.blockStateId(x, y, z) != air) continue;
                boolean floor = rock(x, y - 1, z);
                if (!floor && !rock(x, y + 1, z)) continue;
                int step = floor ? 1 : -1;
                int roll = (int) (coordinateSeed(seed ^ (y * 0x7A193BL), wx, wz) & 63);
                if (biome == LUSH_CAVES) {
                    chunk.setBlockStateId(x, y - step, z, moss);
                    if (roll < 16) chunk.setBlockStateId(x, y, z, floor
                            ? roll < 3 ? azalea : carpet : roll < 2 ? blossom : roots);
                } else if (roll < 22) {
                    chunk.setBlockStateId(x, y - step, z, dripstone);
                    if (roll < 9) spike(x, y, z, step, 1 + roll % 3);
                }
            }
        }
    }

    private boolean rock(int x, int y, int z) {
        int block = chunk.blockStateId(x, y, z);
        return block == stone || block == deep;
    }

    private void spike(int x, int y, int z, int step, int length) {
        int free = 0;
        while (free <= length && chunk.blockStateId(x, y + step * free, z) == air) free++;
        length = Math.min(length, free - 1);
        for (int i = 0; i < length; i++) {
            chunk.setBlockStateId(x, y + step * i, z, points[step < 0 ? 1 : 0][length - i - 1]);
        }
    }
}
