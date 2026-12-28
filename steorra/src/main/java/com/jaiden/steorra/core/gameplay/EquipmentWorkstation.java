package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SurvivalSlots;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EquipmentWorkstation {
    public static final String TABLE = "minecraft:enchanting_table";
    public static final String ANVIL = "minecraft:anvil";

    public static final String BOOK = "minecraft:enchanted_book";
    private static final List<String> TABLE_KEYS = List.of("protection", "fire_protection", "projectile_protection",
            "blast_protection", "thorns", "respiration", "feather_falling", "sharpness", "smite", "fire_aspect",
            "knockback", "looting", "power", "punch", "flame", "infinity", "efficiency", "fortune",
            "silk_touch", "lure", "luck_of_the_sea", "unbreaking", "aqua_affinity", "depth_strider",
            "bane_of_arthropods");
    private static final List<String> TREASURE = List.of("mending", "frost_walker", "soul_speed",
            "swift_sneak", "binding", "vanishing");
    private static final List<String> BOOK_KEYS = java.util.stream.Stream.concat(TABLE_KEYS.stream(), TREASURE.stream()).toList();

    public static Stack fishingBook(int roll) {
        String key = BOOK_KEYS.get(Math.floorMod(roll, BOOK_KEYS.size()));
        return enchanted(new Stack(ItemRegistry.materialIndex(BOOK), 1),
                Map.of("minecraft:" + key, Math.min(2, limit(key))), 0);
    }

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
        if (registry.findType(next).isEmpty()) return;
        var after = registry.findState(next, before.properties()).orElse(registry.type(next).defaultState());
        world.compareAndSetBlockStateId(pos, registry.stateId(before), registry.stateId(after));
    }

    private static Stack rename(Stack item, String name) {
        var m = item.metadata();
        if (!m.customId().isEmpty() || m.uniqueId() != null || name.length() > 50
                || name.chars().anyMatch(Character::isISOControl) || name.indexOf('\u00a7') >= 0) return null;
        name = name.strip();
        if (m.name().equals(name)) return null;
        return item.withMetadata(new ItemMetadata(m.customId(), name, m.lore(), m.persistentData(), m.customNbt(),
                m.enchantments(), m.glow(), m.unbreakable(), m.maxDurability(), m.uniqueId(), m.maxStackSize()));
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

    public record EnchantChoice(Stack result, String key, int level, int required, int cost) {}

    public static List<EnchantChoice> enchantments(Stack held, int shelves, long seed) {
        if (held.count() != 1 || held.metadata().unbreakable() || !held.metadata().customId().isEmpty()
                || !held.metadata().enchantments().isEmpty()) return List.of();
        var material = ItemRegistry.MATERIALS.get(held.materialIndex());
        boolean book = material.identifier().equals("minecraft:book") && held.metadata().equals(ItemMetadata.EMPTY);
        if (!book && held.metadata().durability(material.maxDurability()) <= 0) return List.of();
        var keys = new ArrayList<>(book ? TABLE_KEYS : applicable(held, material.identifier().substring(10)));
        keys.removeAll(TREASURE);
        shelves = Math.clamp(shelves, 0, 15);
        if (keys.isEmpty()) return List.of();
        var random = new java.util.Random(seed + held.materialIndex());
        java.util.Collections.shuffle(keys, random);
        int base = 1 + random.nextInt(8) + shelves / 2 + random.nextInt(shelves + 1);
        int[] levels = {Math.max(base / 3, 1), base * 2 / 3 + 1, Math.max(base, shelves * 2)};
        var choices = new ArrayList<EnchantChoice>();
        for (int i = 0; i < 3; i++) {
            String key = keys.get(i % keys.size());
            int power = levels[i] + random.nextInt(4);
            int level = Math.min(limit(key), 1 + power / 8);
            var enchants = new LinkedHashMap<String, Integer>();
            enchants.put("minecraft:" + key, level);
            for (int j = 1; j < keys.size() && enchants.size() < 3; j++) {
                String bonus = keys.get((i + j) % keys.size());
                if (conflicts(enchants, bonus)) continue;
                if (random.nextInt(50) >= power) break;
                power /= 2;
                enchants.put("minecraft:" + bonus, Math.min(limit(bonus), 1 + power / 8));
            }
            var output = enchanted(book ? new Stack(ItemRegistry.materialIndex(BOOK), 1) : held,
                    enchants, held.damage());
            choices.add(new EnchantChoice(output, key, level, Math.max(i + 1, levels[i]), i + 1));
        }
        return List.copyOf(choices);
    }

    public record AnvilResult(Stack output, Stack remainder, int levels) {}

    public static AnvilResult anvil(Stack input, Stack material, String newName) {
        if (input.count() == 0) return null;
        Stack output = input;
        int levels = 0;
        if (material.count() > 0) {
            if (input.count() != 1 || input.metadata().unbreakable() || !input.metadata().customId().isEmpty()) return null;
            var type = ItemRegistry.MATERIALS.get(input.materialIndex());
            int max = input.metadata().durability(type.maxDurability());
            if (max <= 0 && !type.identifier().equals(BOOK)) return null;
            String name = type.identifier().substring("minecraft:".length());
            String repair = repairMaterial(name);
            if (repair != null && input.damage() > 0 && material.metadata().equals(ItemMetadata.EMPTY)
                    && material.materialIndex() == ItemRegistry.materialIndex("minecraft:" + repair)) {
                int unit = Math.max(1, max / 4);
                levels = Math.min(material.count(), Math.ceilDiv(input.damage(), unit));
                output = new Stack(input.materialIndex(), 1, Math.max(0, input.damage() - unit * levels), input.metadata());
                material = material.withCount(material.count() - levels);
            } else {
                boolean book = material.materialIndex() == ItemRegistry.materialIndex(BOOK);
                if ((!book && material.materialIndex() != input.materialIndex()) || material.count() != 1
                        || protectedItem(material.metadata())) return null;
                output = combine(input, material, name, max);
                if (output.equals(input)) return null;
                material = Stack.EMPTY;
                levels = 2;
            }
        }
        if (newName != null && !newName.equals(input.metadata().name())) {
            output = rename(output, newName);
            if (output == null) return null;
            levels++;
        }
        return levels == 0 ? null : new AnvilResult(output, material, levels);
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

    private static int conflictGroup(String key) {
        return switch (key) {
            case "protection", "fire_protection", "blast_protection", "projectile_protection" -> 1;
            case "sharpness", "smite", "bane_of_arthropods" -> 2;
            case "silk_touch", "fortune" -> 3;
            case "infinity", "mending" -> 4;
            case "depth_strider", "frost_walker" -> 5;
            default -> 0;
        };
    }

    private static boolean conflicts(Map<String, Integer> enchants, String key) {
        int group = conflictGroup(key);
        if (group == 0) return false;
        for (String entry : enchants.keySet()) {
            String existing = entry.startsWith("minecraft:") ? entry.substring(10) : entry;
            if (!key.equals(existing) && conflictGroup(existing) == group) return true;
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
            case "sharpness", "smite", "bane_of_arthropods", "power", "efficiency" -> 5;
            case "protection", "blast_protection", "projectile_protection", "fire_protection", "feather_falling" -> 4;
            case "knockback", "punch", "fire_aspect", "frost_walker" -> 2;
            case "silk_touch", "infinity", "flame", "aqua_affinity", "mending", "binding", "vanishing" -> 1;
            default -> 3;
        };
    }

    private static List<String> applicable(Stack held, String name) {
        if (name.equals("enchanted_book")) return BOOK_KEYS;
        var keys = new ArrayList<String>();
        int armor = SurvivalSlots.armorSlot(held);
        if (armor >= 0) {
            keys.addAll(List.of("protection", "fire_protection", "projectile_protection", "blast_protection", "thorns"));
            keys.add("binding");
            if (armor == 0) keys.addAll(List.of("respiration", "aqua_affinity"));
            if (armor == 2) keys.add("swift_sneak");
            if (armor == 3) keys.addAll(List.of("feather_falling", "depth_strider", "frost_walker", "soul_speed"));
        } else if (name.endsWith("_sword")) {
            keys.addAll(List.of("sharpness", "smite", "bane_of_arthropods", "fire_aspect", "knockback", "looting"));
        } else if (name.equals("fishing_rod")) {
            keys.addAll(List.of("lure", "luck_of_the_sea"));
        } else if (name.equals("bow")) {
            keys.addAll(List.of("power", "punch", "flame", "infinity"));
        } else if (name.endsWith("_pickaxe") || name.endsWith("_axe") || name.endsWith("_shovel") || name.endsWith("_hoe")) {
            keys.addAll(List.of("efficiency", "fortune", "silk_touch"));
            if (name.endsWith("_axe")) keys.addAll(List.of("sharpness", "smite", "bane_of_arthropods"));
        } else if (name.equals("shears")) {
            keys.add("efficiency");
        }
        keys.addAll(List.of("unbreaking", "mending", "vanishing"));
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
