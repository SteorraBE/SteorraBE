package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.StackPackets;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.api.item.ItemMetadata;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

final class SessionStacks {
    private final BedrockSession session;
    private final LinkedHashSet<Integer> recent = new LinkedHashSet<>();

    SessionStacks(BedrockSession session) { this.session = session; }

    private boolean remember(int id) {
        boolean fresh = recent.add(id);
        if (recent.size() > 512) recent.removeFirst();
        return fresh;
    }

    void reject(StackPackets.Request request) {
        remember(request.id());
        session.sendPacket(new StackPackets.Responses(List.of(new StackPackets.Result(request.id(), false))), true);
    }

    void handle(List<StackPackets.Request> requests) {
        if (!session.buildingReady() || requests.isEmpty()) return;
        var results = new ArrayList<StackPackets.Result>(requests.size());
        boolean ok = true;
        for (var request : requests) {
            boolean fresh = remember(request.id());
            ok = ok && fresh && session.inventory.acceptTransaction() && apply(request);
            results.add(new StackPackets.Result(request.id(), ok));
        }
        session.sendPacket(new StackPackets.Responses(results), true);
        if (!ok) session.inventory.correctStackRequest();
    }

    private static final int GRID = BuildingInventory.SIZE + 1;

    private int index(StackPackets.Slot slot) {
        if (slot.netId() != 0) return -1;
        int i = slot.index();
        if (session.inventory.equipmentOpen()) {
            int input = session.inventory.station.firstSlot();
            int container = input == 1 ? 0 : 22;
            int offset = slot.container() - container;
            if (offset == 0 || offset == 1) return i == input + offset ? GRID + offset : -1;
        }
        return switch (slot.container()) {
            case 12, 29 -> i < BuildingInventory.SIZE ? i : -1;
            case BedrockInventory.CRAFTING_INPUT_CONTAINER -> {
                int width = session.inventory.craftingGridWidth();
                int first = width == 2 ? BedrockInventory.HAND_GRID : BedrockInventory.TABLE_GRID;
                yield i >= first && i < first + width * width ? GRID + i - first : -1;
            }
            case 28 -> i < 9 ? i : -1;
            case 59 -> i == 0 ? BuildingInventory.SIZE : -1;
            default -> -1;
        };
    }

    private boolean apply(StackPackets.Request request) {
        if (request.id() >= 0 || request.actions().isEmpty() || !session.canUseInventory()
                || session.movement.awaitingTeleport || (session.inventory.openContainer != null
                && !session.inventory.equipmentOpen() && session.inventory.containerKind != SessionInventory.ContainerKind.TABLE)) return false;
        boolean station = session.inventory.equipmentOpen();
        if (request.name() != null && session.inventory.containerKind != SessionInventory.ContainerKind.ANVIL) return false;
        if (station && request.actions().getFirst().type() >= 10) return session.inventory.station.craft(request);
        var actor = session.player;
        var before = actor.inventory();
        var drops = new ArrayList<BuildingInventory.Stack>();
        var slots = new ArrayList<>(before.contents().slots());
        slots.add(before.contents().cursor());
        int width = session.inventory.craftingGridWidth();
        if (station) slots.addAll(before.equipment().tableGrid().subList(0, 2));
        if (width == 2) slots.addAll(before.equipment().handGrid());
        if (width == 3) slots.addAll(before.equipment().tableGrid());
        var original = List.copyOf(slots);
        boolean crafting = request.actions().getFirst().type() >= 10;
        if (crafting) {
            if (!craft(request, slots, width)) return false;
        } else if (!move(request, slots, drops)) return false;
        if (!actor.inventory().equals(before)) return false;
        var changes = new ArrayList<BedrockInventory.Action>();
        for (int i = 0; i < slots.size(); i++) {
            var previous = original.get(i);
            if (previous.equals(slots.get(i))) continue;
            int slot = i < BuildingInventory.SIZE ? i : i == BuildingInventory.SIZE ? BedrockInventory.CURSOR_SLOT
                    : (station ? session.inventory.station.firstSlot()
                    : width == 2 ? BedrockInventory.HAND_GRID : BedrockInventory.TABLE_GRID) + i - GRID;
            changes.add(new BedrockInventory.Action(BedrockInventory.Action.CONTAINER,
                    i < BuildingInventory.SIZE ? BedrockInventory.PLAYER_INVENTORY : BedrockInventory.UI_WINDOW,
                    slot, item(previous), item(slots.get(i))));
        }
        if (changes.isEmpty()) return false;
        if (crafting && width > 0) changes.add(new BedrockInventory.Action(BedrockInventory.Action.CONTAINER,
                BedrockInventory.UI_WINDOW, BedrockInventory.CRAFT_OUTPUT,
                BedrockInventory.ItemStack.EMPTY, BedrockInventory.ItemStack.EMPTY));
        for (var drop : drops) changes.add(new BedrockInventory.Action(BedrockInventory.Action.WORLD, null, 0,
                BedrockInventory.ItemStack.EMPTY, item(drop)));
        return session.inventory.handleInventoryChanges(new BedrockInventory.Transaction(null, true, changes));
    }

    private boolean move(StackPackets.Request request, List<Stack> slots, List<Stack> drops) {
        for (var action : request.actions()) {
            if (action.type() > 4) return false;
            int from = index(action.from());
            if (from < 0) return false;
            var source = slots.get(from);
            if (action.type() == 4) {
                if (session.player.gameMode() != 1 || action.amount() <= 0 || action.amount() > source.count()) return false;
                slots.set(from, source.withCount(source.count() - action.amount()));
                continue;
            }
            if (action.type() == 3) {
                if (session.storage == null || action.amount() <= 0 || source.count() < action.amount()) return false;
                drops.add(source.withCount(action.amount()));
                slots.set(from, source.withCount(source.count() - action.amount()));
                continue;
            }
            int to = index(action.to());
            if (to < 0 || from == to) return false;
            var dest = slots.get(to);
            if (action.type() == 2) {
                slots.set(from, dest);
                slots.set(to, source);
            } else {
                int amount = action.amount();
                if (amount <= 0 || amount > source.count() || dest.count() + amount > source.maxStackSize()
                        || dest.count() != 0 && !source.sameKind(dest)) return false;
                slots.set(from, source.withCount(source.count() - amount));
                slots.set(to, source.withCount(dest.count() + amount));
            }
        }
        return true;
    }

    private boolean craft(StackPackets.Request request, List<Stack> slots, int width) {
        var first = request.actions().getFirst();
        int id = first.recipeId();
        int times = first.amount();
        if (id < 1 || times < 1 || times > CraftingRecipe.MAX_CRAFTS) return false;
        boolean creative = first.type() == 12;
        Stack output;
        var grid = slots.subList(GRID, slots.size());
        var original = List.copyOf(grid);
        CraftingRecipe recipe = null;
        if (creative) {
            if (session.player.gameMode() != 1 || session.inventory.openContainer != null) return false;
            var catalogue = session.inventory.catalogue();
            if (id > catalogue.size()) return false;
            output = BedrockItems.resolve(session.currentWorld, catalogue.get(id - 1), session.blockRuntimeIds);
            if (output == null || output.count() == 0) return false;
        } else {
            var recipes = BedrockItems.networkRecipes();
            if (width == 0 || id > recipes.size()) return false;
            recipe = recipes.get(id - 1);
            if (!recipe.fitsGrid(width)) return false;
            output = recipe.output();
        }
        boolean auto = first.type() == 11;
        boolean consumed = false;
        var costs = new java.util.HashMap<Integer, Integer>();
        int remaining = output.count() * times;
        for (int n = 1; n < request.actions().size(); n++) {
            var action = request.actions().get(n);
            int amount = action.amount();
            if (action.type() == 5) {
                if (creative || amount == 0) return false;
                int from = index(action.from());
                if (from < 0 || (auto ? from >= BuildingInventory.SIZE : from < GRID)) return false;
                var stack = slots.get(from);
                if (amount > stack.count() || stack.damage() != 0 || !stack.metadata().equals(
                        ItemMetadata.EMPTY)) return false;
                slots.set(from, stack.withCount(stack.count() - amount));
                costs.merge(stack.materialIndex(), amount, Integer::sum);
                consumed = true;
            } else if (action.type() == 0 || action.type() == 1) {
                var from = action.from();
                if ((from.container() != 60 && from.container() != 14) || from.index() != BedrockInventory.CRAFT_OUTPUT
                        || (from.netId() != 0 && from.netId() != request.id())) return false;
                int to = index(action.to());
                if (to < 0 || to >= GRID || amount <= 0 || amount > remaining) return false;
                var dest = slots.get(to);
                if (dest.count() != 0 && !dest.sameKind(output) || dest.count() + amount > output.maxStackSize()) return false;
                slots.set(to, output.withCount(dest.count() + amount));
                remaining -= amount;
            } else if (action.type() == 6) {
                if (amount != 0) return false;
            } else if (action.type() != 18 || amount != times) return false;
        }
        if (remaining != 0) return false;
        if (creative) return true;
        if (auto) {
            if (original.stream().anyMatch(stack -> stack.count() != 0)) return false;
            if (consumed) return recipe.matchesCosts(costs, times);
            var before = session.player.activeInventory();
            var next = recipe.consumeIngredients(before, times);
            if (next == null) return false;
            for (int i = 0; i < next.size(); i++) {
                var old = before.slots().get(i);
                if (old.equals(next.get(i))) continue;
                if (!slots.get(i).equals(old) || old.damage() != 0 || !old.metadata().equals(
                        ItemMetadata.EMPTY)) return false;
                slots.set(i, next.get(i));
            }
            return true;
        }
        var expected = InventoryTransaction.consume(recipe, original, width, times);
        if (expected == null || consumed && !grid.equals(expected)) return false;
        for (int i = 0; i < grid.size(); i++) {
            var old = original.get(i);
            if (old.damage() != 0 || !old.metadata().equals(ItemMetadata.EMPTY)) return false;
            grid.set(i, expected.get(i));
        }
        return true;
    }

    private BedrockInventory.ItemStack item(BuildingInventory.Stack stack) {
        return BedrockBuilding.stack(session.currentWorld, stack, session.blockRuntimeIds);
    }
}
