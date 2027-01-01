package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.event.InventoryMoveItemEvent;
import com.jaiden.steorra.api.event.InventoryOpenEvent;
import com.jaiden.steorra.api.event.InventoryPickupEvent;
import com.jaiden.steorra.api.event.InventoryTransactionEvent;
import com.jaiden.steorra.api.event.ItemConsumeEvent;
import com.jaiden.steorra.api.event.ItemCraftEvent;
import com.jaiden.steorra.api.event.PlayerArmorChangeEvent;
import com.jaiden.steorra.api.event.PlayerHotbarChangeEvent;
import com.jaiden.steorra.api.event.PlayerItemDropEvent;
import com.jaiden.steorra.api.event.PlayerItemPickupEvent;
import com.jaiden.steorra.api.event.PlayerItemUseEvent;
import com.jaiden.steorra.api.event.PlayerScreenSelectEvent;
import com.jaiden.steorra.extension.InventoryRules;
import java.util.function.Predicate;
import static com.jaiden.steorra.core.extension.ExtensionValues.inventory;
import static com.jaiden.steorra.core.extension.ExtensionValues.item;
import static com.jaiden.steorra.core.extension.ExtensionValues.player;
import static com.jaiden.steorra.core.extension.ExtensionValues.position;

final class InventoryRulesAdapter implements InventoryRules {
    private final ExtensionPlan plan;

    InventoryRulesAdapter(ExtensionPlan plan) { this.plan = plan; }

    public void inventoryMoveItem(Predicate<InventoryMoveItem> rule) {
        plan.add(scope -> scope.listen(InventoryMoveItemEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new InventoryMoveItem(
                    player(event.player()),
                    event.fromSlot(),
                    event.toSlot(),
                    item(event.item())))) event.setCancelled(true);
        }));
    }

    public void inventoryOpen(Predicate<InventoryOpen> rule) {
        plan.add(scope -> scope.listen(InventoryOpenEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new InventoryOpen(
                    player(event.player()),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.kind()))) event.setCancelled(true);
        }));
    }

    public void inventoryPickup(Predicate<InventoryPickup> rule) {
        plan.add(scope -> scope.listen(InventoryPickupEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new InventoryPickup(player(event.player()), event.dropId(), item(event.item())))) event.setCancelled(true);
        }));
    }

    public void inventoryTransaction(Predicate<InventoryTransaction> rule) {
        plan.add(scope -> scope.listen(InventoryTransactionEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new InventoryTransaction(
                    player(event.player()),
                    inventory(event.before()),
                    inventory(event.after())))) event.setCancelled(true);
        }));
    }

    public void itemConsume(Predicate<ItemConsume> rule) {
        plan.add(scope -> scope.listen(ItemConsumeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new ItemConsume(player(event.player()), item(event.item())))) event.setCancelled(true);
        }));
    }

    public void itemCraft(Predicate<ItemCraft> rule) {
        plan.add(scope -> scope.listen(ItemCraftEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new ItemCraft(player(event.player()), event.recipe(), item(event.result())))) event.setCancelled(true);
        }));
    }

    public void playerArmorChange(Predicate<PlayerArmorChange> rule) {
        plan.add(scope -> scope.listen(PlayerArmorChangeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerArmorChange(
                    player(event.player()),
                    event.slot(),
                    item(event.before()),
                    item(event.after())))) event.setCancelled(true);
        }));
    }

    public void playerHotbarChange(Predicate<PlayerHotbarChange> rule) {
        plan.add(scope -> scope.listen(PlayerHotbarChangeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerHotbarChange(player(event.player()), event.before(), event.after()))) event.setCancelled(true);
        }));
    }

    public void playerItemDrop(Predicate<PlayerItemDrop> rule) {
        plan.add(scope -> scope.listen(PlayerItemDropEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerItemDrop(player(event.player()), item(event.item())))) event.setCancelled(true);
        }));
    }

    public void playerItemPickup(Predicate<PlayerItemPickup> rule) {
        plan.add(scope -> scope.listen(PlayerItemPickupEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerItemPickup(player(event.player()), event.dropId(), item(event.item())))) event.setCancelled(true);
        }));
    }

    public void playerItemUse(Predicate<PlayerItemUse> rule) {
        plan.add(scope -> scope.listen(PlayerItemUseEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerItemUse(
                    player(event.player()),
                    event.itemId(),
                    event.slot(),
                    event.action(),
                    position(event.player().world().name(), event.clickedPosition())))) event.setCancelled(true);
        }));
    }

    public void playerScreenSelect(Predicate<PlayerScreenSelect> rule) {
        plan.add(scope -> scope.listen(PlayerScreenSelectEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerScreenSelect(
                    player(event.player()),
                    event.screen() instanceof PluginScreen.Form ? "form" : "chest",
                    event.index()))) event.setCancelled(true);
        }));
    }
}
