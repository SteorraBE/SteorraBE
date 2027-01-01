package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.InventoryPickupEvent;
import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent.Edit;
import com.jaiden.steorra.api.event.PlayerItemPickupEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory.ItemUse;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.PlayerInventory;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.SurvivalSlots;
import com.jaiden.steorra.core.world.Portals;

import java.util.List;

final class SessionTransaction {
    private final BedrockSession session;
    final SteorraPlayer player;
    final BuildingStorage storage;

    SessionTransaction(BedrockSession session) {
        this.session = session;
        player = session.player;
        storage = session.storage;
    }

    private boolean current() {
        return player == session.player && storage == session.storage;
    }

    boolean applyDamage(int damage, DamageKind kind, SurvivalSlots equipped, SurvivalSlots worn) {
        synchronized (player) {
            if (!current() || player.survivalSlots() != equipped) return false;
            if (kind == DamageKind.POISON) damage = Math.min(damage, player.health() - 1);
            if (!player.damage(damage)) return false;
            if (worn != equipped) player.setSurvivalSlots(worn);
            return true;
        }
    }

    boolean activatePortal(PlayerInventory before, int mode, World world, WorldManager worlds,
                           BlockPosition clicked, List<Edit> edits, ItemUse use) {
        synchronized (player) {
            if (!current() || player.inventory() != before || player.gameMode() != mode
                    || player.world() != world || !player.alive() || player.closed()
                    || !Portals.activate(worlds, world, clicked, edits)) return false;
            player.useHeldItem(use.slot(), use.item().itemId());
            return true;
        }
    }

    List<BuildingInventory.Stack> closeWindow(int width, boolean syncClient) {
        if (player == null) return null;
        synchronized (player) {
            if (!current() || player.closed()) return null;
            var snapshot = player.inventory();
            var result = snapshot.closeWindow(width, syncClient && player.alive() && storage != null
                    && !session.currentWorld.closed());
            var next = result.inventory();
            if (next == snapshot || !player.commitInventory(snapshot, player.gameMode(),
                    next.contents(), next.equipment())) return null;
            return result.overflow();
        }
    }

    BuildingInventory.Insertion collect(BuildingStorage.Drop drop) {
        synchronized (storage) {
            if (!current() || !storage.available(drop, System.currentTimeMillis())) return null;
            int mode = player.gameMode();
            var snapshot = player.inventory();
            var insertion = snapshot.contents().insert(drop.stack());
            if (insertion.remainder().equals(drop.stack())) return null;
            var events = session.events();
            if (events != null) {
                var picked = drop.stack().withCount(drop.stack().count() - insertion.remainder().count());
                var pickup = new PlayerItemPickupEvent(player, drop.id(), picked);
                events.call(pickup);
                if (pickup.isCancelled()) return null;
                var inventoryPickup = new InventoryPickupEvent(player, drop.id(), picked);
                events.call(inventoryPickup);
                if (inventoryPickup.isCancelled()) return null;
            }
            if (!current() || !storage.available(drop, System.currentTimeMillis()) || !session.buildingReady()
                    || !player.commitInventory(snapshot, mode, insertion.inventory(), snapshot.equipment())) return null;
            storage.collect(drop, insertion.remainder());
            return insertion;
        }
    }
}
