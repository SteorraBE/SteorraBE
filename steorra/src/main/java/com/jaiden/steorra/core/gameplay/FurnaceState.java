package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;

import java.util.List;

public record FurnaceState(List<Stack> slots, int progress, int fuelLeft, int fuelDuration, int experience) {
    public static final String LIT_BLOCK = "minecraft:lit_furnace";

    public static boolean isFurnace(String identifier) {
        return CraftingRecipe.FURNACE_BLOCK.equals(identifier) || LIT_BLOCK.equals(identifier);
    }

    public static final int INPUT = 0;
    public static final int FUEL = 1;
    public static final int OUTPUT = 2;
    public static final int COOK_TICKS = 200;
    public static final FurnaceState EMPTY = new FurnaceState(List.of(Stack.EMPTY, Stack.EMPTY, Stack.EMPTY), 0, 0, 0);

    public FurnaceState(List<Stack> slots, int progress, int fuelLeft, int fuelDuration) {
        this(slots, progress, fuelLeft, fuelDuration, 0);
    }

    public FurnaceState {
        slots = List.copyOf(slots);
        if (experience < 0 || slots.size() != 3 || progress < 0 || progress >= COOK_TICKS
                || fuelDuration < 0 || fuelLeft < 0 || fuelLeft > fuelDuration) {
            throw new IllegalArgumentException("Invalid furnace state");
        }
    }

    public FurnaceState withSlots(List<Stack> next) {
        int nextProgress = next.get(INPUT).materialIndex() == slots.get(INPUT).materialIndex() ? progress : 0;
        return new FurnaceState(next, nextProgress, fuelLeft, fuelDuration, experience);
    }

    public FurnaceState withPlayerSlots(List<Stack> next) {
        var updated = withSlots(next);
        int remaining = next.get(OUTPUT).count();
        if (remaining >= slots.get(OUTPUT).count() || experience <= remaining) return updated;
        return new FurnaceState(next, updated.progress, fuelLeft, fuelDuration, remaining);
    }

    public boolean active() { return progress > 0 || fuelLeft > 0 || canSmelt() && burnTicks(slots.get(FUEL)) > 0; }

    private boolean canSmelt() {
        Stack result = result(slots.get(INPUT));
        Stack output = slots.get(OUTPUT);
        return result.count() > 0 && (output.count() == 0 || output.sameKind(result)
                && output.count() + result.count() <= ItemRegistry.MATERIALS.get(result.materialIndex()).maxStackSize());
    }

    public FurnaceState tick() {
        List<Stack> next = slots;
        int left = fuelLeft;
        int duration = fuelDuration;
        int earned = experience;
        boolean cooking = canSmelt();
        if (cooking && left == 0) {
            var fuel = slots.get(FUEL);
            left = burnTicks(fuel);
            if (left > 0) {
                duration = left;
                next = new java.util.ArrayList<>(slots);
                next.set(FUEL, fuel.materialIndex() == ItemRegistry.materialIndex(Bucket.LAVA.item())
                        ? new Stack(ItemRegistry.materialIndex(Bucket.EMPTY.item()), 1)
                        : fuel.withCount(fuel.count() - 1));
            }
        }
        int cooked = cooking && left > 0 ? progress + 1 : Math.max(0, progress - 2);
        if (cooked == COOK_TICKS) {
            Stack input = slots.get(INPUT);
            Stack result = result(input);
            if (next == slots) next = new java.util.ArrayList<>(slots);
            if (input.materialIndex() == ItemRegistry.materialIndex("minecraft:wet_sponge")
                    && next.get(FUEL).materialIndex() == ItemRegistry.materialIndex(Bucket.EMPTY.item())
                    && next.get(FUEL).count() == 1) {
                next.set(FUEL, new Stack(ItemRegistry.materialIndex(Bucket.WATER.item()), 1));
            }
            next.set(INPUT, input.withCount(input.count() - 1));
            next.set(OUTPUT, result.withCount(slots.get(OUTPUT).count() + result.count()));
            earned = (int) Math.min(Integer.MAX_VALUE, (long) earned + result.count());
            cooked = 0;
        }
        return new FurnaceState(next, cooked, Math.max(0, left - 1), duration, earned);
    }

    public static Stack result(Stack input) {
        return CraftingRecipe.smelt(input.materialIndex());
    }

    public static boolean acceptsFuel(Stack stack) {
        return burnTicks(stack) > 0 || stack.count() == 1
                && stack.materialIndex() == ItemRegistry.materialIndex(Bucket.EMPTY.item());
    }

    private static boolean wooden(String name, String suffix) {
        return name.endsWith(suffix)
                && ItemRegistry.materialIndex(name.substring(0, name.length() - suffix.length()) + "_planks") >= 0;
    }

    public static int burnTicks(Stack fuel) {
        if (fuel.count() == 0) return 0;
        String name = ItemRegistry.MATERIALS.get(fuel.materialIndex()).identifier();
        if (name.startsWith("minecraft:crimson_") || name.startsWith("minecraft:warped_")) return 0;
        if (name.endsWith("_sapling") || name.endsWith("_sign")) return 200;
        if (name.equals("minecraft:wooden_door") || wooden(name, "_door")) return 200;
        if (wooden(name, "_fence_gate") || wooden(name, "_trapdoor") || wooden(name, "_pressure_plate")) return 300;
        if (name.endsWith("_log") || name.endsWith("_wood") || name.endsWith("_planks") || name.endsWith("_fence")) return 300;
        if (name.endsWith("_slab") || name.endsWith("_stairs")) {
            String base = name.substring(0, name.lastIndexOf('_'));
            if (ItemRegistry.materialIndex(base + "_planks") >= 0 || base.equals("minecraft:bamboo_mosaic"))
                return name.endsWith("_slab") ? 150 : 300;
        }
        return switch (name) {
            case "minecraft:lava_bucket" -> 20000;
            case "minecraft:wooden_sword", "minecraft:wooden_pickaxe", "minecraft:wooden_axe",
                    "minecraft:wooden_shovel", "minecraft:wooden_hoe" -> 200;
            case "minecraft:chest", "minecraft:trapped_chest", "minecraft:crafting_table",
                    "minecraft:bookshelf", "minecraft:ladder", "minecraft:bow", "minecraft:fishing_rod",
                    "minecraft:barrel", "minecraft:trapdoor", "minecraft:wooden_pressure_plate",
                    "minecraft:fence_gate", "minecraft:composter", "minecraft:crossbow" -> 300;
            case "minecraft:coal", "minecraft:charcoal" -> 1600;
            case "minecraft:blaze_rod" -> 2400;
            case "minecraft:dried_kelp_block" -> 4000;
            case "minecraft:bamboo" -> 50;
            case "minecraft:coal_block" -> 16000;
            case "minecraft:stick" -> 100;
            default -> 0;
        };
    }
}
