package com.jaiden.steorra.extension;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public interface InventoryRules {

    record InventoryMoveItem(Players.Player player, int fromSlot, int toSlot, Item item) {}
    void inventoryMoveItem(Predicate<InventoryMoveItem> rule);

    record InventoryOpen(Players.Player player, String world, Worlds.Position position, String kind) {}
    void inventoryOpen(Predicate<InventoryOpen> rule);

    record InventoryPickup(Players.Player player, long dropId, Item item) {}
    void inventoryPickup(Predicate<InventoryPickup> rule);

    record InventoryTransaction(Players.Player player, Gameplay.Inventory before, Gameplay.Inventory after) {}
    void inventoryTransaction(Predicate<InventoryTransaction> rule);

    record ItemConsume(Players.Player player, Item item) {}
    void itemConsume(Predicate<ItemConsume> rule);

    record ItemCraft(Players.Player player, String recipe, Item result) {}
    void itemCraft(Predicate<ItemCraft> rule);

    record PlayerArmorChange(Players.Player player, int slot, Item before, Item after) {}
    void playerArmorChange(Predicate<PlayerArmorChange> rule);

    record PlayerHotbarChange(Players.Player player, int before, int after) {}
    void playerHotbarChange(Predicate<PlayerHotbarChange> rule);

    record PlayerItemDrop(Players.Player player, Item item) {}
    void playerItemDrop(Predicate<PlayerItemDrop> rule);

    record PlayerItemPickup(Players.Player player, long dropId, Item item) {}
    void playerItemPickup(Predicate<PlayerItemPickup> rule);

    record PlayerItemUse(Players.Player player, int itemId, int slot, String action, Worlds.Position clickedPosition) {}
    void playerItemUse(Predicate<PlayerItemUse> rule);

    record PlayerScreenSelect(Players.Player player, String screen, int index) {}
    void playerScreenSelect(Predicate<PlayerScreenSelect> rule);
}
