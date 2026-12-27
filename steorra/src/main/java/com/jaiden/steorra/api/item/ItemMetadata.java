package com.jaiden.steorra.api.item;

import com.jaiden.steorra.api.nbt.CompoundTag;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record ItemMetadata(String customId, String name, List<String> lore, CompoundTag persistentData,
                           CompoundTag customNbt, Map<String, Integer> enchantments,
                           boolean glow, boolean unbreakable, int maxDurability,
                           UUID uniqueId, int maxStackSize) {
    public static final ItemMetadata EMPTY = new ItemMetadata("", "", List.of(), CompoundTag.empty(),
            CompoundTag.empty(), Map.of(), false, false, 0, null, 0);

    public ItemMetadata {
        customId = Objects.requireNonNull(customId, "customId");
        name = Objects.requireNonNull(name, "name");
        if (!customId.isEmpty() && !customId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Custom item ID must be namespace:path");
        lore = List.copyOf(lore);
        persistentData = Objects.requireNonNull(persistentData, "persistentData");
        customNbt = Objects.requireNonNull(customNbt, "customNbt");
        enchantments = Map.copyOf(enchantments);
        if (name.length() > 256 || lore.size() > 32 || lore.stream().anyMatch(line -> line.length() > 256))
            throw new IllegalArgumentException("Item display text is too long");
        if (enchantments.size() > 32 || enchantments.entrySet().stream().anyMatch(entry ->
                entry.getKey().isBlank() || entry.getKey().length() > 128
                        || entry.getValue() < 1 || entry.getValue() > 255))
            throw new IllegalArgumentException("Invalid item enchantments");
        if (maxDurability < 0 || maxDurability > 65535 || maxStackSize < 0 || maxStackSize > 64)
            throw new IllegalArgumentException("Invalid item limits");
        if (uniqueId != null && maxStackSize > 1) throw new IllegalArgumentException("Unique items cannot stack");
    }

    public int stackLimit(int vanillaLimit) {
        return uniqueId != null ? 1 : maxStackSize == 0 ? vanillaLimit : maxStackSize;
    }

    public int durability(int vanillaDurability) {
        return maxDurability == 0 ? vanillaDurability : maxDurability;
    }
}
