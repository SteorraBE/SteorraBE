package com.jaiden.steorra.core.network.bedrock.packet;

import com.jaiden.steorra.core.player.ItemRegistry;

import static com.jaiden.steorra.core.network.bedrock.packet.CreativeGroup.Tab.*;

public enum CreativeGroup {
    PLANKS(CONSTRUCTION, "planks"),
    WALLS(CONSTRUCTION, "walls"),
    FENCES(CONSTRUCTION, "fence"),
    GATES(CONSTRUCTION, "fenceGate"),
    STAIRS(CONSTRUCTION, "stairs"),
    SLABS(CONSTRUCTION, "slab"),
    DOORS(CONSTRUCTION, "door"),
    TRAPDOORS(CONSTRUCTION, "trapdoor"),
    GLASS(CONSTRUCTION, "glass"),
    PANES(CONSTRUCTION, "glassPane"),
    BARS(CONSTRUCTION, "bars"),
    CHAINS(CONSTRUCTION, "chains"),
    BRICKS(CONSTRUCTION, "stoneBrick"),
    SANDSTONE(CONSTRUCTION, "sandstone"),
    COPPER(CONSTRUCTION, "copper"),
    WOOL(CONSTRUCTION, "wool"),
    CARPETS(CONSTRUCTION, "woolCarpet"),
    CONCRETE(CONSTRUCTION, "concrete"),
    POWDER(CONSTRUCTION, "concretePowder"),
    TERRACOTTA(CONSTRUCTION, "stainedClay"),
    GLAZED(CONSTRUCTION, "glazedTerracotta"),
    BUILDING(CONSTRUCTION, ""),

    STONE(NATURE, "stone"),
    ORES(NATURE, "ore"),
    LOGS(NATURE, "log"),
    WOOD(NATURE, "wood"),
    LEAVES(NATURE, "leaves"),
    SEEDS(NATURE, "seed"),
    CROPS(NATURE, "crop"),
    FLOWERS(NATURE, "flower"),
    MUSHROOMS(NATURE, "mushroom"),
    CORAL(NATURE, "coral"),
    INFESTED(NATURE, "monsterStoneEgg"),
    WART_BLOCKS(NATURE, "netherWartBlock"),
    RAW_FOOD(NATURE, "rawFood"),
    COOKED_FOOD(NATURE, "cookedFood"),
    FOOD(NATURE, "miscFood"),
    NATURAL(NATURE, ""),

    HELMETS(EQUIPMENT, "helmet"),
    CHESTPLATES(EQUIPMENT, "chestplate"),
    LEGGINGS(EQUIPMENT, "leggings"),
    BOOTS(EQUIPMENT, "boots"),
    SWORDS(EQUIPMENT, "sword"),
    AXES(EQUIPMENT, "axe"),
    PICKAXES(EQUIPMENT, "pickaxe"),
    SHOVELS(EQUIPMENT, "shovel"),
    HOES(EQUIPMENT, "hoe"),
    POTIONS(EQUIPMENT, "potion"),
    SPLASH_POTIONS(EQUIPMENT, "splashPotion"),
    GEAR(EQUIPMENT, ""),

    SIGNS(ITEMS, "sign"),
    ANVILS(ITEMS, "anvil"),
    CHESTS(ITEMS, "chest"),
    DYES(ITEMS, "dye"),
    OTHER(ITEMS, "");

    enum Tab {
        CONSTRUCTION(1), NATURE(2), EQUIPMENT(3), ITEMS(4);

        final int id;

        Tab(int id) { this.id = id; }
    }

    final Tab tab;
    final String label;

    CreativeGroup(Tab tab, String key) {
        this.tab = tab;
        label = key.isEmpty() ? "" : "itemGroup.name." + key;
    }

    public static BedrockInventory.CreativeContent content(java.util.List<BedrockInventory.ItemStack> items) {
        var icons = new java.util.EnumMap<CreativeGroup, BedrockInventory.ItemStack>(CreativeGroup.class);
        for (var item : items) {
            var group = forItem(item.itemId());
            icons.putIfAbsent(group, group.label.isEmpty() ? BedrockInventory.ItemStack.EMPTY : item);
        }
        int[] indices = new int[values().length];
        var groups = new java.util.ArrayList<BedrockInventory.CreativeGroup>();
        icons.forEach((group, icon) -> {
            indices[group.ordinal()] = groups.size();
            groups.add(new BedrockInventory.CreativeGroup(group.tab.id, group.label, icon));
        });
        var entries = items.stream().map(item -> new BedrockInventory.CreativeEntry(
                item, indices[forItem(item.itemId()).ordinal()])).toList();
        return new BedrockInventory.CreativeContent(groups, entries);
    }

    private static final CreativeGroup[] BY_MATERIAL = ItemRegistry.MATERIALS.stream()
            .map(item -> classify(item.identifier().substring("minecraft:".length()), item.block(),
                    item.edible(), item.maxDurability() > 0))
            .toArray(CreativeGroup[]::new);

    static CreativeGroup forItem(int itemId) {
        int index = ItemRegistry.materialIndex(itemId);
        return index < 0 ? OTHER : BY_MATERIAL[index];
    }

    private static CreativeGroup classify(String name, boolean block, boolean edible, boolean durable) {
        if (name.endsWith("_stairs")) return STAIRS;
        if (name.endsWith("_slab")) return SLABS;
        if (name.endsWith("_wall")) return WALLS;
        if (name.endsWith("_planks")) return PLANKS;
        if (name.endsWith("_fence")) return FENCES;
        if (name.endsWith("fence_gate")) return GATES;
        if (name.endsWith("trapdoor")) return TRAPDOORS;
        if (name.endsWith("_door")) return DOORS;
        if (name.endsWith("glass_pane")) return PANES;
        if (name.endsWith("glass")) return GLASS;
        if (name.endsWith("_bars")) return BARS;
        if (name.endsWith("_chain")) return CHAINS;
        if (name.endsWith("_wool")) return WOOL;
        if (name.endsWith("_carpet") && !name.endsWith("moss_carpet")) return CARPETS;
        if (name.endsWith("_concrete")) return CONCRETE;
        if (name.endsWith("_concrete_powder")) return POWDER;
        if (name.endsWith("_glazed_terracotta")) return GLAZED;
        if (name.endsWith("_terracotta") || name.equals("hardened_clay")) return TERRACOTTA;
        if (name.startsWith("infested_")) return INFESTED;
        if (name.endsWith("stone_bricks")) return BRICKS;
        if (name.endsWith("sandstone")) return SANDSTONE;
        if (name.endsWith("_coral_block")) return CORAL;
        if (name.endsWith("_ore") || name.startsWith("raw_") && block) return ORES;
        if (block && name.contains("copper")) return COPPER;
        if (name.endsWith("_stem") || name.endsWith("_log")) return LOGS;
        if (name.endsWith("_wood") || name.endsWith("_hyphae")) return WOOD;
        if (name.endsWith("_leaves") || name.endsWith("_leaves_flowered")) return LEAVES;
        if (name.endsWith("_seeds")) return SEEDS;
        if (name.startsWith("cooked_")) return COOKED_FOOD;
        if (name.endsWith("_helmet")) return HELMETS;
        if (name.endsWith("_chestplate")) return CHESTPLATES;
        if (name.endsWith("_leggings")) return LEGGINGS;
        if (name.endsWith("_boots")) return BOOTS;
        if (name.endsWith("_sword")) return SWORDS;
        if (name.endsWith("_pickaxe")) return PICKAXES;
        if (name.endsWith("_axe")) return AXES;
        if (name.endsWith("_shovel")) return SHOVELS;
        if (name.endsWith("_hoe")) return HOES;
        if (name.endsWith("_sign")) return SIGNS;
        if (name.endsWith("_dye")) return DYES;
        if (name.endsWith("_bucket") || durable) return GEAR;
        return switch (name) {
            case "potion" -> POTIONS;
            case "splash_potion" -> SPLASH_POTIONS;
            case "bucket", "ender_pearl", "arrow", "snowball", "egg", "brown_egg", "blue_egg" -> GEAR;
            case "chest", "ender_chest" -> CHESTS;
            case "anvil", "chipped_anvil", "damaged_anvil" -> ANVILS;
            case "dandelion", "poppy" -> FLOWERS;
            case "red_mushroom", "brown_mushroom", "red_mushroom_block", "brown_mushroom_block" -> MUSHROOMS;
            case "nether_wart_block", "warped_wart_block" -> WART_BLOCKS;
            case "wheat", "carrot", "potato", "beetroot", "sugar_cane", "nether_wart", "cocoa_beans" -> CROPS;
            case "beef", "chicken", "cod", "salmon", "mutton", "rabbit", "porkchop", "tropical_fish" -> RAW_FOOD;
            case "stone", "granite", "diorite", "andesite", "deepslate", "tuff", "calcite", "basalt", "blackstone" -> STONE;
            case "grass_block", "dirt", "coarse_dirt", "podzol", "dirt_with_roots", "mud", "muddy_mangrove_roots",
                 "sand", "red_sand", "gravel", "cactus", "ice", "packed_ice", "blue_ice", "clay", "snow", "moss_block",
                 "pale_moss_block", "moss_carpet", "pale_moss_carpet", "mangrove_roots", "dripstone_block", "sulfur",
                 "melon_block", "pumpkin", "carved_pumpkin", "bamboo", "bamboo_block", "kelp", "mob_spawner",
                 "ancient_debris", "netherrack", "soul_sand", "soul_soil", "warped_nylium", "crimson_nylium",
                 "end_stone", "obsidian", "crying_obsidian", "sponge", "magma", "glowstone", "shroomlight" -> NATURAL;
            case "torch", "lit_pumpkin", "crafting_table", "furnace", "hopper", "brewing_stand", "enchanting_table",
                 "tnt", "redstone_block", "sea_lantern", "bookshelf" -> OTHER;
            default -> edible ? FOOD : block ? BUILDING : OTHER;
        };
    }
}
