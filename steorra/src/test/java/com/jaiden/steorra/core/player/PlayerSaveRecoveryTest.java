package com.jaiden.steorra.core.player;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlayerSaveRecoveryTest {
    private static PlayerData snapshot(UUID id, int time) {
        return new PlayerData(id, "Tester", "123", id, "world", 1, 64, 1, 0, 0, 0, true, 0,
                time, PlayerInventory.starter(), 20, PlayerHunger.FULL, PlayerExperience.EMPTY);
    }

    @Test
    void failedSnapshotIsIsolatedAndRetriedBeforeLoading(@TempDir Path dir) throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        try (var store = new PlayerDataStore(dir)) {
            Path obstacle = Files.createDirectory(store.dataPath(first));
            store.save(snapshot(first, 1));
            assertThrows(IllegalStateException.class, store::flush);
            assertThrows(IllegalStateException.class, () -> store.load(first));
            store.commit(snapshot(second, 2));
            assertEquals(2, store.load(second).orElseThrow().savedAtMillis());
            Files.delete(obstacle);
            assertEquals(1, store.load(first).orElseThrow().savedAtMillis());
            Files.delete(store.dataPath(first));
            Files.createDirectory(store.dataPath(first));
            store.save(snapshot(first, 3));
            assertThrows(IllegalStateException.class, store::flush);
            Files.delete(store.dataPath(first));
            store.save(snapshot(first, 4));
            store.flush();
            assertEquals(4, store.load(first).orElseThrow().savedAtMillis());
        }
    }
}
