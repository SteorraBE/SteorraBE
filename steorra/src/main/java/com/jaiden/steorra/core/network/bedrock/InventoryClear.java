package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.SurvivalSlots;

import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import java.util.List;

final class InventoryClear {
    private final BedrockSession session;
    private final int material, data, limit;
    private int count;

    InventoryClear(BedrockSession session, int material, int data, int limit) {
        this.session = session;
        this.material = material;
        this.data = data;
        this.limit = limit;
    }

    private Stack remove(Stack stack) {
        if (stack.count() == 0 || limit > 0 && count >= limit) return stack;
        if (material >= 0 && (stack.materialIndex() != material || !stack.metadata().customId().isEmpty())) return stack;
        if (data >= 0) {
            var item = BedrockBuilding.stack(session.currentWorld, stack, session.blockRuntimeIds);
            if ((item.damage() == 0 ? item.metadata() : item.damage()) != data) return stack;
        }
        int amount = limit > 0 ? Math.min(stack.count(), limit - count) : stack.count();
        count += amount;
        return limit == 0 ? stack : stack.withCount(stack.count() - amount);
    }

    private List<Stack> remove(List<Stack> stacks) {
        return stacks.stream().map(this::remove).toList();
    }

    int apply(SteorraPlayer actor) {
        int mode = actor.gameMode();
        var before = actor.inventory();
        var items = before.contents();
        var worn = before.equipment();
        var contents = new BuildingInventory(remove(items.slots()), remove(items.cursor()));
        var equipment = new SurvivalSlots(remove(worn.armor()), remove(worn.handGrid()), remove(worn.tableGrid()));
        if (limit == 0 || count == 0) return count;
        var change = new InventoryTransaction.Result(contents, equipment, List.of(), List.of(), null);
        if (!session.inventory.allowInventoryTransaction(new BedrockInventory.Transaction(null, false), items, worn, change)
                || !session.canTravel(actor) || !session.buildingReady()
                || !actor.commitInventory(before, mode, contents, equipment)) return -1;
        session.survival.setEating(null);
        session.projectiles.setDrawingBow(null);
        session.inventory.resyncInventory();
        session.sendPacket(session.inventory.armorEquipment(), true);
        session.publishPlayerState();
        return count;
    }
}
