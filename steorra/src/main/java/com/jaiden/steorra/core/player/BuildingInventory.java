package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.item.EnchantmentRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record BuildingInventory(List<Stack> slots, Stack cursor) {
    public static final int SIZE = 36;

    public BuildingInventory {
        slots = List.copyOf(slots);
        if (slots.size() != SIZE || cursor == null) throw new IllegalArgumentException("Invalid building inventory");
    }

    public static BuildingInventory empty() {
        return new BuildingInventory(Collections.nCopies(SIZE, Stack.EMPTY), Stack.EMPTY);
    }

    public static BuildingInventory starter() {
        return fromHotbar(BuildingHotbar.starter());
    }

    public static BuildingInventory survivalFromHotbar(BuildingHotbar hotbar) {
        var slots = new ArrayList<>(fromHotbar(hotbar).slots());
        slots.set(9, new Stack(20, 16));
        slots.set(10, new Stack(21, 32));
        slots.set(11, new Stack(22, 4));
        slots.set(SIZE - 3, new Stack(ItemRegistry.materialIndex("minecraft:oak_log"), 4));
        slots.set(SIZE - 4, new Stack(ItemRegistry.materialIndex("minecraft:wheat_seeds"), 4));
        slots.set(SIZE - 2, new Stack(ItemRegistry.WOODEN_PICKAXE_INDEX, 1));
        return new BuildingInventory(slots, Stack.EMPTY).withStarterFood();
    }

    public static BuildingInventory fromHotbar(BuildingHotbar hotbar) {
        var slots = new ArrayList<>(Collections.nCopies(SIZE, Stack.EMPTY));
        for (int slot = 0; slot < BuildingHotbar.SIZE; slot++) {
            slots.set(slot, Stack.of(slot, hotbar.counts().get(slot)));
        }
        return new BuildingInventory(slots, Stack.EMPTY);
    }

    public BuildingInventory withSlot(int slot, Stack stack) {
        var changed = new ArrayList<>(slots);
        changed.set(slot, stack);
        return new BuildingInventory(changed, cursor);
    }

    BuildingInventory withStarterFood() {
        if (slots.stream().anyMatch(item -> item.materialIndex() == ItemRegistry.BREAD_INDEX)) return this;
        var bread = new Stack(ItemRegistry.BREAD_INDEX, 8);
        return slots.getLast().count() == 0 ? withSlot(SIZE - 1, bread) : insert(bread).inventory();
    }

    public Insertion insert(Stack stack) {
        if (stack.count() == 0) return new Insertion(this, Stack.EMPTY);
        int remaining = stack.count();
        var changed = new ArrayList<>(slots);
        for (int slot = 0; slot < SIZE && remaining != 0; slot++) {
            var current = changed.get(slot);
            if (!current.sameKind(stack)) continue;
            int moved = Math.min(remaining, stack.maxStackSize() - current.count());
            if (moved <= 0) continue;
            changed.set(slot, current.withCount(current.count() + moved));
            remaining -= moved;
        }
        for (int slot = 0; slot < SIZE && remaining != 0; slot++) {
            if (changed.get(slot).count() != 0) continue;
            int moved = Math.min(remaining, stack.maxStackSize());
            changed.set(slot, stack.withCount(moved));
            remaining -= moved;
        }
        return new Insertion(new BuildingInventory(changed, cursor), stack.withCount(remaining));
    }

    public BuildingInventory returnCursor() {
        if (cursor.count() == 0) return this;
        var result = insert(cursor);
        return new BuildingInventory(result.inventory().slots(), result.remainder());
    }

    public record Insertion(BuildingInventory inventory, Stack remainder) {}

    public BuildingInventory withoutCursor() {
        return cursor.equals(Stack.EMPTY) ? this : new BuildingInventory(slots, Stack.EMPTY);
    }

    public record Stack(int materialIndex, int count, int damage, ItemMetadata metadata) {
        public static final Stack EMPTY = new Stack(-1, 0);

        public Stack(int materialIndex, int count) { this(materialIndex, count, 0); }
        public Stack(int materialIndex, int count, int damage) {
            this(materialIndex, count, damage, ItemMetadata.EMPTY);
        }

        public Stack {
            if (metadata == null) throw new IllegalArgumentException("Item metadata cannot be null");
            if (materialIndex == -1 ? count != 0 : materialIndex < 0
                    || materialIndex >= ItemRegistry.MATERIALS.size() || count <= 0
                    || count > metadata.stackLimit(ItemRegistry.MATERIALS.get(materialIndex).maxStackSize())) {
                throw new IllegalArgumentException("Invalid building stack");
            }
            if (materialIndex == -1 && (damage != 0 || !metadata.equals(ItemMetadata.EMPTY)))
                throw new IllegalArgumentException("Empty stack cannot have item data");
            int durability = materialIndex < 0 ? 0 : metadata.durability(ItemRegistry.MATERIALS.get(materialIndex).maxDurability());
            if (damage < 0 || damage >= Math.max(1, durability)) {
                throw new IllegalArgumentException("Invalid item damage");
            }
        }

        public Stack withCount(int newCount) {
            return newCount == 0 ? EMPTY : new Stack(materialIndex, newCount, damage, metadata);
        }

        public Stack withMetadata(ItemMetadata updated) {
            return count == 0 ? EMPTY : new Stack(materialIndex, count, damage, updated);
        }

        public boolean sameKind(Stack other) {
            return other != null && materialIndex == other.materialIndex && damage == other.damage
                    && metadata.equals(other.metadata);
        }

        public int maxStackSize() {
            return count == 0 ? 0 : metadata.stackLimit(ItemRegistry.MATERIALS.get(materialIndex).maxStackSize());
        }

        public Stack wear(int amount) {
            if (amount < 0) throw new IllegalArgumentException("Negative durability cost");
            if (count == 0 || amount == 0) return this;
            int maximum = metadata.durability(ItemRegistry.MATERIALS.get(materialIndex).maxDurability());
            if (maximum == 0 || metadata.unbreakable()) return this;
            if (metadata.enchantments().isEmpty()) {
                return amount >= maximum - damage ? EMPTY : new Stack(materialIndex, count, damage + amount, metadata);
            }
            int worn = damage;
            for (int point = 0; point < Math.min(amount, maximum); point++) {
                if (EnchantmentRegistry.global().wear(this) && ++worn >= maximum) return EMPTY;
            }
            return worn == damage ? this : new Stack(materialIndex, count, worn, metadata);
        }

        public static Stack of(int materialIndex, int count) {
            return count == 0 ? EMPTY : new Stack(materialIndex, count);
        }
    }
}
