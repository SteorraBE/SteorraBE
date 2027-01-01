package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.item.VanillaEnchantments;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.gameplay.EquipmentWorkstation;
import com.jaiden.steorra.core.gameplay.EquipmentWorkstation.EnchantChoice;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory.Action;
import com.jaiden.steorra.core.network.bedrock.packet.StackPackets;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerInventory;
import com.jaiden.steorra.core.player.SurvivalSlots;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class SessionWorkstations {
    private static final int CURSOR = BuildingInventory.SIZE;
    private static final int IN_PLACE = CURSOR + 1;
    private final BedrockSession session;
    private long seed = ThreadLocalRandom.current().nextLong();
    private Stack offered = Stack.EMPTY;
    private int shelves = -1;
    private int nextId = 100000;
    private List<EnchantChoice> choices = List.of();

    SessionWorkstations(BedrockSession session) {
        this.session = session;
    }

    private boolean enchanting() {
        return session.inventory.containerKind == SessionInventory.ContainerKind.ENCHANTMENT;
    }

    int firstSlot() { return enchanting() ? 14 : 1; }

    void reset() {
        offered = Stack.EMPTY;
        choices = List.of();
        shelves = -1;
    }

    void sync() {
        var grid = session.player.survivalSlots().tableGrid();
        for (int i = 0; i < 2; i++) {
            session.sendPacket(new BedrockInventory.UiItem(firstSlot() + i,
                    BedrockBuilding.stack(session.currentWorld, grid.get(i), session.blockRuntimeIds)), true);
        }
        if (!enchanting()) return;
        int count = EquipmentWorkstation.bookshelves(session.currentWorld, session.inventory.openContainer);
        if (!offered.equals(grid.getFirst()) || count != shelves) {
            shelves = count;
            offered = grid.getFirst();
            choices = EquipmentWorkstation.enchantments(offered, shelves, seed);
            nextId += 3;
        }
        var options = new ArrayList<BedrockInventory.EnchantOption>();
        for (int i = 0; i < choices.size(); i++) {
            var choice = choices.get(i);
            var entries = new ArrayList<BedrockInventory.EnchantEntry>();
            int primary = VanillaEnchantments.id(choice.key());
            entries.add(new BedrockInventory.EnchantEntry(primary, choice.level()));
            choice.result().metadata().enchantments().forEach((key, level) -> {
                int id = VanillaEnchantments.id(key);
                if (id != primary) entries.add(new BedrockInventory.EnchantEntry(id, level));
            });
            options.add(new BedrockInventory.EnchantOption(choice.required(), entries,
                    choice.key().replace('_', ' '), nextId + i));
        }
        session.sendPacket(new BedrockInventory.EnchantOptions(options), true);
    }

    private static boolean lapis(Stack stack) {
        return stack.materialIndex() == ItemRegistry.materialIndex("minecraft:lapis_lazuli")
                && stack.metadata().equals(ItemMetadata.EMPTY);
    }

    private static SurvivalSlots inputs(SurvivalSlots owned, Stack input, Stack material) {
        var grid = new ArrayList<>(owned.tableGrid());
        grid.set(0, input);
        grid.set(1, material);
        return new SurvivalSlots(owned.armor(), owned.handGrid(), grid);
    }

    boolean transact(BedrockInventory.Transaction transaction) {
        var before = session.player.inventory();
        var owned = before.equipment();
        var grid = owned.tableGrid();
        var actions = new ArrayList<Action>();
        int window = session.inventory.containerId;
        for (var action : transaction.actions()) {
            if (action.source() == Action.CONTAINER && Integer.valueOf(BedrockInventory.UI_WINDOW).equals(action.container())
                    && (action.slot() == firstSlot() || action.slot() == firstSlot() + 1)) {
                actions.add(new Action(Action.CONTAINER, window, action.slot() - firstSlot(), action.before(), action.after()));
            } else actions.add(action);
        }
        if (!enchanting() && grid.getFirst().count() > 0 && grid.get(1).count() == 0
                && actions.stream().anyMatch(a -> Integer.valueOf(window).equals(a.container())
                    && a.slot() == 0 && a.after().count() == 0)
                && actions.stream().anyMatch(a -> a.source() == Action.CONTAINER && a.after().count() > 0
                    && !grid.getFirst().metadata().name().equals(outputName(a)))) {
            return legacyResult(before, transaction);
        }
        var move = InventoryTransaction.apply(session.currentWorld, before.contents(), owned, 0, window,
                grid.subList(0, 2), false, false, actions, session.blockRuntimeIds);
        if (move == null) return legacyResult(before, transaction);
        var first = move.window().getFirst();
        var second = move.window().get(1);
        if (enchanting() && (first.count() > 1 || second.count() != 0 && !lapis(second))) return false;
        var next = new InventoryTransaction.Result(move.inventory(), inputs(move.owned(), first, second),
                List.of(), move.drops(), null);
        return commit(before, transaction, next, 0, 0);
    }

    private static String outputName(Action action) {
        return action.preview() == null ? ItemPackets.metadata(action.after()).name() : action.preview().name();
    }

    private boolean legacyResult(PlayerInventory before, BedrockInventory.Transaction transaction) {
        Action result = null;
        int target = -1;
        boolean usedInput = false;
        var grid = before.equipment().tableGrid();
        int spent = 0;
        for (var a : transaction.actions()) {
            if (a.container() == null) return false;
            int container = a.container();
            if (a.source() == Action.CRAFTING && container < 0) continue;
            if (a.source() != Action.CONTAINER) return false;
            boolean ui = container == BedrockInventory.UI_WINDOW;
            if (ui && a.slot() == BedrockInventory.CRAFT_OUTPUT) continue;
            int slot = ui ? a.slot() - firstSlot() : container == session.inventory.containerId ? a.slot() : -1;
            int destination;
            if (slot == 0 || slot == 1) {
                var old = grid.get(slot);
                if (!old.equals(BedrockItems.resolve(session.currentWorld, a.before(), session.blockRuntimeIds))) return false;
                if (slot == 1) {
                    spent = old.count() - a.after().count();
                    continue;
                }
                usedInput = true;
                if (a.after().count() == 0) continue;
                if (!enchanting()) return false;
                destination = IN_PLACE;
            } else if (ui && a.slot() == BedrockInventory.CURSOR_SLOT) destination = CURSOR;
            else if (container == BedrockInventory.PLAYER_INVENTORY && a.slot() >= 0 && a.slot() < CURSOR)
                destination = a.slot();
            else return false;
            if (result != null || a.after().count() == 0) return false;
            result = a;
            target = destination;
        }
        if (!usedInput || result == null || target != IN_PLACE && result.before().count() != 0) return false;
        var preview = result.preview();
        int choice = -1;
        if (enchanting()) {
            for (int i = 0; i < choices.size(); i++) {
                var option = choices.get(i);
                if (spent > 0 && option.cost() != spent) continue;
                var metadata = option.result().metadata();
                if (metadata.equals(ItemPackets.metadata(result.after())) || preview != null && metadata.enchantments()
                        .entrySet().stream().anyMatch(e -> VanillaEnchantments.id(e.getKey()) == preview.enchantment()
                                && e.getValue() == preview.level())) {
                    choice = i;
                    break;
                }
            }
        }
        return finish(before, transaction, target, choice, outputName(result), result.after());
    }

    boolean craft(StackPackets.Request request) {
        var first = request.actions().getFirst();
        if (first.type() != 10 && first.type() != 13 || first.amount() != 1) return false;
        int target = -1;
        for (int i = 1; i < request.actions().size(); i++) {
            var action = request.actions().get(i);
            if (action.type() == 5 || action.type() == 6 || action.type() == 18) continue;
            if (target != -1 || action.type() > 1 || action.amount() <= 0
                    || action.from().container() != 60 && action.from().container() != 2) return false;
            var to = action.to();
            target = switch (to.container()) {
                case 12, 29 -> to.index() < CURSOR ? to.index() : -1;
                case 28 -> to.index() < 9 ? to.index() : -1;
                case 59 -> to.index() == 0 ? CURSOR : -1;
                case 22 -> enchanting() && to.index() == 14 ? IN_PLACE : -1;
                default -> -1;
            };
            if (target < 0 || to.netId() != 0) return false;
        }
        if (target < 0 && enchanting()) target = IN_PLACE;
        if (target < 0) return false;
        return finish(session.player.inventory(), new BedrockInventory.Transaction(null, true), target,
                first.recipeId() - nextId, request.name(), null);
    }

    private boolean finish(PlayerInventory before, BedrockInventory.Transaction transaction, int target,
                           int choice, String name, BedrockInventory.ItemStack predicted) {
        var grid = before.equipment().tableGrid();
        var input = grid.getFirst();
        var material = grid.get(1);
        Stack output;
        int cost, required;
        if (enchanting()) {
            if (!input.equals(offered) || choice < 0 || choice >= choices.size()
                    || EquipmentWorkstation.bookshelves(session.currentWorld, session.inventory.openContainer) != shelves)
                return false;
            var option = choices.get(choice);
            required = option.required();
            cost = option.cost();
            if (!lapis(material) || material.count() < cost) return false;
            material = material.withCount(material.count() - cost);
            output = option.result();
        } else {
            var result = EquipmentWorkstation.anvil(input, material, name);
            if (result == null) return false;
            output = result.output();
            material = result.remainder();
            required = cost = result.levels();
        }
        if (predicted != null) {
            var expected = BedrockBuilding.stack(session.currentWorld, output, session.blockRuntimeIds);
            if (predicted.itemId() != expected.itemId() || predicted.count() != expected.count()
                    || predicted.metadata() != expected.metadata() || predicted.damage() != expected.damage()) return false;
        }
        var contents = before.contents();
        if (target == CURSOR) {
            if (contents.cursor().count() != 0) return false;
            contents = new BuildingInventory(contents.slots(), output);
        } else if (target != IN_PLACE) {
            if (contents.slots().get(target).count() != 0) return false;
            contents = contents.withSlot(target, output);
        }
        var owned = inputs(before.equipment(), target == IN_PLACE ? output : Stack.EMPTY, material);
        return commit(before, transaction, new InventoryTransaction.Result(contents, owned, List.of(), List.of(), null),
                required, cost);
    }

    private boolean commit(PlayerInventory before, BedrockInventory.Transaction transaction,
                           InventoryTransaction.Result next, int required, int cost) {
        var inventory = session.inventory;
        var pos = inventory.openContainer;
        int window = inventory.containerId;
        var actor = session.player;
        int mode = actor.gameMode();
        if (!session.buildingReady() || session.movement.awaitingTeleport || !inventory.canUseBlockInventory(pos)
                || !next.drops().isEmpty() && session.storage == null
                || !inventory.allowInventoryTransaction(transaction, before.contents(), before.equipment(), next)
                || !session.buildingReady() || actor != session.player || window != inventory.containerId
                || !pos.equals(inventory.openContainer) || !inventory.canUseBlockInventory(pos)
                || !actor.commitWorkstation(before, mode, next.inventory(), next.owned(), required, cost)) return false;
        for (var drop : next.drops()) session.storage.toss(drop, actor);
        if (cost > 0) {
            if (enchanting()) seed = ThreadLocalRandom.current().nextLong();
            else if (mode != 1 && ThreadLocalRandom.current().nextInt(100) < 12)
                EquipmentWorkstation.wearAnvil(session.currentWorld, pos,
                        BlockAttachments.state(session.currentWorld, pos).identifier());
            session.survival.sendExperience(actor.inputTick());
        }
        inventory.sendBuildingInventory(false);
        inventory.sendCursor(next.inventory());
        if (!before.equipment().armor().equals(next.owned().armor())) inventory.sendArmorInventory();
        if (inventory.equipmentOpen()) sync();
        session.publishPlayerState();
        return true;
    }
}
