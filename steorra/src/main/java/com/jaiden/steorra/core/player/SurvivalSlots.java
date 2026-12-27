package com.jaiden.steorra.core.player;

import com.jaiden.steorra.core.player.BuildingInventory.Stack;

import java.util.Collections;
import java.util.List;

public record SurvivalSlots(List<Stack> armor, List<Stack> handGrid, List<Stack> tableGrid) {
    public static final int ARMOR_SIZE = 4;
    public static final SurvivalSlots EMPTY = new SurvivalSlots(Collections.nCopies(ARMOR_SIZE, Stack.EMPTY),
            Collections.nCopies(4, Stack.EMPTY), Collections.nCopies(9, Stack.EMPTY));
    private static final List<String> PARTS = List.of("helmet", "chestplate", "leggings", "boots");
    private static final java.util.Map<String, int[]> POINTS = java.util.Map.of(
            "minecraft:leather", new int[]{1, 3, 2, 1},
            "minecraft:golden", new int[]{2, 5, 3, 1},
            "minecraft:copper", new int[]{2, 4, 3, 1},
            "minecraft:chainmail", new int[]{2, 5, 4, 1},
            "minecraft:iron", new int[]{2, 6, 5, 2},
            "minecraft:diamond", new int[]{3, 8, 6, 3},
            "minecraft:netherite", new int[]{3, 8, 6, 3});

    public SurvivalSlots {
        armor = List.copyOf(armor);
        handGrid = List.copyOf(handGrid);
        tableGrid = List.copyOf(tableGrid);
        if (armor.size() != ARMOR_SIZE || handGrid.size() != 4 || tableGrid.size() != 9) {
            throw new IllegalArgumentException("Invalid survival slots");
        }
        for (int i = 0; i < armor.size(); i++) {
            if (!fitsArmor(i, armor.get(i))) throw new IllegalArgumentException("Armor in the wrong slot");
        }
    }

    public static int armorSlot(Stack stack) {
        if (stack.count() != 1) return -1;
        String name = ItemRegistry.MATERIALS.get(stack.materialIndex()).identifier();
        int split = name.lastIndexOf('_');
        if (split < 0 || !POINTS.containsKey(name.substring(0, split))) return -1;
        return PARTS.indexOf(name.substring(split + 1));
    }

    public static boolean fitsArmor(int slot, Stack stack) {
        return slot >= 0 && slot < ARMOR_SIZE && (stack.count() == 0 || armorSlot(stack) == slot);
    }

    private static int armorPoints(int slot, Stack stack) {
        String name = ItemRegistry.MATERIALS.get(stack.materialIndex()).identifier();
        return POINTS.get(name.substring(0, name.lastIndexOf('_')))[slot];
    }

    public int protection() {
        int points = 0;
        for (int slot = 0; slot < armor.size(); slot++) {
            if (armor.get(slot).count() > 0) points += armorPoints(slot, armor.get(slot));
        }
        return points;
    }

    public SurvivalSlots wearArmor(int wear) {
        return wearArmor(wear, -1);
    }

    public SurvivalSlots wearArmor(int wear, int thornsSlot) {
        var worn = new java.util.ArrayList<Stack>(armor.size());
        for (int slot = 0; slot < armor.size(); slot++)
            worn.add(armor.get(slot).wear(wear + (slot == thornsSlot ? 2 : 0)));
        return armor.equals(worn) ? this : new SurvivalSlots(worn, handGrid, tableGrid);
    }
}
