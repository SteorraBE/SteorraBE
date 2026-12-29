package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.item.NativeItemRegistry;
import com.jaiden.steorra.core.gameplay.Bucket;
import com.jaiden.steorra.core.gameplay.WheatFarming;
import com.jaiden.steorra.core.gameplay.block.MiningTool;
import com.jaiden.steorra.core.player.BuildingHotbar.Material;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ItemRegistry {
    private ItemRegistry() {}

    public static final int ENDER_PEARL_ID = 425;
    public static final int POTION_ID = 430;
    public static final int SPLASH_POTION_ID = 571;
    public static final int STACK_SIZE = 64;
    public static final int OAK_DOOR_ITEM_ID = 362;
    public static final int FLINT_AND_STEEL_ITEM_ID = 301;
    public static final int FISHING_ROD_ID = 395;
    public static final int BOW_ITEM_ID = 302;
    public static final int ARROW_ITEM_ID = 303;
    public static final int BREAD_INDEX = 23;
    public static final int WOODEN_PICKAXE_INDEX = 24;
    private static final List<Material> LEGACY = List.of(
            new Material("minecraft:stone", 1),
            new Material("minecraft:dirt", 3),
            new Material("minecraft:cobblestone", 4),
            new Material("minecraft:oak_planks", 5),
            new Material("minecraft:glass", 20),
            new Material("minecraft:sandstone", 24),
            new Material("minecraft:brick_block", 45),
            new Material("minecraft:obsidian", 49),
            new Material("minecraft:polished_andesite", -595),
            new Material("minecraft:oak_log", 17),
            new Material("minecraft:spruce_planks", -739),
            new Material("minecraft:white_wool", 35),
            new Material("minecraft:red_wool", -556),
            new Material("minecraft:stone_bricks", 98),
            new Material("minecraft:deepslate", -378),
            new Material("minecraft:amethyst_block", -327),
            new Material("minecraft:white_concrete", 236),
            new Material("minecraft:black_concrete", -642),
            new Material("minecraft:oak_slab", 158),
            new Material("minecraft:oak_stairs", 53),
            new Material("minecraft:wooden_door", OAK_DOOR_ITEM_ID),
            new Material("minecraft:torch", 50),
            new Material("minecraft:chest", 54),
            new Material("minecraft:bread", 261, 5, 6.0F),
            new Material("minecraft:wooden_pickaxe", 312, MiningTool.WOODEN_PICKAXE, 60),
            new Material("minecraft:stone_pickaxe", 316, MiningTool.STONE_PICKAXE, 132),
            new Material("minecraft:iron_pickaxe", 299, MiningTool.IRON_PICKAXE, 251),
            new Material("minecraft:diamond_pickaxe", 320, MiningTool.DIAMOND_PICKAXE, 1562),
            new Material("minecraft:crafting_table", 58),
            new Material("minecraft:stick", 323, false),
            new Material("minecraft:iron_ingot", 307, false),
            new Material("minecraft:diamond", 306, false),
            new Material("minecraft:furnace", 61),
            new Material("minecraft:raw_iron", 516, false),
            new Material("minecraft:coal", 304, false),
            new Material(WheatFarming.WHEAT, WheatFarming.WHEAT_ITEM_ID, false),
            new Material(WheatFarming.SEEDS, WheatFarming.SEED_ITEM_ID, false),
            new Material("minecraft:beef", 273, 3, 1.8F),
            new Material("minecraft:cooked_beef", 274, 8, 12.8F),
            new Material("minecraft:leather", 384, false),
            new Material("minecraft:chicken", 275, 2, 1.2F),
            new Material("minecraft:cooked_chicken", 276, 6, 7.2F),
            new Material("minecraft:feather", 330, false),
            new Material("minecraft:rotten_flesh", 277, 4, 0.8F),
            new Material("minecraft:sand", 12),
            new Material("minecraft:red_sand", -949),
            new Material("minecraft:gravel", 13),
            new Material("minecraft:spruce_log", -569),
            new Material("minecraft:cactus", 81),
            new Material("minecraft:dandelion", 37),
            new Material("minecraft:poppy", 38),
            new Material(Bucket.EMPTY.item(), Bucket.EMPTY.itemId(), 16),
            new Material(Bucket.WATER.item(), Bucket.WATER.itemId(), 1),
            new Material(Bucket.LAVA.item(), Bucket.LAVA.itemId(), 1),
            gear("wooden_axe", 313, MiningTool.ToolType.AXE, MiningTool.WOODEN_PICKAXE),
            gear("wooden_shovel", 311, MiningTool.ToolType.SHOVEL, MiningTool.WOODEN_PICKAXE),
            gear("wooden_sword", 310, MiningTool.ToolType.SWORD, MiningTool.WOODEN_PICKAXE),
            gear("stone_axe", 317, MiningTool.ToolType.AXE, MiningTool.STONE_PICKAXE),
            gear("stone_shovel", 315, MiningTool.ToolType.SHOVEL, MiningTool.STONE_PICKAXE),
            gear("stone_sword", 314, MiningTool.ToolType.SWORD, MiningTool.STONE_PICKAXE),
            gear("iron_axe", 300, MiningTool.ToolType.AXE, MiningTool.IRON_PICKAXE),
            gear("iron_shovel", 298, MiningTool.ToolType.SHOVEL, MiningTool.IRON_PICKAXE),
            gear("iron_sword", 309, MiningTool.ToolType.SWORD, MiningTool.IRON_PICKAXE),
            gear("diamond_axe", 321, MiningTool.ToolType.AXE, MiningTool.DIAMOND_PICKAXE),
            gear("diamond_shovel", 319, MiningTool.ToolType.SHOVEL, MiningTool.DIAMOND_PICKAXE),
            gear("diamond_sword", 318, MiningTool.ToolType.SWORD, MiningTool.DIAMOND_PICKAXE),
            armor("iron_helmet", 346, 166),
            armor("iron_chestplate", 347, 241),
            armor("iron_leggings", 348, 226),
            armor("iron_boots", 349, 196),
            new Material("minecraft:tnt", 46),
            new Material("minecraft:flint_and_steel", FLINT_AND_STEEL_ITEM_ID,
                    0, 0, MiningTool.HAND, 65, false, 1),
            new Material("minecraft:bow", BOW_ITEM_ID, 0, 0, MiningTool.HAND, 385, false, 1),
            new Material("minecraft:arrow", ARROW_ITEM_ID, false),
            new Material("minecraft:mob_spawner", 52),
            new Material("minecraft:birch_log", -570),
            new Material("minecraft:birch_planks", -740),
            new Material("minecraft:jungle_log", -571),
            new Material("minecraft:jungle_planks", -741),
            new Material("minecraft:acacia_log", 162),
            new Material("minecraft:acacia_planks", -742),
            new Material("minecraft:dark_oak_log", -572),
            new Material("minecraft:dark_oak_planks", -743),
            new Material("minecraft:cherry_log", -536),
            new Material("minecraft:cherry_planks", -537),
            new Material("minecraft:mangrove_log", -484),
            new Material("minecraft:mangrove_planks", -486),
            new Material("minecraft:pale_oak_log", -995),
            new Material("minecraft:pale_oak_planks", -996),
            new Material("minecraft:crimson_stem", -225),
            new Material("minecraft:crimson_planks", -242),
            new Material("minecraft:warped_stem", -226),
            new Material("minecraft:warped_planks", -243),
            new Material("minecraft:bamboo_block", -527),
            new Material("minecraft:bamboo_planks", -510),
            new Material("minecraft:poplar_log", -1132),
            new Material("minecraft:poplar_planks", -1133),
            new Material("minecraft:grass_block", 2),
            new Material("minecraft:coarse_dirt", -962),
            new Material("minecraft:podzol", 243),
            new Material("minecraft:moss_block", -320),
            new Material("minecraft:clay", 82),
            new Material("minecraft:snow", 80),
            new Material("minecraft:ice", 79),
            new Material("minecraft:packed_ice", 174),
            new Material("minecraft:blue_ice", -11),
            new Material("minecraft:pumpkin", 86),
            new Material("minecraft:melon_block", 103),
            new Material("minecraft:hay_block", 170),
            new Material("minecraft:brown_mushroom_block", 99),
            new Material("minecraft:red_mushroom_block", 100),
            new Material("minecraft:granite", -590),
            new Material("minecraft:polished_granite", -591),
            new Material("minecraft:andesite", -594),
            new Material("minecraft:diorite", -592),
            new Material("minecraft:polished_diorite", -593),
            new Material("minecraft:smooth_stone", -183),
            new Material("minecraft:mossy_cobblestone", 48),
            new Material("minecraft:mossy_stone_bricks", -868),
            new Material("minecraft:cracked_stone_bricks", -869),
            new Material("minecraft:chiseled_stone_bricks", -870),
            new Material("minecraft:cobbled_deepslate", -379),
            new Material("minecraft:polished_deepslate", -383),
            new Material("minecraft:deepslate_bricks", -391),
            new Material("minecraft:deepslate_tiles", -387),
            new Material("minecraft:tuff", -333),
            new Material("minecraft:calcite", -326),
            new Material("minecraft:mud", -473),
            new Material("minecraft:packed_mud", -477),
            new Material("minecraft:mud_bricks", -475),
            new Material("minecraft:red_sandstone", 179),
            new Material("minecraft:chiseled_sandstone", -944),
            new Material("minecraft:smooth_sandstone", -946),
            new Material("minecraft:cut_sandstone", -945),
            new Material("minecraft:netherrack", 87),
            new Material("minecraft:soul_sand", 88),
            new Material("minecraft:soul_soil", -236),
            new Material("minecraft:basalt", -234),
            new Material("minecraft:blackstone", -273),
            new Material("minecraft:polished_blackstone", -291),
            new Material("minecraft:polished_blackstone_bricks", -274),
            new Material("minecraft:nether_brick", 112),
            new Material("minecraft:red_nether_brick", 215),
            new Material("minecraft:end_stone", 121),
            new Material("minecraft:end_bricks", 206),
            new Material("minecraft:purpur_block", 201),
            new Material("minecraft:quartz_block", 155),
            new Material("minecraft:smooth_quartz", -955),
            new Material("minecraft:prismarine", 168),
            new Material("minecraft:prismarine_bricks", -948),
            new Material("minecraft:dark_prismarine", -947),
            new Material("minecraft:sea_lantern", 169),
            new Material("minecraft:glowstone", 89),
            new Material("minecraft:bookshelf", 47),
            new Material("minecraft:iron_bars", 101),
            new Material("minecraft:gilded_blackstone", -281),
            new Material("minecraft:crying_obsidian", -289),
            new Material("minecraft:sponge", 19),
            new Material("minecraft:magma", 213),
            new Material("minecraft:dried_kelp_block", -139),
            new Material("minecraft:bone_block", 216),
            new Material("minecraft:hardened_clay", 172),
            new Material("minecraft:coal_block", 173),
            new Material("minecraft:iron_block", 42),
            new Material("minecraft:gold_block", 41),
            new Material("minecraft:diamond_block", 57),
            new Material("minecraft:emerald_block", 133),
            new Material("minecraft:copper_block", -340),
            new Material("minecraft:lapis_block", 22),
            new Material("minecraft:redstone_block", 152),
            new Material("minecraft:raw_gold_block", -453),
            new Material("minecraft:raw_iron_block", -451),
            new Material("minecraft:raw_copper_block", -452),
            new Material("minecraft:netherite_block", -270),
            new Material("minecraft:coal_ore", 16),
            new Material("minecraft:iron_ore", 15),
            new Material("minecraft:gold_ore", 14),
            new Material("minecraft:diamond_ore", 56),
            new Material("minecraft:emerald_ore", 129),
            new Material("minecraft:copper_ore", -311),
            new Material("minecraft:lapis_ore", 21),
            new Material("minecraft:redstone_ore", 73),
            new Material("minecraft:orange_wool", -557),
            new Material("minecraft:magenta_wool", -565),
            new Material("minecraft:light_blue_wool", -562),
            new Material("minecraft:yellow_wool", -558),
            new Material("minecraft:lime_wool", -559),
            new Material("minecraft:pink_wool", -566),
            new Material("minecraft:gray_wool", -553),
            new Material("minecraft:light_gray_wool", -552),
            new Material("minecraft:cyan_wool", -561),
            new Material("minecraft:purple_wool", -564),
            new Material("minecraft:blue_wool", -563),
            new Material("minecraft:brown_wool", -555),
            new Material("minecraft:green_wool", -560),
            new Material("minecraft:black_wool", -554),
            new Material("minecraft:orange_concrete", -628),
            new Material("minecraft:magenta_concrete", -629),
            new Material("minecraft:light_blue_concrete", -630),
            new Material("minecraft:yellow_concrete", -631),
            new Material("minecraft:lime_concrete", -632),
            new Material("minecraft:pink_concrete", -633),
            new Material("minecraft:gray_concrete", -634),
            new Material("minecraft:light_gray_concrete", -635),
            new Material("minecraft:cyan_concrete", -636),
            new Material("minecraft:purple_concrete", -637),
            new Material("minecraft:blue_concrete", -638),
            new Material("minecraft:brown_concrete", -639),
            new Material("minecraft:green_concrete", -640),
            new Material("minecraft:red_concrete", -641),
            new Material("minecraft:white_terracotta", 159),
            new Material("minecraft:orange_terracotta", -724),
            new Material("minecraft:magenta_terracotta", -725),
            new Material("minecraft:light_blue_terracotta", -726),
            new Material("minecraft:yellow_terracotta", -727),
            new Material("minecraft:lime_terracotta", -728),
            new Material("minecraft:pink_terracotta", -729),
            new Material("minecraft:gray_terracotta", -730),
            new Material("minecraft:light_gray_terracotta", -731),
            new Material("minecraft:cyan_terracotta", -732),
            new Material("minecraft:purple_terracotta", -733),
            new Material("minecraft:blue_terracotta", -734),
            new Material("minecraft:brown_terracotta", -735),
            new Material("minecraft:green_terracotta", -736),
            new Material("minecraft:red_terracotta", -737),
            new Material("minecraft:black_terracotta", -738),
            new Material("minecraft:white_stained_glass", 241),
            new Material("minecraft:orange_stained_glass", -673),
            new Material("minecraft:magenta_stained_glass", -674),
            new Material("minecraft:light_blue_stained_glass", -675),
            new Material("minecraft:yellow_stained_glass", -676),
            new Material("minecraft:lime_stained_glass", -677),
            new Material("minecraft:pink_stained_glass", -678),
            new Material("minecraft:gray_stained_glass", -679),
            new Material("minecraft:light_gray_stained_glass", -680),
            new Material("minecraft:cyan_stained_glass", -681),
            new Material("minecraft:purple_stained_glass", -682),
            new Material("minecraft:blue_stained_glass", -683),
            new Material("minecraft:brown_stained_glass", -684),
            new Material("minecraft:green_stained_glass", -685),
            new Material("minecraft:red_stained_glass", -686),
            new Material("minecraft:black_stained_glass", -687),
            new Material("minecraft:flint", 359, false),
            new Material("minecraft:string", 329, false),
            new Material("minecraft:gunpowder", 331, false),
            new Material("minecraft:bone", 418, false),
            new Material("minecraft:gold_ingot", 308, false),
            new Material("minecraft:raw_gold", 517, false),
            new Material("minecraft:raw_copper", 518, false),
            new Material("minecraft:copper_ingot", 515, false),
            new Material("minecraft:emerald", 523, false),
            new Material("minecraft:redstone", 376, false),
            new Material("minecraft:lapis_lazuli", 417, false),
            new Material("minecraft:netherite_ingot", 624, false),
            new Material("minecraft:quartz", 534, false),
            new Material("minecraft:netherbrick", 533, false),
            new Material("minecraft:brick", 386, false),
            new Material("minecraft:clay_ball", 387, false),
            new Material("minecraft:glowstone_dust", 397, false),
            new Material("minecraft:paper", 389, false),
            new Material("minecraft:book", 390, false),
            new Material("minecraft:sugar_cane", 388, false),
            new Material("minecraft:sugar", 419, false),
            new Material("minecraft:gold_nugget", 429, false),
            new Material("minecraft:iron_nugget", 579, false),
            new Material("minecraft:slime_ball", 391, false),
            new Material("minecraft:prismarine_shard", 575, false),
            new Material("minecraft:prismarine_crystals", 559, false),
            new Material("minecraft:rabbit_hide", 539, false),
            new Material("minecraft:apple", 887, 4, 2.4F),
            new Material("minecraft:carrot", 279, 3, 3.6F),
            new Material("minecraft:potato", 280, 1, 0.6F),
            new Material("minecraft:baked_potato", 281, 5, 6F),
            new Material("minecraft:porkchop", 262, 3, 1.8F),
            new Material("minecraft:cooked_porkchop", 263, 8, 12.8F),
            new Material("minecraft:mutton", 560, 2, 1.2F),
            new Material("minecraft:cooked_mutton", 561, 6, 9.6F),
            new Material("minecraft:melon_slice", 272, 2, 1.2F),
            new Material("minecraft:cookie", 271, 2, 0.4F),
            new Material("minecraft:beetroot", 285, 1, 1.2F),
            new Material("minecraft:pumpkin_pie", 284, 8, 4.8F),
            new Material("minecraft:golden_carrot", 283, 6, 14.4F),
            armor("diamond_helmet", 350, 364),
            armor("diamond_chestplate", 351, 529),
            armor("diamond_leggings", 352, 496),
            armor("diamond_boots", 353, 430),
            armor("leather_helmet", 338, 56),
            armor("leather_chestplate", 339, 81),
            armor("leather_leggings", 340, 76),
            armor("leather_boots", 341, 66),
            armor("golden_helmet", 354, 78),
            armor("golden_chestplate", 355, 113),
            armor("golden_leggings", 356, 106),
            armor("golden_boots", 357, 92),
            armor("netherite_helmet", 625, 408),
            armor("netherite_chestplate", 626, 593),
            armor("netherite_leggings", 627, 556),
            armor("netherite_boots", 628, 482),
            new Material("minecraft:ender_pearl", ENDER_PEARL_ID, 16),
            new Material("minecraft:splash_potion", SPLASH_POTION_ID, 1),
            armor("chainmail_helmet", 342, 166),
            armor("chainmail_chestplate", 343, 241),
            armor("chainmail_leggings", 344, 226),
            armor("chainmail_boots", 345, 196),
            gear("golden_sword", 325, MiningTool.ToolType.SWORD, MiningTool.GOLDEN_PICKAXE),
            new Material("minecraft:ghast_tear", 428, false),
            new Material("minecraft:magma_cream", 434, false),
            new Material("minecraft:blaze_powder", 433, false),
            new Material("minecraft:spruce_slab", -804),
            new Material("minecraft:spruce_stairs", 134),
            new Material("minecraft:birch_slab", -805),
            new Material("minecraft:birch_stairs", 135),
            new Material("minecraft:jungle_slab", -806),
            new Material("minecraft:jungle_stairs", 136),
            new Material("minecraft:acacia_slab", -807),
            new Material("minecraft:acacia_stairs", 163),
            new Material("minecraft:dark_oak_slab", -808),
            new Material("minecraft:dark_oak_stairs", 164),
            new Material("minecraft:cherry_slab", -539),
            new Material("minecraft:cherry_stairs", -541),
            new Material("minecraft:mangrove_slab", -489),
            new Material("minecraft:mangrove_stairs", -488),
            new Material("minecraft:pale_oak_slab", -998),
            new Material("minecraft:pale_oak_stairs", -1000),
            new Material("minecraft:crimson_slab", -264),
            new Material("minecraft:crimson_stairs", -254),
            new Material("minecraft:warped_slab", -265),
            new Material("minecraft:warped_stairs", -255),
            new Material("minecraft:bamboo_slab", -513),
            new Material("minecraft:bamboo_stairs", -512),
            new Material("minecraft:poplar_slab", -1135),
            new Material("minecraft:poplar_stairs", -1137),
            new Material("minecraft:deepslate_coal_ore", -406),
            new Material("minecraft:deepslate_copper_ore", -408),
            new Material("minecraft:deepslate_diamond_ore", -405),
            new Material("minecraft:deepslate_emerald_ore", -407),
            new Material("minecraft:deepslate_gold_ore", -402),
            new Material("minecraft:deepslate_iron_ore", -401),
            new Material("minecraft:deepslate_lapis_ore", -400),
            new Material("minecraft:deepslate_redstone_ore", -403),
            gear("golden_pickaxe", 327, MiningTool.ToolType.PICKAXE, MiningTool.GOLDEN_PICKAXE),
            gear("golden_axe", 328, MiningTool.ToolType.AXE, MiningTool.GOLDEN_PICKAXE),
            gear("golden_shovel", 326, MiningTool.ToolType.SHOVEL, MiningTool.GOLDEN_PICKAXE),
            gear("netherite_pickaxe", 621, MiningTool.ToolType.PICKAXE, MiningTool.NETHERITE_PICKAXE),
            gear("netherite_axe", 622, MiningTool.ToolType.AXE, MiningTool.NETHERITE_PICKAXE),
            gear("netherite_shovel", 620, MiningTool.ToolType.SHOVEL, MiningTool.NETHERITE_PICKAXE),
            gear("netherite_sword", 619, MiningTool.ToolType.SWORD, MiningTool.NETHERITE_PICKAXE));

    private static final Map<String, Integer> BY_NAME = new HashMap<>();
    private static final Map<Integer, Integer> BY_ID = new HashMap<>();
    private static final Map<String, Integer> VANILLA_IDS = new HashMap<>();
    private static final Set<String> SOLID_BLOCKS = new HashSet<>();
    public static final List<Material> MATERIALS = loadMaterials();

    private static List<Material> loadMaterials() {
        var result = new ArrayList<>(LEGACY);
        String path = "/bedrock/1.26.70/items.tsv";
        try (var stream = ItemRegistry.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing Bedrock resource " + path);
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                for (String row; (row = reader.readLine()) != null;) {
                    String[] fields = row.split("\t");
                    String name = "minecraft:" + fields[0];
                    int id = Integer.parseInt(fields[1]);
                    if (VANILLA_IDS.put(name, id) != null) throw new IOException("Duplicate vanilla ID " + name);
                    String[] spec = fields[2].split(" ");
                    if (spec[0].equals("legacy") || spec[0].equals("protocol")) continue;
                    if (spec[0].equals("solid")) SOLID_BLOCKS.add(fields[0]);
                    result.add(switch (spec[0]) {
                        case "solid", "block" -> new Material(name, id);
                        case "item" -> new Material(name, id, Integer.parseInt(spec[1]));
                        case "durable" -> new Material(name, id, 0, 0, MiningTool.HAND, Integer.parseInt(spec[1]), false, 1);
                        case "food" -> new Material(name, id, Integer.parseInt(spec[1]), Float.parseFloat(spec[2]));
                        case "armor" -> armor(fields[0], id, Integer.parseInt(spec[1]));
                        case "tool" -> new Material(name, id, new MiningTool(MiningTool.ToolType.valueOf(spec[1]),
                                Integer.parseInt(spec[2]), Float.parseFloat(spec[3])), Integer.parseInt(spec[4]));
                        default -> throw new IOException("Invalid material " + name);
                    });
                }
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        String frame = "minecraft:end_portal_frame";
        result.add(new Material(frame, VANILLA_IDS.get(frame)));
        SOLID_BLOCKS.add("end_portal_frame");
        for (String egg : List.of("minecraft:cow_spawn_egg", "minecraft:chicken_spawn_egg", "minecraft:zombie_spawn_egg"))
            result.add(new Material(egg, VANILLA_IDS.get(egg), 64));
        return List.copyOf(result);
    }

    public static String doubleSlab(String slab) {
        return slab.endsWith("cut_copper_slab") ? slab.replace("cut_copper_slab", "double_cut_copper_slab")
                : slab.replace("_slab", "_double_slab");
    }

    public static Integer vanillaRuntimeId(String identifier) {
        return VANILLA_IDS.get(identifier);
    }

    static boolean solidBlock(String name) { return SOLID_BLOCKS.contains(name); }

    static {
        for (int index = 0; index < MATERIALS.size(); index++) {
            Material item = MATERIALS.get(index);
            if (!Integer.valueOf(item.itemId()).equals(vanillaRuntimeId(item.identifier())))
                throw new IllegalStateException("Unexpected runtime ID for " + item.identifier());
            if (BY_NAME.put(item.identifier(), index) != null || BY_ID.put(item.itemId(), index) != null)
                throw new IllegalStateException("Duplicate item " + item.identifier());
        }
    }

    public static int materialIndex(int itemId) {
        return BY_ID.getOrDefault(itemId, -1);
    }

    private static Material gear(String name, int id, MiningTool.ToolType type, MiningTool tier) {
        int durability = switch (tier.tier()) {
            case 1 -> tier.equals(MiningTool.GOLDEN_PICKAXE) ? 33 : 60;
            case 2 -> 132;
            case 3 -> 251;
            case 4 -> 1562;
            case 5 -> 2032;
            default -> throw new IllegalArgumentException("Unknown gear tier");
        };
        return new Material("minecraft:" + name, id, new MiningTool(type, tier.tier(), tier.destroySpeed()), durability);
    }

    private static Material armor(String name, int id, int durability) {
        return new Material("minecraft:" + name, id, 0, 0, MiningTool.HAND, durability, false, 1);
    }

    public static int meleeDamage(int itemId) {
        var nativeItem = NativeItemRegistry.global().find(itemId);
        if (nativeItem != null) itemId = MATERIALS.get(nativeItem.baseMaterialIndex()).itemId();
        int index = materialIndex(itemId);
        if (index < 0) return 1;
        var tool = MATERIALS.get(index).miningTool();
        int tier = tool.tier();
        return switch (tool.type()) {
            case SWORD -> tier + 3;
            case AXE -> tier + 2;
            case PICKAXE, SHOVEL -> tier + 1;
            default -> 1;
        };
    }

    public static int materialIndex(String identifier) {
        return BY_NAME.getOrDefault(identifier, -1);
    }
}
