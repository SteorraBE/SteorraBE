package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.ItemRegistry;

public record WorkstationOffer(String label, int levels, BuildingInventory result) {
    static BuildingInventory consume(BuildingInventory inventory, String id, int cost) {
        int material = ItemRegistry.materialIndex(id);
        for (int slot = 0; slot < BuildingInventory.SIZE; slot++) {
            var stack = inventory.slots().get(slot);
            if (stack.materialIndex() != material || !stack.metadata().equals(ItemMetadata.EMPTY)) continue;
            int used = Math.min(cost, stack.count());
            inventory = inventory.withSlot(slot, stack.withCount(stack.count() - used));
            cost -= used;
            if (cost == 0) return inventory;
        }
        return null;
    }
}
