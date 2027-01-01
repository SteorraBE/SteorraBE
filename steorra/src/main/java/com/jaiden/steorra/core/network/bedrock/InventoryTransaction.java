package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.core.gameplay.FurnaceState;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockBlockRuntimeRegistry;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.SurvivalSlots;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

final class InventoryTransaction {
    private InventoryTransaction() {}

    static Result apply(World world, BuildingInventory inventory, SurvivalSlots owned, int gridWidth,
                        int windowId, List<Stack> containerSlots, boolean furnace, boolean catalogue,
                        List<BedrockInventory.Action> actions, BedrockBlockRuntimeRegistry runtimeIds) {
        if (actions.isEmpty() || actions.size() > 100 || catalogue && (gridWidth != 0 || !containerSlots.isEmpty())) return null;
        var slots = new ArrayList<>(inventory.slots());
        var window = new ArrayList<>(containerSlots);
        var armor = new ArrayList<>(owned.armor());
        List<Stack> originalGrid = gridWidth == 2 ? owned.handGrid() : gridWidth == 3 ? owned.tableGrid() : List.of();
        var grid = new ArrayList<>(originalGrid);
        int gridStart = gridWidth == 2 ? BedrockInventory.HAND_GRID : BedrockInventory.TABLE_GRID;
        var drops = new ArrayList<Stack>();
        var cursor = inventory.cursor();
        var balance = new HashMap<Stack, Integer>();
        boolean outputAction = false;
        for (var action : actions) {
            if (catalogue && action.source() == BedrockInventory.Action.CREATIVE) continue;
            var before = BedrockItems.resolve(world, action.before(), runtimeIds);
            var after = BedrockItems.resolve(world, action.after(), runtimeIds);
            if (before == null || after == null) return null;
            int slot = action.slot();
            if (gridWidth != 0 && isCraftingMarker(action)) {
                outputAction = true;
                continue;
            }
            if (action.source() == BedrockInventory.Action.WORLD) {
                if (catalogue || slot != 0 || before.count() != 0 || after.count() == 0) return null;
                drops.add(after);
            } else if (action.source() == BedrockInventory.Action.CONTAINER && action.container() != null) {
                int container = action.container();
                if (container == BedrockInventory.UI_WINDOW && slot == BedrockInventory.CURSOR_SLOT) {
                    if (!before.equals(cursor)) return null;
                    cursor = after;
                } else {
                    List<Stack> target;
                    if (container == BedrockInventory.PLAYER_INVENTORY) target = slots;
                    else if (container == BedrockInventory.ARMOR_WINDOW && SurvivalSlots.fitsArmor(slot, after)) {
                        target = armor;
                    } else if (container == BedrockInventory.UI_WINDOW && gridWidth != 0) {
                        target = grid;
                        slot -= gridStart;
                    } else if (container == windowId) {
                        target = window;
                        if (furnace && !validFurnaceChange(slot, before, after)) return null;
                    }
                    else return null;
                    if (slot < 0 || slot >= target.size() || !before.equals(target.get(slot))) return null;
                    target.set(slot, after);
                }
            } else {
                return null;
            }
            changeBalance(balance, before, after);
        }
        balance.values().removeIf(count -> count == 0);
        CraftingRecipe crafted = null;
        if (catalogue) {
            for (var entry : balance.entrySet()) {
                if (entry.getValue() <= 0) continue;
                var gained = entry.getKey();
                if (gained.metadata().uniqueId() != null || gained.damage() != 0) return null;
                if (!gained.metadata().equals(com.jaiden.steorra.api.item.ItemMetadata.EMPTY)
                        && BedrockItems.catalogue(world, runtimeIds).stream()
                        .noneMatch(item -> gained.equals(BedrockItems.resolve(world, item, runtimeIds)))) return null;
            }
        } else if (!balance.isEmpty()) {
            if (!outputAction) return null;
            crafted = applyRecipe(originalGrid, grid, gridWidth, balance);
            if (crafted == null) return null;
        }
        return new Result(new BuildingInventory(slots, cursor),
                new SurvivalSlots(armor, gridWidth == 2 ? grid : owned.handGrid(),
                        gridWidth == 3 ? grid : owned.tableGrid()),
                List.copyOf(window), List.copyOf(drops), crafted);
    }

    private static boolean isCraftingMarker(BedrockInventory.Action action) {
        Integer container = action.container();
        if (container == null) return false;
        return action.source() == BedrockInventory.Action.CONTAINER && container == BedrockInventory.UI_WINDOW
                && action.slot() == BedrockInventory.CRAFT_OUTPUT
                || action.source() == BedrockInventory.Action.CRAFTING && (container == -4 || container == -5);
    }

    private static boolean validFurnaceChange(int slot, Stack before, Stack after) {
        if (after.count() == 0) return true;
        return switch (slot) {
            case FurnaceState.INPUT -> FurnaceState.result(after).count() != 0;
            case FurnaceState.FUEL -> FurnaceState.acceptsFuel(after);
            case FurnaceState.OUTPUT -> before.sameKind(after) && before.count() >= after.count();
            default -> false;
        };
    }

    private static void changeBalance(HashMap<Stack, Integer> balance, Stack before, Stack after) {
        if (before.count() > 0) balance.merge(before.withCount(1), -before.count(), Integer::sum);
        if (after.count() > 0) balance.merge(after.withCount(1), after.count(), Integer::sum);
    }

    private static CraftingRecipe applyRecipe(List<Stack> original, List<Stack> submitted, int width,
                                       HashMap<Stack, Integer> balance) {
        int result = -1;
        for (var entry : balance.entrySet()) {
            if (entry.getValue() <= 0) continue;
            if (result != -1) return null;
            result = entry.getKey().materialIndex();
        }
        for (var recipe : CraftingRecipe.forOutput(result)) {
            if (!recipe.fitsGrid(width)) continue;
            Stack output = recipe.output();
            int count = balance.getOrDefault(output.withCount(1), 0);
            if (count <= 0 || count % output.count() != 0) continue;
            int crafts = count / output.count();
            if (crafts > CraftingRecipe.MAX_CRAFTS) continue;
            List<Stack> consumed = consume(recipe, original, width, crafts);
            if (consumed == null) {
                if (original.equals(submitted) && original.stream().noneMatch(stack -> stack.count() > 0)
                        && matchesRecipeBookCosts(recipe, balance, crafts)) return recipe;
                continue;
            }
            var expected = new HashMap<Stack, Integer>();
            expected.put(output.withCount(1), count);
            if (!submitted.equals(original)) {
                if (!submitted.equals(consumed)) continue;
                for (int i = 0; i < original.size(); i++) changeBalance(expected, original.get(i), consumed.get(i));
            }
            expected.values().removeIf(amount -> amount == 0);
            if (!expected.equals(balance)) continue;
            for (int i = 0; i < consumed.size(); i++) submitted.set(i, consumed.get(i));
            return recipe;
        }
        return null;
    }

    private static boolean matchesRecipeBookCosts(CraftingRecipe recipe, HashMap<Stack, Integer> balance, int crafts) {
        var costs = new HashMap<Integer, Integer>();
        for (var entry : balance.entrySet()) {
            var stack = entry.getKey();
            if (stack.equals(recipe.output().withCount(1))) continue;
            if (entry.getValue() >= 0 || stack.damage() != 0) return false;
            costs.merge(stack.materialIndex(), -entry.getValue(), Integer::sum);
        }
        return recipe.matchesCosts(costs, crafts);
    }

    static List<Stack> consume(CraftingRecipe recipe, List<Stack> grid, int width, int amount) {
        if (amount < 1 || amount > CraftingRecipe.MAX_CRAFTS || grid.size() != width * width) return null;
        if (recipe.shapeless()) {
            var costs = new HashMap<Integer, Integer>();
            var remaining = new ArrayList<Stack>(grid.size());
            for (Stack stack : grid) {
                if (stack.count() == 0) {
                    remaining.add(Stack.EMPTY);
                    continue;
                }
                if (stack.count() < amount) return null;
                costs.merge(stack.materialIndex(), amount, Integer::sum);
                remaining.add(stack.withCount(stack.count() - amount));
            }
            return recipe.matchesCosts(costs, amount) ? remaining : null;
        }
        var pattern = recipe.pattern();
        int columns = pattern.getFirst().length();
        for (int y = 0; y <= width - pattern.size(); y++) {
            for (int x = 0; x <= width - columns; x++) {
                for (boolean mirrored : new boolean[]{false, true}) {
                    var next = match(recipe, grid, width, amount, x, y, mirrored);
                    if (next != null) return next;
                }
            }
        }
        return null;
    }

    private static List<Stack> match(CraftingRecipe recipe, List<Stack> grid, int width, int amount,
                                     int x, int y, boolean mirrored) {
        var pattern = recipe.pattern();
        int columns = pattern.getFirst().length();
        var next = new ArrayList<Stack>(grid.size());
        for (int i = 0; i < grid.size(); i++) {
            int row = i / width - y;
            int column = i % width - x;
            char symbol = row >= 0 && row < pattern.size() && column >= 0 && column < columns
                    ? pattern.get(row).charAt(mirrored ? columns - 1 - column : column) : ' ';
            Stack stack = grid.get(i);
            if (symbol == ' ') {
                if (stack.count() != 0) return null;
                next.add(Stack.EMPTY);
            } else {
                if (stack.count() < amount || !recipe.materials(symbol).contains(stack.materialIndex())) return null;
                next.add(stack.withCount(stack.count() - amount));
            }
        }
        return next;
    }

    record Result(BuildingInventory inventory, SurvivalSlots owned, List<Stack> window, List<Stack> drops,
                  CraftingRecipe crafted) {}
}
