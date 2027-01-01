package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class RidgeTerrainTest {
    private static final OverworldGenerator.Version VERSION = OverworldGenerator.Version.RIDGES;

    @ParameterizedTest
    @EnumSource(value = OverworldGenerator.Version.class, names = {"RIDGES", "CONTINENTS"})
    void reachesEverySurfaceBiomeAndBothElevationExtremes(OverworldGenerator.Version version) throws Exception {
        var missing = new HashSet<Integer>();
        for (var field : VanillaBiomeIds.class.getFields()) missing.add(field.getInt(null));
        missing.removeAll(java.util.List.of(VanillaBiomeIds.NETHER, VanillaBiomeIds.END,
                VanillaBiomeIds.LUSH_CAVES, VanillaBiomeIds.DRIPSTONE_CAVES));
        int highest = -64, lowest = 319;
        for (long seed : new long[]{0, 42, -92482153L}) {
            for (int x = -8192; x < 8192; x += 64) for (int z = -8192; z < 8192; z += 64) {
                var column = Landscape.sample(seed, x, z, 63, -64, 319, version);
                missing.remove(column.biome());
                highest = Math.max(highest, column.height());
                lowest = Math.min(lowest, column.height());
            }
        }
        System.out.println(version + " elevation range " + lowest + " through " + highest);
        assertTrue(missing.isEmpty(), missing.toString());
        assertTrue(highest > 185 && lowest < 30);
    }

    @ParameterizedTest
    @EnumSource(value = OverworldGenerator.Version.class, names = {"RIDGES", "CONTINENTS"})
    void chunkEdgesHaveComparableSlopesToTheirImmediateNeighbors(OverworldGenerator.Version version) {
        long edge = 0, adjacent = 0;
        for (long seed : new long[]{0, 42, -92482153L}) {
            for (int i = -4096; i < 4096; i++) {
                int boundary = i * 16;
                int cross = i * 37;
                for (boolean alongX : new boolean[]{false, true}) {
                    int previous = height(version, seed, boundary - 2, cross, alongX);
                    int left = height(version, seed, boundary - 1, cross, alongX);
                    int right = height(version, seed, boundary, cross, alongX);
                    int next = height(version, seed, boundary + 1, cross, alongX);
                    edge += Math.abs(left - right);
                    adjacent += Math.abs(left - previous) + Math.abs(next - right);
                }
            }
        }
        assertTrue(adjacent > 0);
        assertEquals(1.0, 2.0 * edge / adjacent, .10);
    }

    private static int height(OverworldGenerator.Version version, long seed, int axis, int cross, boolean alongX) {
        return Landscape.sample(seed, alongX ? axis : cross, alongX ? cross : axis, 63, -64, 319, version).height();
    }

    @Test void continentalCliffUsesRockOnBothSidesOfNegativeChunkBoundary() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.CONTINENTS);
        var context = new GenerationContext(WorldSettings.overworld("continents", 45, 1,
                generator.spawnNear(45, 0, 0)), blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        for (int x : new int[]{-48, -49}) {
            var column = ContinentalTerrain.sample(45, x, 80, 63, -64, 319);
            assertEquals(VanillaBiomeIds.MEADOW, column.biome());
            var chunk = Chunk.overworld(x >> 4, 5, air, 1);
            generator.generate(context, chunk);
            String top = chunk.blockState(x & 15, column.height(), 0, blocks).identifier();
            assertTrue(top.equals("minecraft:stone") || top.equals("minecraft:gravel"), top);
            assertEquals(air, chunk.blockStateId(x & 15, column.height() + 1, 0));
        }
    }

    @Test void continentalValleysSeparateRiversFromPeaks() {
        int rivers = 0, peaks = 0, overhangs = 0, samples = 0;
        for (int x = -4096; x < 4096; x += 32) for (int z = -4096; z < 4096; z += 32) {
            var column = ContinentalTerrain.sample(45, x, z, 63, -64, 319);
            if (column.biome() == VanillaBiomeIds.RIVER || column.biome() == VanillaBiomeIds.FROZEN_RIVER) {
                assertTrue(column.height() < 63);
                rivers++;
            }
            if (column.height() >= 130) peaks++;
            if (column.gaps() != 0) overhangs++;
            samples++;
        }
        assertTrue(rivers > samples * .03 && rivers < samples * .11);
        assertTrue(peaks > samples * .01);
        assertTrue(overhangs > 0);
    }

    @Test void bedrockTapersAndDeepRockTransitionsAcrossZero() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, VERSION);
        var context = new GenerationContext(WorldSettings.overworld("ridges", 7, 1, generator.spawnNear(7, 0, 0)), blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        int bedrock = blocks.stateId(blocks.type("minecraft:bedrock").defaultState());
        int deep = blocks.stateId(blocks.type("minecraft:deepslate").defaultState());
        int stone = blocks.stateId(blocks.type("minecraft:stone").defaultState());
        int[] floor = new int[6];
        int mixedStone = 0, mixedDeep = 0;
        for (int cx = -2; cx < 2; cx++) {
            var chunk = Chunk.overworld(cx, -1, air, 1);
            generator.generate(context, chunk);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                for (int i = 0; i < floor.length; i++)
                    if (chunk.blockStateId(x, -64 + i, z) == bedrock) floor[i]++;
                if (chunk.blockStateId(x, 4, z) == stone) mixedStone++;
                if (chunk.blockStateId(x, 4, z) == deep) mixedDeep++;
                assertNotEquals(stone, chunk.blockStateId(x, -1, z));
                assertNotEquals(deep, chunk.blockStateId(x, 8, z));
            }
        }
        assertEquals(1024, floor[0]);
        assertEquals(0, floor[5]);
        for (int i = 1; i < floor.length; i++) assertTrue(floor[i] < floor[i - 1]);
        assertTrue(mixedStone > 100 && mixedDeep > 100);
    }

    @Test void frozenOceansAndBadlandsUseTheirOwnMaterials() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, VERSION);
        var ctx = new GenerationContext(WorldSettings.overworld("bands", 0, 1, generator.spawnNear(0, 0, 0)), blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        int packed = blocks.stateId(blocks.type("minecraft:packed_ice").defaultState());
        boolean ice = false, mesa = false;
        for (int x = -4096; x <= 4096 && !(ice && mesa); x += 16) for (int z = -4096; z <= 4096; z += 16) {
            var column = Landscape.sample(0, x, z, 63, -64, 319, VERSION);
            boolean frozen = column.biome() == VanillaBiomeIds.DEEP_FROZEN_OCEAN;
            boolean badlands = Climate.badlands(column.biome()) && column.height() > 79;
            if ((!frozen || ice) && (!badlands || mesa)) continue;
            var chunk = Chunk.overworld(x >> 4, z >> 4, air, 1);
            generator.generate(ctx, chunk);
            for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
                if (frozen && chunk.blockStateId(i, 64, j) == packed) ice = true;
                if (badlands && chunk.blockState(i, column.height() - 8, j, blocks).identifier().endsWith("terracotta"))
                    mesa = true;
            }
        }
        assertTrue(ice && mesa);
    }
}
