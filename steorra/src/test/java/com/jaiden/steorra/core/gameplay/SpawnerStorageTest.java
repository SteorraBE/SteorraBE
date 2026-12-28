package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SpawnerStorageTest {
    @Test
    void extendedRecordsLoadAsOrdinarySpawners(@TempDir Path directory) throws IOException {
        var file = directory.resolve("storage.bin");
        var positions = new BlockPosition[]{new BlockPosition(8, 64, 8), new BlockPosition(9, 64, 8)};
        try (var out = new DataOutputStream(Files.newOutputStream(file))) {
            out.writeInt(0x5354493D);
            for (int i = 0; i < 6; i++) out.writeInt(0); // Chests, drops, time, updates, furnaces, TNT
            out.writeInt(positions.length);
            for (var pos : positions) {
                out.writeInt(pos.x());
                out.writeInt(pos.y());
                out.writeInt(pos.z());
                out.writeUTF("minecraft:zombie");
                out.writeInt(300);
                out.writeByte(4);
                boolean hasPlacer = pos.x() == 8;
                out.writeBoolean(hasPlacer);
                if (hasPlacer) {
                    out.writeLong(1);
                    out.writeLong(2);
                }
            }
            for (int i = 0; i < 3; i++) out.writeInt(0); // Hoppers, signs, orbs
        }
        var original = Files.readAllBytes(file);
        var states = BedrockVanillaBlockData.load().blockStates();
        var settings = WorldSettings.overworld("spawners", 1L, 1, positions[0]);
        try (var world = new World(settings, states, new MemoryWorldProvider(), (context, chunk) -> {})) {
            for (var pos : positions)
                world.setBlockState(pos.x(), pos.y(), pos.z(), states.type("minecraft:mob_spawner").defaultState());
            var storage = new BuildingStorage(world, file);
            for (var pos : positions)
                assertEquals(new BuildingStorage.SpawnerState(MobSpecies.ZOMBIE, 300), storage.spawners().get(pos));
            assertTrue(storage.configureSpawner(positions[0], MobSpecies.ZOMBIE));
            storage.save();
            assertArrayEquals(original, Files.readAllBytes(directory.resolve("storage.bin.pre-conversion")));
            assertEquals(0x5354493C, java.nio.ByteBuffer.wrap(Files.readAllBytes(file)).getInt());
            assertEquals(storage.spawners(), new BuildingStorage(world, file).spawners());
        }
    }
}
