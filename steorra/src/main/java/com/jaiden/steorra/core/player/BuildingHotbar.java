package com.jaiden.steorra.core.player;

import com.jaiden.steorra.core.gameplay.block.MiningTool;

import java.util.Collections;
import java.util.List;

public record BuildingHotbar(int selectedSlot, List<Integer> counts) {
    public static final int SIZE = 9;

    public static final int STACK_SIZE = ItemRegistry.STACK_SIZE;
    public static final int OAK_DOOR_ITEM_ID = ItemRegistry.OAK_DOOR_ITEM_ID;
    public static final int FLINT_AND_STEEL_ITEM_ID = ItemRegistry.FLINT_AND_STEEL_ITEM_ID;
    public static final int BOW_ITEM_ID = ItemRegistry.BOW_ITEM_ID;
    public static final int ARROW_ITEM_ID = ItemRegistry.ARROW_ITEM_ID;
    public static final int BREAD_INDEX = ItemRegistry.BREAD_INDEX;
    public static final int WOODEN_PICKAXE_INDEX = ItemRegistry.WOODEN_PICKAXE_INDEX;
    public static final List<Material> MATERIALS = ItemRegistry.MATERIALS;

    public static int meleeDamage(int itemId) { return ItemRegistry.meleeDamage(itemId); }
    public static int materialIndex(String identifier) { return ItemRegistry.materialIndex(identifier); }

    public BuildingHotbar {
        counts = List.copyOf(counts);
        if (!validSlot(selectedSlot) || counts.size() != SIZE
                || counts.stream().anyMatch(count -> count < 0 || count > STACK_SIZE)) {
            throw new IllegalArgumentException("Invalid starter hotbar");
        }
    }

    public static BuildingHotbar starter() {
        return new BuildingHotbar(0, Collections.nCopies(SIZE, STACK_SIZE));
    }

    public static boolean validSlot(int slot) {
        return slot >= 0 && slot < SIZE;
    }

    public record Material(String identifier, int itemId, int nutrition, float saturation,
                           MiningTool miningTool, int maxDurability, boolean block, int maxStackSize) {
        public Material(String identifier, int itemId, int nutrition, float saturation,
                        MiningTool miningTool, int maxDurability, boolean block) {
            this(identifier, itemId, nutrition, saturation, miningTool, maxDurability, block,
                    miningTool.type() == MiningTool.ToolType.HAND ? STACK_SIZE : 1);
        }
        public Material(String identifier, int itemId) { this(identifier, itemId, true); }
        public Material(String identifier, int itemId, int maxStackSize) {
            this(identifier, itemId, 0, 0, MiningTool.HAND, 0, false, maxStackSize);
        }
        public Material(String identifier, int itemId, boolean block) {
            this(identifier, itemId, 0, 0, MiningTool.HAND, 0, block);
        }
        public Material(String identifier, int itemId, int nutrition, float saturation) {
            this(identifier, itemId, nutrition, saturation, MiningTool.HAND, 0, false);
        }
        public Material(String identifier, int itemId, MiningTool tool, int maxDurability) {
            this(identifier, itemId, 0, 0, tool, maxDurability, false);
        }
        public boolean edible() { return nutrition > 0; }
        public boolean alwaysEdible() {
            return identifier.equals("minecraft:golden_apple") || identifier.equals("minecraft:enchanted_golden_apple");
        }
        public boolean tool() { return miningTool.type() != MiningTool.ToolType.HAND; }
    }
}
