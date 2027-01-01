package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.PlayerDataStore;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ExistingSavesTest {
    @TempDir Path root;

    private void copy(String name, Path path) throws Exception {
        Files.createDirectories(path.getParent());
        try (var source = getClass().getResourceAsStream("/saves/" + name)) {
            assertNotNull(source);
            Files.copy(source, path);
        }
    }

    @Test void playerInventoryRoundTrip() throws Exception {
        UUID id = new UUID(0, 1);
        Path file = root.resolve(id + ".dat");
        copy("player.dat", file);
        byte[] original = Files.readAllBytes(file);
        try (var store = new PlayerDataStore(root)) {
            var data = store.load(id).orElseThrow();
            assertEquals("Guest0000000", data.username());
            assertEquals("world", data.worldName());
            store.save(data);
            store.flush();
            assertArrayEquals(original, Files.readAllBytes(file));
        }
    }

    @Test void loadAndRewriteExistingChunkAndDayTime() throws Exception {
        var storage = root.resolve("building-storage.dat");
        copy("building-storage.dat", storage);
        copy("r.-1.0.str", root.resolve("regions/r.-1.0.str"));
        var states = BedrockVanillaBlockData.load().blockStates();
        var settings = WorldSettings.overworld("world", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, states, new DiskWorldProvider(root, states, i -> i),
                (context, chunk) -> fail("Expected an existing chunk"))) {
            var chunk = world.chunk(-1, 0);
            assertEquals(-1, chunk.x());
            world.provider().saveChunk(chunk);
            var buildings = new BuildingStorage(world, storage);
            world.setDayTime(121);
            buildings.save();
        }
        try (var world = new World(settings, states, new DiskWorldProvider(root, states, i -> i),
                (context, chunk) -> fail("Lost chunk after save"))) {
            assertEquals(-1, world.chunk(-1, 0).x());
            new BuildingStorage(world, storage);
            assertEquals(121, world.dayTime());
        }
    }
}
