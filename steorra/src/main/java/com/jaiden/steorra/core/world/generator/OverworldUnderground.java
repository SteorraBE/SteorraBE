package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.chunk.SubChunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import java.util.SplittableRandom;

final class OverworldUnderground {
    private static final int CAVE_GRID = 48;
    private static final int TUNNEL_STEPS = 34;
    private static final double TUNNEL_STEP = 1.7;
    private static final int CAVE_REACH = (int) Math.ceil(TUNNEL_STEPS * TUNNEL_STEP + 7);
    private static final int CAVE_ROOF_DEPTH = OverworldGenerator.TOPSOIL_DEPTH + 4;
    static final int LAVA_LEVEL = -48;
    private static final int LAST_COLUMN = SubChunk.SIZE - 1;

    private final Chunk chunk;
    private final int[][] heights;
    private final int stone;
    private final int deepslate;
    private final int startX;
    private final int startZ;

    OverworldUnderground(Chunk chunk, int[][] heights, int stone, int deepslate) {
        this.chunk = chunk;
        this.heights = heights;
        this.stone = stone;
        this.deepslate = deepslate;
        startX = chunk.x() * SubChunk.SIZE;
        startZ = chunk.z() * SubChunk.SIZE;
    }

    void generate(GenerationContext context, int seaLevel, boolean lavaPools, boolean frontier, Caverns caves, int[][] biomes) {
        if (frontier) carveCaves(context.seed() ^ 0x3a6e9eL, seaLevel - 10);
        carveCaves(context.seed(), seaLevel);
        if (caves != null) caves.carve();
        var registry = context.blockStates();
        if (lavaPools && chunk.minY() + 2 <= LAVA_LEVEL) {
            fillDeepCaves(registry.stateId(registry.type("minecraft:lava").defaultState()));
        }
        if (biomes != null) {
            new RockLayers(context, chunk, stone, deepslate).generate(heights, biomes);
            return;
        }
        var coal = ore(registry, "coal_ore", 0x32840319L, 7, -12, 112, 2.0, false);
        var iron = ore(registry, "iron_ore", 0x418BFFE5L, 6, -44, 72, 1.6, false);
        Ore[] extra = frontier ? new Ore[]{
                ore(registry, "copper_ore", 0x891aL, 6, -16, 108, 1.8, false),
                ore(registry, "gold_ore", 0xb8c3L, 3, -60, 34, 1.4, false),
                ore(registry, "lapis_ore", 0x33ceL, 2, -48, 48, 1.2, false),
                ore(registry, "redstone_ore", 0x432cL, 4, -61, 12, 1.6, true),
                ore(registry, "emerald_ore", 0xfbc2L, 2, 82, 166, 1.0, false)
        } : new Ore[0];
        var diamond = ore(registry, "diamond_ore", 0x57E738F1L, 1, -61, -13, 1.1, true);

        for (int cx = chunk.x() - 1; cx <= chunk.x() + 1; cx++) {
            for (int cz = chunk.z() - 1; cz <= chunk.z() + 1; cz++) {
                placeOre(context.seed(), cx, cz, coal);
                placeOre(context.seed(), cx, cz, iron);
                placeOre(context.seed(), cx, cz, diamond);
                for (Ore ore : extra) placeOre(context.seed(), cx, cz, ore);
            }
        }
    }

    private void fillDeepCaves(int lava) {
        for (int x = 0; x < SubChunk.SIZE; x++) {
            for (int z = 0; z < SubChunk.SIZE; z++) {
                int top = Math.min(LAVA_LEVEL, heights[x][z] - CAVE_ROOF_DEPTH);
                for (int y = chunk.minY() + 2; y <= top; y++) {
                    if (chunk.blockStateId(x, y, z) == chunk.airStateId()) chunk.setBlockStateId(x, y, z, lava);
                }
            }
        }
    }

    private void carveCaves(long seed, int seaLevel) {
        int lowerGridX = Math.floorDiv(startX - CAVE_REACH, CAVE_GRID);
        int upperGridX = Math.floorDiv(startX + LAST_COLUMN + CAVE_REACH, CAVE_GRID);
        int lowerGridZ = Math.floorDiv(startZ - CAVE_REACH, CAVE_GRID);
        int upperGridZ = Math.floorDiv(startZ + LAST_COLUMN + CAVE_REACH, CAVE_GRID);
        for (int gx = lowerGridX; gx <= upperGridX; gx++) {
            for (int gz = lowerGridZ; gz <= upperGridZ; gz++) {
                var random = new SplittableRandom(OverworldGenerator.coordinateSeed(seed ^ 0x946C2211L, gx, gz));
                int deepY = chunk.minY() + random.nextInt(15, 43);
                int shallowY = Math.max(deepY + 12, seaLevel - random.nextInt(18, 46));
                tunnel(random, gx, gz, deepY);
                tunnel(random, gx, gz, shallowY);
            }
        }
    }

    private void tunnel(SplittableRandom random, int gx, int gz, double y) {
        double x = gx * CAVE_GRID + random.nextDouble(CAVE_GRID);
        double z = gz * CAVE_GRID + random.nextDouble(CAVE_GRID);
        double heading = random.nextDouble(2 * Math.PI);
        double slope = random.nextDouble(-0.55, 0.55);
        double width = random.nextDouble(0.85, 1.25);
        int room = random.nextInt(TUNNEL_STEPS);
        int air = chunk.airStateId();
        for (int step = 0; step < TUNNEL_STEPS; step++) {
            double radius = width * (1.55 + 1.25 * StrictMath.sin(Math.PI * step / TUNNEL_STEPS));
            replaceRock(x, y, z, radius, radius * 0.8, radius, CAVE_ROOF_DEPTH, air, air);
            if (step == room) replaceRock(x, y, z, 6.5, 3.8, 5.3, CAVE_ROOF_DEPTH, air, air);
            heading += random.nextDouble(-0.24, 0.24);
            slope = Math.clamp(slope + random.nextDouble(-0.24, 0.24), -0.7, 0.7);
            x += StrictMath.cos(heading) * TUNNEL_STEP;
            z += StrictMath.sin(heading) * TUNNEL_STEP;
            y += slope;
        }
    }

    private void placeOre(long seed, int cx, int cz, Ore ore) {
        var random = new SplittableRandom(OverworldGenerator.coordinateSeed(seed ^ ore.salt(), cx, cz));
        for (int vein = 0; vein < ore.attempts(); vein++) {
            double x = cx * SubChunk.SIZE + random.nextDouble(SubChunk.SIZE);
            double z = cz * SubChunk.SIZE + random.nextDouble(SubChunk.SIZE);
            int first = random.nextInt(ore.minY(), ore.maxY() + 1);
            int second = random.nextInt(ore.minY(), ore.maxY() + 1);
            int y = ore.biasDown() ? Math.min(first, second) : (first + second) / 2;
            double radius = ore.radius() + random.nextDouble(0.6);
            replaceRock(x, y, z, radius, radius * 0.65, radius * 0.85,
                    OverworldGenerator.TOPSOIL_DEPTH, ore.stoneState(), ore.deepslateState());
        }
    }

    private void replaceRock(double x, double y, double z, double rx, double ry, double rz,
                             int roofDepth, int stoneReplacement, int deepReplacement) {
        int minX = Math.max(0, (int) Math.ceil(x - rx) - startX);
        int maxX = Math.min(LAST_COLUMN, (int) Math.floor(x + rx) - startX);
        int minZ = Math.max(0, (int) Math.ceil(z - rz) - startZ);
        int maxZ = Math.min(LAST_COLUMN, (int) Math.floor(z + rz) - startZ);
        int minY = Math.max(chunk.minY() + 2, (int) Math.ceil(y - ry));
        int maxY = Math.min(chunk.maxY(), (int) Math.floor(y + ry));
        for (int bx = minX; bx <= maxX; bx++) {
            double dx = (startX + bx - x) / rx;
            for (int bz = minZ; bz <= maxZ; bz++) {
                double dz = (startZ + bz - z) / rz;
                double horizontal = dx * dx + dz * dz;
                if (horizontal > 1) continue;
                int top = Math.min(maxY, heights[bx][bz] - roofDepth);
                for (int by = minY; by <= top; by++) {
                    double dy = (by - y) / ry;
                    if (horizontal + dy * dy > 1) continue;
                    int current = chunk.blockStateId(bx, by, bz);
                    if (current == stone) chunk.setBlockStateId(bx, by, bz, stoneReplacement);
                    else if (current == deepslate) chunk.setBlockStateId(bx, by, bz, deepReplacement);
                }
            }
        }
    }

    private static Ore ore(BlockStateRegistry registry, String type, long salt, int attempts,
                           int minY, int maxY, double radius, boolean biasDown) {
        int stone = registry.stateId(registry.type("minecraft:" + type).defaultState());
        int deepslate = registry.stateId(registry.type("minecraft:deepslate_" + type).defaultState());
        return new Ore(salt, attempts, minY, maxY, radius, biasDown, stone, deepslate);
    }

    private record Ore(long salt, int attempts, int minY, int maxY, double radius, boolean biasDown,
                       int stoneState, int deepslateState) {}
}
