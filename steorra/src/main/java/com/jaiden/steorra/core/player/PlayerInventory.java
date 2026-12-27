package com.jaiden.steorra.core.player;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record PlayerInventory(int selectedSlot, BuildingInventory contents, SurvivalSlots equipment) {
    public PlayerInventory {
        if (!BuildingHotbar.validSlot(selectedSlot)) throw new IllegalArgumentException("Invalid hotbar slot");
        Objects.requireNonNull(contents, "contents");
        Objects.requireNonNull(equipment, "equipment");
    }

    public static PlayerInventory starter() {
        return new PlayerInventory(0, BuildingInventory.survivalFromHotbar(BuildingHotbar.starter()), SurvivalSlots.EMPTY);
    }

    public List<BuildingInventory.Stack> hotbar() {
        return contents.slots().subList(0, BuildingHotbar.SIZE);
    }

    public BuildingInventory.Stack held() {
        return contents.slots().get(selectedSlot);
    }

    public BuildingInventory active(int mode) { return contents; }
    public BuildingInventory survival() { return contents; }
    public BuildingInventory creative() { return contents; }
    public List<BuildingInventory.Stack> hotbar(int mode) { return hotbar(); }
    public BuildingInventory.Stack held(int mode) { return held(); }

    PlayerInventory select(int slot) {
        return slot == selectedSlot ? this : new PlayerInventory(slot, contents, equipment);
    }

    PlayerInventory withContents(BuildingInventory updated) {
        return new PlayerInventory(selectedSlot, updated, equipment);
    }

    public List<BuildingInventory.Stack> survivalContents() {
        var items = new ArrayList<>(contents.slots());
        items.add(contents.cursor());
        items.addAll(equipment.armor());
        items.addAll(equipment.handGrid());
        items.addAll(equipment.tableGrid());
        items.removeIf(stack -> stack.count() == 0);
        return List.copyOf(items);
    }

    public record GridReturn(PlayerInventory inventory, List<BuildingInventory.Stack> overflow) {}

    public GridReturn closeWindow(int width, boolean canDrop) {
        if (width != 0 && width != 2 && width != 3) throw new IllegalArgumentException("Invalid grid width");
        var returned = contents.returnCursor();
        var cursorOverflow = returned.cursor();
        boolean dropCursor = canDrop && cursorOverflow.count() != 0;
        if (dropCursor) returned = returned.withoutCursor();
        var state = returned.equals(contents) ? this : withContents(returned);
        var result = width == 0 ? new GridReturn(state, List.of()) : state.returnGrid(width, canDrop);
        if (!dropCursor) return result;
        var overflow = new ArrayList<BuildingInventory.Stack>();
        overflow.add(cursorOverflow);
        overflow.addAll(result.overflow());
        return new GridReturn(result.inventory(), List.copyOf(overflow));
    }

    public GridReturn returnGrid(int width, boolean canDrop) {
        var grid = switch (width) {
            case 2 -> equipment.handGrid();
            case 3 -> equipment.tableGrid();
            default -> throw new IllegalArgumentException("Invalid crafting grid width");
        };
        if (grid.stream().allMatch(stack -> stack.count() == 0)) return new GridReturn(this, List.of());
        var remainder = new ArrayList<BuildingInventory.Stack>(grid.size());
        var overflow = new ArrayList<BuildingInventory.Stack>();
        var updated = contents;
        for (var stack : grid) {
            var inserted = updated.insert(stack);
            updated = inserted.inventory();
            var left = inserted.remainder();
            if (canDrop && left.count() > 0) {
                overflow.add(left);
                left = BuildingInventory.Stack.EMPTY;
            }
            remainder.add(left);
        }
        var owned = new SurvivalSlots(equipment.armor(), width == 2 ? remainder : equipment.handGrid(),
                width == 3 ? remainder : equipment.tableGrid());
        return new GridReturn(new PlayerInventory(selectedSlot, updated, owned), List.copyOf(overflow));
    }

    BuildingHotbar legacyHotbar() {
        return new BuildingHotbar(selectedSlot, hotbar().stream().map(BuildingInventory.Stack::count).toList());
    }
}
