package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerInventory;
import com.jaiden.steorra.core.player.SurvivalSlots;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EquipmentWorkstation {
    public static final String TABLE = "minecraft:enchanting_table";
    public static final String ANVIL = "minecraft:anvil";

    public static final String BOOK = "minecraft:enchanted_book";
    private static final List<String> BOOK_KEYS = List.of("protection", "fire_protection", "projectile_protection",
            "blast_protection", "thorns", "respiration", "feather_falling", "sharpness", "smite", "fire_aspect",
            "knockback", "looting", "power", "punch", "flame", "infinity", "efficiency", "fortune",
            "silk_touch", "lure", "luck_of_the_sea", "unbreaking");

    private EquipmentWorkstation() {}

    public static boolean isAnvil(String id) {
        return ANVIL.equals(id) || "minecraft:chipped_anvil".equals(id) || "minecraft:damaged_anvil".equals(id);
    }

    public static void wearAnvil(World world, BlockPosition pos, String expected) {
        var before = BlockAttachments.state(world, pos);
        if (!before.identifier().equals(expected) || !isAnvil(expected)) return;
        var registry = world.blockStates();
        var next = switch (expected) {
            case ANVIL -> "minecraft:chipped_anvil";
            case "minecraft:chipped_anvil" -> "minecraft:damaged_anvil";
            default -> "minecraft:air";
        };
        var after = registry.findState(next, before.properties()).orElse(registry.type(next).defaultState());
        world.compareAndSetBlockStateId(pos, registry.stateId(before), registry.stateId(after));
    }

    public static boolean canRename(PlayerInventory inventory) {
        var held = inventory.held();
        return held.count() > 0 && held.metadata().customId().isEmpty() && held.metadata().uniqueId() == null
                && inventory.contents().cursor().count() == 0;
    }

    public static WorkstationOffer rename(PlayerInventory inventory, String name) {
        if (!canRename(inventory) || name == null || name.length() > 50
                || name.chars().anyMatch(Character::isISOControl) || name.indexOf('\u00a7') >= 0) return null;
        var held = inventory.held();
        var m = held.metadata();
        name = name.strip();
        if (m.name().equals(name)) return null;
        var updated = held.withMetadata(new ItemMetadata(m.customId(), name, m.lore(), m.persistentData(), m.customNbt(),
                m.enchantments(), m.glow(), m.unbreakable(), m.maxDurability(), m.uniqueId(), m.maxStackSize()));
        return new WorkstationOffer(name.isEmpty() ? "Remove name" : "Rename item", 1,
                inventory.contents().withSlot(inventory.selectedSlot(), updated));
    }

    public static int bookshelves(World world, BlockPosition table) {
        int count = 0;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
            int x = table.x() + dx, z = table.z() + dz;
            if (world.loadedChunk(x >> 4, z >> 4).isEmpty()) continue;
            int gapX = table.x() + dx / 2, gapZ = table.z() + dz / 2;
            if (world.loadedChunk(gapX >> 4, gapZ >> 4).isEmpty()) continue;
            for (int y = table.y(); y <= Math.min(table.y() + 1, world.settings().maxY()); y++) {
                if (world.blockState(x, y, z).identifier().equals("minecraft:bookshelf")
                        && world.blockState(gapX, y, gapZ).identifier().equals("minecraft:air") && ++count == 15)
                    return count;
            }
        }
        return count;
    }

    public static List<WorkstationOffer> offers(String station, PlayerInventory inventory, int shelves) {
        Stack held = inventory.held();
        if (held.count() != 1 || held.metadata().unbreakable() || !held.metadata().customId().isEmpty()
                || inventory.contents().cursor().count() != 0) return List.of();
        var material = ItemRegistry.MATERIALS.get(held.materialIndex());
        int max = held.metadata().durability(material.maxDurability());
        boolean book = material.identifier().equals("minecraft:book") && held.metadata().equals(ItemMetadata.EMPTY);
        boolean enchantedBook = material.identifier().equals(BOOK);
        if (max <= 0 && !(book && station.equals(TABLE)) && !(enchantedBook && isAnvil(station))) return List.of();
        var options = new ArrayList<WorkstationOffer>();
        String name = material.identifier().substring("minecraft:".length());
        if (station.equals(TABLE) && held.metadata().enchantments().isEmpty()) {
            int tier = shelves >= 15 ? 3 : shelves >= 5 ? 2 : 1;
            for (String enchant : book ? BOOK_KEYS : applicable(held, name)) {
                int level = Math.min(tier, limit(enchant));
                BuildingInventory paid = WorkstationOffer.consume(inventory.contents(), "minecraft:lapis_lazuli", level);
                if (paid == null) continue;
                var result = enchanted(book ? new Stack(ItemRegistry.materialIndex(BOOK), 1) : held, Map.of("minecraft:" + enchant, level), held.damage());
                options.add(new WorkstationOffer(enchant.replace('_', ' ') + " " + level + " / " + level + " lapis",
                        level, paid.withSlot(inventory.selectedSlot(), result)));
            }
        } else if (isAnvil(station)) {
            String repair = repairMaterial(name);
            if (repair != null && held.damage() > 0) {
                int unit = Math.max(1, max / 4);
                int needed = Math.ceilDiv(held.damage(), unit);
                for (int n = 1; n <= needed; n++) {
                    var paid = WorkstationOffer.consume(inventory.contents(), "minecraft:" + repair, n);
                    if (paid == null) break;
                    var result = new Stack(held.materialIndex(), 1, Math.max(0, held.damage() - unit * n), held.metadata());
                    options.add(new WorkstationOffer("Repair with " + n + " " + repair.replace('_', ' ') + " / "
                            + (max - result.damage()) + " of " + max, n, paid.withSlot(inventory.selectedSlot(), result)));
                }
            }
            for (int slot = 0; slot < BuildingInventory.SIZE; slot++) {
                var donor = inventory.contents().slots().get(slot);
                boolean fromBook = donor.materialIndex() == ItemRegistry.materialIndex(BOOK);
                if (slot == inventory.selectedSlot() || (!fromBook && donor.materialIndex() != held.materialIndex())
                        || donor.count() != 1 || protectedItem(donor.metadata())) continue;
                Stack merged = combine(held, donor, name, max);
                if (merged.equals(held)) continue;
                var paid = inventory.contents().withSlot(slot, Stack.EMPTY).withSlot(inventory.selectedSlot(), merged);
                String label = fromBook ? "Apply book from slot " + (slot + 1)
                        : "Combine with slot " + (slot + 1) + " / " + (max - merged.damage()) + " of " + max;
                options.add(new WorkstationOffer(label, 2, paid));
            }
        }
        return List.copyOf(options);
    }

    private static boolean protectedItem(ItemMetadata m) {
        return !m.customId().isEmpty() || m.uniqueId() != null || m.unbreakable() || m.maxDurability() != 0
                || !m.persistentData().value().isEmpty() || !m.customNbt().value().isEmpty()
                || !m.name().isEmpty() || !m.lore().isEmpty() || m.glow()
                || m.enchantments().keySet().stream().anyMatch(key -> !key.startsWith("minecraft:") && key.contains(":"));
    }

    private static Stack combine(Stack held, Stack donor, String name, int max) {
        int damage = donor.materialIndex() == ItemRegistry.materialIndex(BOOK) ? held.damage()
                : Math.max(0, held.damage() - (max - donor.damage()) - max * 12 / 100);
        var enchants = new LinkedHashMap<>(held.metadata().enchantments());
        for (String key : applicable(held, name)) {
            String full = "minecraft:" + key;
            int level = donor.metadata().enchantments().getOrDefault(full, donor.metadata().enchantments().getOrDefault(key, 0));
            if (level == 0 || conflicts(enchants, key)) continue;
            String target = enchants.containsKey(key) ? key : full;
            int old = enchants.getOrDefault(target, 0);
            if (old >= limit(key) || old > level || old == 0 && enchants.size() >= 32) continue;
            enchants.put(target, Math.min(limit(key), level == old ? level + 1 : level));
        }
        return enchanted(held, enchants, damage);
    }

    private static boolean conflicts(Map<String, Integer> enchants, String key) {
        String other = switch (key) {
            case "silk_touch" -> "fortune";
            case "fortune" -> "silk_touch";
            case "sharpness" -> "smite";
            case "smite" -> "sharpness";
            case "infinity" -> "mending";
            default -> "";
        };
        if (!other.isEmpty() && (enchants.containsKey(other) || enchants.containsKey("minecraft:" + other))) return true;
        if (key.endsWith("protection")) {
            for (String entry : enchants.keySet())
                if (entry.endsWith("protection") && !entry.equals(key) && !entry.equals("minecraft:" + key)) return true;
        }
        return false;
    }

    private static Stack enchanted(Stack item, Map<String, Integer> enchantments, int damage) {
        var m = item.metadata();
        return new Stack(item.materialIndex(), 1, damage, new ItemMetadata(m.customId(), m.name(), m.lore(),
                m.persistentData(), m.customNbt(), enchantments, m.glow(), m.unbreakable(), m.maxDurability(),
                m.uniqueId(), m.maxStackSize()));
    }

    private static int limit(String key) {
        return switch (key) {
            case "sharpness", "smite", "power", "efficiency" -> 5;
            case "protection", "blast_protection", "projectile_protection", "fire_protection", "feather_falling" -> 4;
            case "knockback", "punch", "fire_aspect" -> 2;
            case "silk_touch", "infinity", "flame" -> 1;
            default -> 3;
        };
    }

    private static List<String> applicable(Stack held, String name) {
        if (name.equals("enchanted_book")) return BOOK_KEYS;
        var keys = new ArrayList<String>();
        int armor = SurvivalSlots.armorSlot(held);
        if (armor >= 0) {
            keys.addAll(List.of("protection", "fire_protection", "projectile_protection", "blast_protection", "thorns"));
            if (armor == 0) keys.add("respiration");
            if (armor == 3) keys.add("feather_falling");
        } else if (name.endsWith("_sword")) {
            keys.addAll(List.of("sharpness", "smite", "fire_aspect", "knockback", "looting"));
        } else if (name.equals("fishing_rod")) {
            keys.addAll(List.of("lure", "luck_of_the_sea"));
        } else if (name.equals("bow")) {
            keys.addAll(List.of("power", "punch", "flame", "infinity"));
        } else if (name.endsWith("_pickaxe") || name.endsWith("_axe") || name.endsWith("_shovel")) {
            keys.addAll(List.of("efficiency", "fortune", "silk_touch"));
        }
        keys.add("unbreaking");
        return keys;
    }

    private static String repairMaterial(String name) {
        return switch (name.split("_", 2)[0]) {
            case "golden" -> "gold_ingot";
            case "iron", "chainmail" -> "iron_ingot";
            case "copper" -> "copper_ingot";
            case "leather" -> "leather";
            case "diamond" -> "diamond";
            case "netherite" -> "netherite_ingot";
            case "stone" -> "cobblestone";
            case "wooden" -> "oak_planks";
            default -> null;
        };
    }
}
