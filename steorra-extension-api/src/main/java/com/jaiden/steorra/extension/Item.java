package com.jaiden.steorra.extension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record Item(String material, int count, int damage, String customId, String name,
                   List<String> lore, Map<String, Integer> enchantments, boolean glow,
                   boolean unbreakable, int durability, UUID uniqueId, int stackLimit,
                   String persistentData, String customNbt) {
    public static final Item EMPTY = new Item("minecraft:air", 0);

    public Item(String material, int count) {
        this(material, count, "");
    }

    public Item(String material, int count, String customId) {
        this(material, count, 0, customId, "", List.of(), Map.of(), false, false, 0, null, 0, "", "");
    }

    public Item {
        lore = List.copyOf(lore);
        enchantments = Map.copyOf(enchantments);
    }
}
