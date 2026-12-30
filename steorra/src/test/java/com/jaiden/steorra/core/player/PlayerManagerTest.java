package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlayerManagerTest {
    @Test
    void commitsOnlyForCurrentSessionAndInventory(@TempDir Path directory) {
        var settings = WorldSettings.overworld("test", 1L, 1, new BlockPosition(8, 64, 8));
        var identity = new BedrockIdentity("Alice", UUID.randomUUID(), "", "", null, Map.of(), false);
        var address = new InetSocketAddress("127.0.0.1", 19132);
        try (var world = new World(settings, BedrockVanillaBlockData.load().blockStates(),
                new MemoryWorldProvider(), (context, chunk) -> {});
             var manager = new PlayerManager(directory);
             var other = new PlayerManager(directory.resolve("other"));
             var temporary = new PlayerManager()) {
            var player = manager.register(identity, address, world);
            var before = player.inventory();
            var receipt = UUID.randomUUID();
            var empty = BuildingInventory.empty();
            assertFalse(other.commitInventory(player, before, empty, receipt));
            assertFalse(temporary.resolveOfflineDeath(player, world, 8, 64, 8));
            assertTrue(manager.commitInventory(player, before, empty, receipt));
            var after = player.inventory();
            assertSame(empty, after.contents());
            assertFalse(manager.commitInventory(player, before, before.contents(), UUID.randomUUID()));
            assertFalse(manager.commitInventory(player, after, before.contents(), receipt));
            assertSame(after, player.inventory());
            assertTrue(manager.unregister(player));
            assertFalse(manager.commitInventory(player, after, before.contents(), UUID.randomUUID()));
            assertEquals(receipt, manager.register(identity, address, world).inventoryReceipt());
        }
    }
}
