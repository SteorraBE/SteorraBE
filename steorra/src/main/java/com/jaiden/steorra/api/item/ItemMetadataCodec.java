package com.jaiden.steorra.api.item;

import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.ListTag;
import com.jaiden.steorra.api.nbt.NbtFormat;
import com.jaiden.steorra.api.nbt.NbtIo;
import com.jaiden.steorra.api.nbt.NbtType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class ItemMetadataCodec {
    public static final int MAX_BYTES = 16 * 1024;
    private ItemMetadataCodec() {}

    public static byte[] encode(ItemMetadata metadata) {
        if (metadata.equals(ItemMetadata.EMPTY)) return new byte[0];
        byte[] bytes = NbtIo.writeUnnamed(toTag(metadata), NbtFormat.LITTLE_ENDIAN);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Item metadata is too large");
        return bytes;
    }

    public static ItemMetadata decode(byte[] bytes) {
        if (bytes.length == 0) return ItemMetadata.EMPTY;
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Item metadata is too large");
        var document = NbtIo.read(bytes, NbtFormat.LITTLE_ENDIAN);
        if (!(document.root() instanceof CompoundTag tag)) throw new IllegalArgumentException("Invalid item metadata");
        return fromTag(tag);
    }

    public static CompoundTag toTag(ItemMetadata metadata) {
        var lore = metadata.lore().stream().map(com.jaiden.steorra.api.nbt.StringTag::new).toList();
        var enchants = new ArrayList<CompoundTag>();
        metadata.enchantments().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                enchants.add(CompoundTag.builder().putString("id", entry.getKey())
                        .putInt("level", entry.getValue()).build()));
        var out = CompoundTag.builder().putString("customId", metadata.customId()).putString("name", metadata.name())
                .put("lore", new ListTag(NbtType.STRING, lore))
                .put("persistent", metadata.persistentData())
                .put("customNbt", metadata.customNbt())
                .put("enchantments", new ListTag(NbtType.COMPOUND, enchants))
                .putBoolean("glow", metadata.glow()).putBoolean("unbreakable", metadata.unbreakable())
                .putInt("maxDurability", metadata.maxDurability()).putInt("maxStackSize", metadata.maxStackSize());
        if (metadata.uniqueId() != null) out.putString("uniqueId", metadata.uniqueId().toString());
        return out.build();
    }

    public static ItemMetadata fromTag(CompoundTag tag) {
        var lore = tag.getList("lore").value().stream()
                .map(value -> ((com.jaiden.steorra.api.nbt.StringTag) value).value()).toList();
        var enchantments = new LinkedHashMap<String, Integer>();
        for (var value : tag.getList("enchantments").value()) {
            var entry = (CompoundTag) value;
            enchantments.put(entry.getString("id"), entry.getInt("level"));
        }
        return new ItemMetadata(tag.contains("customId") ? tag.getString("customId") : "",
                tag.getString("name"), lore, tag.getCompound("persistent"),
                tag.getCompound("customNbt"), enchantments, tag.getBoolean("glow"),
                tag.getBoolean("unbreakable"), tag.getInt("maxDurability"),
                tag.contains("uniqueId") ? UUID.fromString(tag.getString("uniqueId")) : null,
                tag.getInt("maxStackSize"));
    }

    public static CompoundTag toBedrockTag(ItemMetadata metadata, int damage) {
        var out = CompoundTag.builder();
        metadata.customNbt().value().forEach(out::put);
        if (damage > 0) out.putInt("Damage", damage);
        if (!metadata.name().isEmpty() || !metadata.lore().isEmpty()) {
            var display = CompoundTag.builder();
            if (!metadata.name().isEmpty()) display.putString("Name", metadata.name());
            if (!metadata.lore().isEmpty()) display.put("Lore", new ListTag(NbtType.STRING,
                    metadata.lore().stream().map(com.jaiden.steorra.api.nbt.StringTag::new).toList()));
            out.put("display", display.build());
        }
        var enchants = new ArrayList<CompoundTag>();
        metadata.enchantments().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            int id = VanillaEnchantments.id(entry.getKey());
            if (id >= 0) enchants.add(CompoundTag.builder().putShort("id", (short) id)
                    .putShort("lvl", entry.getValue().shortValue()).build());
        });
        if (metadata.glow() && enchants.isEmpty()) enchants.add(CompoundTag.builder()
                .putShort("id", (short) 0).putShort("lvl", (short) 0).build());
        if (!enchants.isEmpty()) out.put("ench", new ListTag(NbtType.COMPOUND, enchants));
        if (metadata.unbreakable()) out.putBoolean("Unbreakable", true);
        if (!metadata.equals(ItemMetadata.EMPTY)) out.put("steorra", toTag(metadata));
        return out.build();
    }

    public static ItemMetadata fromBedrockTag(CompoundTag tag) {
        return tag.contains("steorra") ? fromTag(tag.getCompound("steorra")) : ItemMetadata.EMPTY;
    }
}
