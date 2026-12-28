package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.world.DiskWorldProvider;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class StructuresTest {
    private static final WorldSettings SETTINGS = WorldSettings.overworld("structures", 0, 1, new BlockPosition(0, 81, 0));

    private List<Structures.Site> sites() {
        return List.of(
                Structures.locate(SETTINGS, 63, -1, -3, false),
                Structures.locate(SETTINGS, 63, -2, 0, false),
                Structures.locate(SETTINGS, 63, -4, 0, false),
                Structures.locate(SETTINGS, 63, 0, 0, true),
                Structures.locate(SETTINGS, 63, -4, -1, true),
                Structures.locate(SETTINGS, 63, 5, -4, true));
    }

    @Test
    void unopenedChestSupportsHopperExtractionAndBreaking() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.STRUCTURES);
        var p = sites().getFirst().chest();
        var below = new BlockPosition(p.x(), p.y() - 1, p.z());
        try (var world = new World(SETTINGS, blocks, new MemoryWorldProvider(), generator)) {
            var storage = new BuildingStorage(world, null);
            world.setBlockState(below.x(), below.y(), below.z(), blocks.type("minecraft:hopper").defaultState());
            storage.tickHoppers(8);
            assertEquals(1, storage.hopper(below).stream().mapToInt(Stack::count).sum());
            var remaining = storage.contents(p);
            assertTrue(remaining.stream().anyMatch(stack -> stack.count() > 0));
            world.setBlockState(p.x(), p.y(), p.z(), blocks.type("minecraft:air").defaultState());
            assertEquals(remaining.stream().filter(stack -> stack.count() > 0).count(), storage.drops().size());
            world.setBlockState(p.x(), p.y(), p.z(), blocks.type("minecraft:chest").defaultState());
            assertTrue(storage.contents(p).stream().allMatch(stack -> stack.count() == 0));
        }
    }

    @Test
    void savedInventoriesOverrideGeneratedLoot(@TempDir Path directory) throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var sites = sites();
        assertEquals(Structures.Kind.values().length, sites.stream().map(Structures.Site::kind).distinct().count());
        for (int pass = 0; pass < 3; pass++) {
            var generator = new OverworldGenerator(63, OverworldGenerator.Version.STRUCTURES);
            try (var world = new World(SETTINGS, blocks, new DiskWorldProvider(directory, blocks, IntUnaryOperator.identity()), generator)) {
                var storage = new BuildingStorage(world, directory.resolve("storage.bin"));
                for (var site : sites) {
                    var p = site.chest();
                    assertEquals("minecraft:chest", world.blockState(p.x(), p.y(), p.z()).identifier());
                    assertEquals(site.kind().name(), generator.structureChest(SETTINGS, p));
                    var contents = storage.contents(p);
                    if (pass == 0) {
                        assertTrue(contents.stream().filter(s -> s.count() > 0).count() >= 3);
                        storage.setContents(p, Collections.nCopies(BuildingStorage.CHEST_SIZE, Stack.EMPTY));
                    } else {
                        assertTrue(contents.stream().allMatch(s -> s.count() == 0));
                        if (pass == 1) {
                            world.setBlockState(p.x(), p.y(), p.z(), blocks.type("minecraft:air").defaultState());
                            world.setBlockState(p.x(), p.y(), p.z(), blocks.type("minecraft:chest").defaultState());
                            assertTrue(storage.drops().isEmpty());
                        }
                    }
                }
                storage.save();
            }
        }
    }

    @Test
    void structuresMatchAcrossChunkBoundariesAndGenerationOrders() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        for (var site : sites()) {
            var version = OverworldGenerator.Version.STRUCTURES;
            try (var a = new World(SETTINGS, blocks, new MemoryWorldProvider(), new OverworldGenerator(63, version));
                 var b = new World(SETTINGS, blocks, new MemoryWorldProvider(), new OverworldGenerator(63, version))) {
                int x = site.x(), y = site.y(), z = site.z();
                for (int i = -26; i <= 26; i++) {
                    a.chunk((x + i) >> 4, z >> 4);
                    b.chunk((x - i) >> 4, z >> 4);
                }
                for (int i = -26; i <= 26; i++) for (int h = -4; h <= 14; h++)
                    assertEquals(a.blockStateId(x + i, y + h, z), b.blockStateId(x + i, y + h, z));
                switch (site.kind()) {
                    case VILLAGE -> assertEquals("minecraft:water", a.blockState(x, y + 1, z).identifier());
                    case TEMPLE -> assertEquals("minecraft:blue_terracotta", a.blockState(x, y, z).identifier());
                    case SHIPWRECK -> assertEquals("minecraft:dark_oak_log", a.blockState(x - 1, y + 7, z).identifier());
                    case MINESHAFT -> assertEquals("minecraft:rail", a.blockState(x - 8, y + 1, z).identifier());
                    case ANCIENT_CITY -> assertEquals("minecraft:reinforced_deepslate", a.blockState(x, y + 12, z).identifier());
                    case STRONGHOLD -> {
                        for (int i = -1; i <= 1; i++) {
                            assertEquals("south", a.blockState(x + 14 + i, y + 1, z - 2).get("minecraft:cardinal_direction"));
                            assertEquals("north", a.blockState(x + 14 + i, y + 1, z + 2).get("minecraft:cardinal_direction"));
                            assertEquals("east", a.blockState(x + 12, y + 1, z + i).get("minecraft:cardinal_direction"));
                            assertEquals("west", a.blockState(x + 16, y + 1, z + i).get("minecraft:cardinal_direction"));
                        }
                    }
                }
            }
        }
    }
}
