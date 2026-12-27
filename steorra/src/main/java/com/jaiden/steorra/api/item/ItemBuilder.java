package com.jaiden.steorra.api.item;

import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ItemBuilder {
    private final int materialIndex;
    private int count = 1;
    private int damage;
    private String customId = "";
    private String name = "";
    private List<String> lore = List.of();
    private CompoundTag persistentData = CompoundTag.empty();
    private CompoundTag customNbt = CompoundTag.empty();
    private final Map<String, Integer> enchantments = new LinkedHashMap<>();
    private boolean glow;
    private boolean unbreakable;
    private int maxDurability;
    private UUID uniqueId;
    private int maxStackSize;

    private ItemBuilder(int materialIndex) { this.materialIndex = materialIndex; }
    public static ItemBuilder of(String identifier) { return new ItemBuilder(ItemRegistry.materialIndex(identifier)); }
    public static ItemBuilder of(int materialIndex) { return new ItemBuilder(materialIndex); }
    public ItemBuilder count(int count) { this.count = count; return this; }
    public ItemBuilder damage(int damage) { this.damage = damage; return this; }
    public ItemBuilder customId(String customId) { this.customId = customId; return this; }
    public ItemBuilder name(String name) { this.name = name; return this; }
    public ItemBuilder lore(List<String> lore) { this.lore = List.copyOf(lore); return this; }
    public ItemBuilder persistentData(CompoundTag data) { this.persistentData = data; return this; }
    public ItemBuilder customNbt(CompoundTag data) { this.customNbt = data; return this; }
    public ItemBuilder enchant(String identifier, int level) { enchantments.put(identifier, level); return this; }
    public ItemBuilder glow(boolean glow) { this.glow = glow; return this; }
    public ItemBuilder unbreakable(boolean unbreakable) { this.unbreakable = unbreakable; return this; }
    public ItemBuilder maxDurability(int value) { this.maxDurability = value; return this; }
    public ItemBuilder uniqueId(UUID value) { this.uniqueId = value; return this; }
    public ItemBuilder newUniqueId() { this.uniqueId = UUID.randomUUID(); return this; }
    public ItemBuilder maxStackSize(int value) { this.maxStackSize = value; return this; }
    public Stack build() {
        var nativeItem = customId.isEmpty() ? null : NativeItemRegistry.global().find(customId);
        if (nativeItem != null && nativeItem.baseMaterialIndex() != materialIndex)
            throw new IllegalArgumentException("Native item base material does not match builder material");
        int stackLimit = uniqueId != null ? 1
                : maxStackSize == 0 && nativeItem != null ? nativeItem.maxStackSize() : maxStackSize;
        return new Stack(materialIndex, count, damage, new ItemMetadata(customId, name, lore,
                persistentData, customNbt, enchantments, glow, unbreakable, maxDurability, uniqueId, stackLimit));
    }
}
