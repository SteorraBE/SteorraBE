package com.jaiden.steorra.extension;

import java.util.List;
import java.util.function.Consumer;

public interface Signals {

    record BlockBreakComplete(Players.Player player, String world, Worlds.Position position, String before) {}
    void blockBreakComplete(Consumer<BlockBreakComplete> observer);

    record BlockPlaceComplete(String customId, Players.Player player, String world, List<Gameplay.Edit> edits) {}
    void blockPlaceComplete(Consumer<BlockPlaceComplete> observer);

    record CustomBlock(String block, String world, Worlds.Position position, boolean placed) {}
    void customBlock(Consumer<CustomBlock> observer);

    record EntityDeath(String world, long runtimeId, String entityType) {}
    void entityDeath(Consumer<EntityDeath> observer);

    record EntityDespawn(String world, long runtimeId, String entityType) {}
    void entityDespawn(Consumer<EntityDespawn> observer);

    record InventoryClose(Players.Player player, String world, Worlds.Position position, String kind) {}
    void inventoryClose(Consumer<InventoryClose> observer);

    record ItemConsumed(Players.Player player, Item item) {}
    void itemConsumed(Consumer<ItemConsumed> observer);

    record PlayerRespawn(Players.Player player, Gameplay.Location location) {}
    void playerRespawn(Consumer<PlayerRespawn> observer);

    record PluginLifecycle(String name, String stage) {}
    void pluginLifecycle(Consumer<PluginLifecycle> observer);

    record WorldLifecycle(String world, String action) {}
    void worldLifecycle(Consumer<WorldLifecycle> observer);

    record Tick() {}
    void tick(Consumer<Tick> observer);
}
