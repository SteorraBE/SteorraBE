package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class CraftingRecipe {
    private static final Map<String, CraftingRecipe> BY_NAME = new LinkedHashMap<>();
    public static final CraftingRecipe OAK_PLANKS = new CraftingRecipe("OAK_PLANKS", "Oak Planks", 4, Station.HAND, shape("M"), ingredient("oak log", 1, "oak_log"));
    public static final CraftingRecipe STICK = new CraftingRecipe("STICK", "Sticks", 4, Station.HAND, shape("M", "M"), planks(2));
    public static final CraftingRecipe CRAFTING_TABLE = new CraftingRecipe("CRAFTING_TABLE", "Crafting Table", 1, Station.HAND, shape("MM", "MM"), planks(4));
    public static final CraftingRecipe WOODEN_PICKAXE = new CraftingRecipe("WOODEN_PICKAXE", "Wooden Pickaxe", 1, Station.TABLE, shape("MMM", " S ", " S "), planks(3), sticks());
    public static final CraftingRecipe STONE_PICKAXE = new CraftingRecipe("STONE_PICKAXE", "Stone Pickaxe", 1, Station.TABLE, shape("MMM", " S ", " S "), ingredient("cobblestone", 3, "cobblestone"), sticks());
    public static final CraftingRecipe IRON_PICKAXE = new CraftingRecipe("IRON_PICKAXE", "Iron Pickaxe", 1, Station.TABLE, shape("MMM", " S ", " S "), ingredient("iron ingots", 3, "iron_ingot"), sticks());
    public static final CraftingRecipe DIAMOND_PICKAXE = new CraftingRecipe("DIAMOND_PICKAXE", "Diamond Pickaxe", 1, Station.TABLE, shape("MMM", " S ", " S "), ingredient("diamonds", 3, "diamond"), sticks());
    public static final CraftingRecipe FURNACE = new CraftingRecipe("FURNACE", "Furnace", 1, Station.TABLE, shape("MMM", "M M", "MMM"), ingredient("cobblestone", 8, "cobblestone"));
    public static final CraftingRecipe BREAD = new CraftingRecipe("BREAD", "Bread", 1, Station.TABLE, shape("MMM"), ingredient("wheat", 3, "wheat"));
    public static final CraftingRecipe IRON_INGOT = new CraftingRecipe("IRON_INGOT", "Iron Ingot", 1, Station.FURNACE, ingredient("raw iron", 1, "raw_iron"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe COOKED_BEEF = new CraftingRecipe("COOKED_BEEF", "Steak", 1, Station.FURNACE, ingredient("raw beef", 1, "beef"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe COOKED_CHICKEN = new CraftingRecipe("COOKED_CHICKEN", "Cooked Chicken", 1, Station.FURNACE, ingredient("raw chicken", 1, "chicken"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe SPRUCE_PLANKS = new CraftingRecipe("SPRUCE_PLANKS", "Spruce Planks", 4, Station.HAND, shape("M"), ingredient("spruce log", 1, "spruce_log"));
    public static final CraftingRecipe BUCKET = new CraftingRecipe("BUCKET", "Bucket", 1, Station.TABLE, shape("M M", " M "), ingredient("iron ingots", 3, "iron_ingot"));
    public static final CraftingRecipe WOODEN_AXE = new CraftingRecipe("WOODEN_AXE", "Wooden Axe", 1, Station.TABLE, shape("MM", "MS", " S"), planks(3), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe WOODEN_SHOVEL = new CraftingRecipe("WOODEN_SHOVEL", "Wooden Shovel", 1, Station.TABLE, shape("M", "S", "S"), planks(1), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe WOODEN_SWORD = new CraftingRecipe("WOODEN_SWORD", "Wooden Sword", 1, Station.TABLE, shape("M", "M", "S"), planks(2), ingredient("sticks", 1, "stick"));
    public static final CraftingRecipe STONE_AXE = new CraftingRecipe("STONE_AXE", "Stone Axe", 1, Station.TABLE, shape("MM", "MS", " S"), ingredient("cobblestone", 3, "cobblestone"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe STONE_SHOVEL = new CraftingRecipe("STONE_SHOVEL", "Stone Shovel", 1, Station.TABLE, shape("M", "S", "S"), ingredient("cobblestone", 1, "cobblestone"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe STONE_SWORD = new CraftingRecipe("STONE_SWORD", "Stone Sword", 1, Station.TABLE, shape("M", "M", "S"), ingredient("cobblestone", 2, "cobblestone"), ingredient("sticks", 1, "stick"));
    public static final CraftingRecipe IRON_AXE = new CraftingRecipe("IRON_AXE", "Iron Axe", 1, Station.TABLE, shape("MM", "MS", " S"), ingredient("iron_ingot", 3, "iron_ingot"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe IRON_SHOVEL = new CraftingRecipe("IRON_SHOVEL", "Iron Shovel", 1, Station.TABLE, shape("M", "S", "S"), ingredient("iron_ingot", 1, "iron_ingot"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe GOLDEN_SWORD = new CraftingRecipe("GOLDEN_SWORD", "Golden Sword", 1, Station.TABLE, shape("M", "M", "S"), ingredient("gold ingots", 2, "gold_ingot"), ingredient("stick", 1, "stick"));
    public static final CraftingRecipe IRON_SWORD = new CraftingRecipe("IRON_SWORD", "Iron Sword", 1, Station.TABLE, shape("M", "M", "S"), ingredient("iron_ingot", 2, "iron_ingot"), ingredient("sticks", 1, "stick"));
    public static final CraftingRecipe DIAMOND_AXE = new CraftingRecipe("DIAMOND_AXE", "Diamond Axe", 1, Station.TABLE, shape("MM", "MS", " S"), ingredient("diamond", 3, "diamond"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe DIAMOND_SHOVEL = new CraftingRecipe("DIAMOND_SHOVEL", "Diamond Shovel", 1, Station.TABLE, shape("M", "S", "S"), ingredient("diamond", 1, "diamond"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe DIAMOND_SWORD = new CraftingRecipe("DIAMOND_SWORD", "Diamond Sword", 1, Station.TABLE, shape("M", "M", "S"), ingredient("diamond", 2, "diamond"), ingredient("sticks", 1, "stick"));
    public static final CraftingRecipe IRON_HELMET = new CraftingRecipe("IRON_HELMET", "Iron Helmet", 1, Station.TABLE, shape("MMM", "M M"), ingredient("iron ingots", 5, "iron_ingot"));
    public static final CraftingRecipe IRON_CHESTPLATE = new CraftingRecipe("IRON_CHESTPLATE", "Iron Chestplate", 1, Station.TABLE, shape("M M", "MMM", "MMM"), ingredient("iron ingots", 8, "iron_ingot"));
    public static final CraftingRecipe IRON_LEGGINGS = new CraftingRecipe("IRON_LEGGINGS", "Iron Leggings", 1, Station.TABLE, shape("MMM", "M M", "M M"), ingredient("iron ingots", 7, "iron_ingot"));
    public static final CraftingRecipe IRON_BOOTS = new CraftingRecipe("IRON_BOOTS", "Iron Boots", 1, Station.TABLE, shape("M M", "M M"), ingredient("iron ingots", 4, "iron_ingot"));
    public static final CraftingRecipe BIRCH_PLANKS = new CraftingRecipe("BIRCH_PLANKS", "Birch Planks", 4, Station.HAND, shape("M"), ingredient("birch log", 1, "birch_log"));
    public static final CraftingRecipe JUNGLE_PLANKS = new CraftingRecipe("JUNGLE_PLANKS", "Jungle Planks", 4, Station.HAND, shape("M"), ingredient("jungle log", 1, "jungle_log"));
    public static final CraftingRecipe ACACIA_PLANKS = new CraftingRecipe("ACACIA_PLANKS", "Acacia Planks", 4, Station.HAND, shape("M"), ingredient("acacia log", 1, "acacia_log"));
    public static final CraftingRecipe DARK_OAK_PLANKS = new CraftingRecipe("DARK_OAK_PLANKS", "Dark Oak Planks", 4, Station.HAND, shape("M"), ingredient("dark oak log", 1, "dark_oak_log"));
    public static final CraftingRecipe CHERRY_PLANKS = new CraftingRecipe("CHERRY_PLANKS", "Cherry Planks", 4, Station.HAND, shape("M"), ingredient("cherry log", 1, "cherry_log"));
    public static final CraftingRecipe MANGROVE_PLANKS = new CraftingRecipe("MANGROVE_PLANKS", "Mangrove Planks", 4, Station.HAND, shape("M"), ingredient("mangrove log", 1, "mangrove_log"));
    public static final CraftingRecipe PALE_OAK_PLANKS = new CraftingRecipe("PALE_OAK_PLANKS", "Pale Oak Planks", 4, Station.HAND, shape("M"), ingredient("pale oak log", 1, "pale_oak_log"));
    public static final CraftingRecipe CRIMSON_PLANKS = new CraftingRecipe("CRIMSON_PLANKS", "Crimson Planks", 4, Station.HAND, shape("M"), ingredient("crimson stem", 1, "crimson_stem"));
    public static final CraftingRecipe WARPED_PLANKS = new CraftingRecipe("WARPED_PLANKS", "Warped Planks", 4, Station.HAND, shape("M"), ingredient("warped stem", 1, "warped_stem"));
    public static final CraftingRecipe BAMBOO_PLANKS = new CraftingRecipe("BAMBOO_PLANKS", "Bamboo Planks", 2, Station.HAND, shape("M"), ingredient("bamboo block", 1, "bamboo_block"));
    public static final CraftingRecipe POPLAR_PLANKS = new CraftingRecipe("POPLAR_PLANKS", "Poplar Planks", 4, Station.HAND, shape("M"), ingredient("poplar log", 1, "poplar_log"));
    public static final CraftingRecipe CHEST = new CraftingRecipe("CHEST", "Chest", 1, Station.TABLE, shape("MMM", "M M", "MMM"), planks(8));
    public static final CraftingRecipe TORCH = new CraftingRecipe("TORCH", "Torch", 4, Station.HAND, shape("M", "S"), ingredient("coal", 1, "coal"), ingredient("stick", 1, "stick"));
    public static final CraftingRecipe OAK_SLAB = new CraftingRecipe("OAK_SLAB", "Oak Slab", 6, Station.TABLE, shape("MMM"), ingredient("oak planks", 3, "oak_planks"));
    public static final CraftingRecipe OAK_STAIRS = new CraftingRecipe("OAK_STAIRS", "Oak Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("oak planks", 6, "oak_planks"));
    public static final CraftingRecipe WOODEN_DOOR = new CraftingRecipe("WOODEN_DOOR", "Wooden Door", 3, Station.TABLE, shape("MM", "MM", "MM"), ingredient("oak planks", 6, "oak_planks"));
    public static final CraftingRecipe BOW = new CraftingRecipe("BOW", "Bow", 1, Station.TABLE, shape(" MS", "M S", " MS"), ingredient("stick", 3, "stick"), ingredient("string", 3, "string"));
    public static final CraftingRecipe ARROW = new CraftingRecipe("ARROW", "Arrow", 4, Station.TABLE, shape("M", "S", "T"), ingredient("flint", 1, "flint"), ingredient("stick", 1, "stick"), ingredient("feather", 1, "feather"));
    public static final CraftingRecipe TNT = new CraftingRecipe("TNT", "Tnt", 1, Station.TABLE, shape("MSM", "SMS", "MSM"), ingredient("gunpowder", 5, "gunpowder"), ingredient("sand", 4, "sand"));
    public static final CraftingRecipe IRON_BARS = new CraftingRecipe("IRON_BARS", "Iron Bars", 16, Station.TABLE, shape("MMM", "MMM"), ingredient("iron ingot", 6, "iron_ingot"));
    public static final CraftingRecipe PAPER = new CraftingRecipe("PAPER", "Paper", 3, Station.TABLE, shape("MMM"), ingredient("sugar cane", 3, "sugar_cane"));
    public static final CraftingRecipe BOOKSHELF = new CraftingRecipe("BOOKSHELF", "Bookshelf", 1, Station.TABLE, shape("MMM", "SSS", "MMM"), planks(6), ingredient("book", 3, "book"));
    public static final CraftingRecipe GOLDEN_CARROT = new CraftingRecipe("GOLDEN_CARROT", "Golden Carrot", 1, Station.TABLE, shape("MMM", "MSM", "MMM"), ingredient("gold nugget", 8, "gold_nugget"), ingredient("carrot", 1, "carrot"));
    public static final CraftingRecipe DIAMOND_HELMET = new CraftingRecipe("DIAMOND_HELMET", "Diamond Helmet", 1, Station.TABLE, shape("MMM", "M M"), ingredient("diamond", 5, "diamond"));
    public static final CraftingRecipe DIAMOND_CHESTPLATE = new CraftingRecipe("DIAMOND_CHESTPLATE", "Diamond Chestplate", 1, Station.TABLE, shape("M M", "MMM", "MMM"), ingredient("diamond", 8, "diamond"));
    public static final CraftingRecipe DIAMOND_LEGGINGS = new CraftingRecipe("DIAMOND_LEGGINGS", "Diamond Leggings", 1, Station.TABLE, shape("MMM", "M M", "M M"), ingredient("diamond", 7, "diamond"));
    public static final CraftingRecipe DIAMOND_BOOTS = new CraftingRecipe("DIAMOND_BOOTS", "Diamond Boots", 1, Station.TABLE, shape("M M", "M M"), ingredient("diamond", 4, "diamond"));
    public static final CraftingRecipe GOLDEN_HELMET = new CraftingRecipe("GOLDEN_HELMET", "Golden Helmet", 1, Station.TABLE, shape("MMM", "M M"), ingredient("gold ingot", 5, "gold_ingot"));
    public static final CraftingRecipe GOLDEN_CHESTPLATE = new CraftingRecipe("GOLDEN_CHESTPLATE", "Golden Chestplate", 1, Station.TABLE, shape("M M", "MMM", "MMM"), ingredient("gold ingot", 8, "gold_ingot"));
    public static final CraftingRecipe GOLDEN_LEGGINGS = new CraftingRecipe("GOLDEN_LEGGINGS", "Golden Leggings", 1, Station.TABLE, shape("MMM", "M M", "M M"), ingredient("gold ingot", 7, "gold_ingot"));
    public static final CraftingRecipe GOLDEN_BOOTS = new CraftingRecipe("GOLDEN_BOOTS", "Golden Boots", 1, Station.TABLE, shape("M M", "M M"), ingredient("gold ingot", 4, "gold_ingot"));
    public static final CraftingRecipe LEATHER_HELMET = new CraftingRecipe("LEATHER_HELMET", "Leather Helmet", 1, Station.TABLE, shape("MMM", "M M"), ingredient("leather", 5, "leather"));
    public static final CraftingRecipe LEATHER_CHESTPLATE = new CraftingRecipe("LEATHER_CHESTPLATE", "Leather Chestplate", 1, Station.TABLE, shape("M M", "MMM", "MMM"), ingredient("leather", 8, "leather"));
    public static final CraftingRecipe LEATHER_LEGGINGS = new CraftingRecipe("LEATHER_LEGGINGS", "Leather Leggings", 1, Station.TABLE, shape("MMM", "M M", "M M"), ingredient("leather", 7, "leather"));
    public static final CraftingRecipe LEATHER_BOOTS = new CraftingRecipe("LEATHER_BOOTS", "Leather Boots", 1, Station.TABLE, shape("M M", "M M"), ingredient("leather", 4, "leather"));
    public static final CraftingRecipe IRON_INGOT_FROM_NUGGETS = new CraftingRecipe("IRON_INGOT_FROM_NUGGETS", "Iron Ingot", "iron_ingot", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("iron nuggets", 9, "iron_nugget"));
    public static final CraftingRecipe GOLD_INGOT_FROM_NUGGETS = new CraftingRecipe("GOLD_INGOT_FROM_NUGGETS", "Gold Ingot", "gold_ingot", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("gold nuggets", 9, "gold_nugget"));
    public static final CraftingRecipe FLINT_AND_STEEL = new CraftingRecipe("FLINT_AND_STEEL", "Flint and Steel", 1, Station.HAND, ingredient("iron ingot", 1, "iron_ingot"), ingredient("flint", 1, "flint"));
    public static final CraftingRecipe BOOK = new CraftingRecipe("BOOK", "Book", 1, Station.HAND, ingredient("paper", 3, "paper"), ingredient("leather", 1, "leather"));
    public static final CraftingRecipe SUGAR = new CraftingRecipe("SUGAR", "Sugar", 1, Station.HAND, ingredient("sugar cane", 1, "sugar_cane"));
    public static final CraftingRecipe PACKED_MUD = new CraftingRecipe("PACKED_MUD", "Packed Mud", 1, Station.HAND, ingredient("mud", 1, "mud"), ingredient("wheat", 1, "wheat"));
    public static final CraftingRecipe COAL_BLOCK = new CraftingRecipe("COAL_BLOCK", "Coal Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("coal", 9, "coal"));
    public static final CraftingRecipe COAL = new CraftingRecipe("COAL", "Coal", 9, Station.HAND, shape("M"), ingredient("coal block", 1, "coal_block"));
    public static final CraftingRecipe IRON_BLOCK = new CraftingRecipe("IRON_BLOCK", "Iron Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("iron ingot", 9, "iron_ingot"));
    public static final CraftingRecipe IRON_INGOT_FROM_BLOCK = new CraftingRecipe("IRON_INGOT_FROM_BLOCK", "Iron Ingot", "iron_ingot", 9, Station.HAND, shape("M"), ingredient("iron block", 1, "iron_block"));
    public static final CraftingRecipe GOLD_BLOCK = new CraftingRecipe("GOLD_BLOCK", "Gold Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("gold ingot", 9, "gold_ingot"));
    public static final CraftingRecipe GOLD_INGOT_FROM_BLOCK = new CraftingRecipe("GOLD_INGOT_FROM_BLOCK", "Gold Ingot", "gold_ingot", 9, Station.HAND, shape("M"), ingredient("gold block", 1, "gold_block"));
    public static final CraftingRecipe COPPER_BLOCK = new CraftingRecipe("COPPER_BLOCK", "Copper Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("copper ingot", 9, "copper_ingot"));
    public static final CraftingRecipe COPPER_INGOT_FROM_BLOCK = new CraftingRecipe("COPPER_INGOT_FROM_BLOCK", "Copper Ingot", "copper_ingot", 9, Station.HAND, shape("M"), ingredient("copper block", 1, "copper_block"));
    public static final CraftingRecipe DIAMOND_BLOCK = new CraftingRecipe("DIAMOND_BLOCK", "Diamond Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("diamond", 9, "diamond"));
    public static final CraftingRecipe DIAMOND = new CraftingRecipe("DIAMOND", "Diamond", 9, Station.HAND, shape("M"), ingredient("diamond block", 1, "diamond_block"));
    public static final CraftingRecipe EMERALD_BLOCK = new CraftingRecipe("EMERALD_BLOCK", "Emerald Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("emerald", 9, "emerald"));
    public static final CraftingRecipe EMERALD = new CraftingRecipe("EMERALD", "Emerald", 9, Station.HAND, shape("M"), ingredient("emerald block", 1, "emerald_block"));
    public static final CraftingRecipe NETHERITE_BLOCK = new CraftingRecipe("NETHERITE_BLOCK", "Netherite Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("netherite ingot", 9, "netherite_ingot"));
    public static final CraftingRecipe NETHERITE_INGOT = new CraftingRecipe("NETHERITE_INGOT", "Netherite Ingot", 9, Station.HAND, shape("M"), ingredient("netherite block", 1, "netherite_block"));
    public static final CraftingRecipe LAPIS_BLOCK = new CraftingRecipe("LAPIS_BLOCK", "Lapis Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("lapis lazuli", 9, "lapis_lazuli"));
    public static final CraftingRecipe LAPIS_LAZULI = new CraftingRecipe("LAPIS_LAZULI", "Lapis Lazuli", 9, Station.HAND, shape("M"), ingredient("lapis block", 1, "lapis_block"));
    public static final CraftingRecipe REDSTONE_BLOCK = new CraftingRecipe("REDSTONE_BLOCK", "Redstone Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("redstone", 9, "redstone"));
    public static final CraftingRecipe REDSTONE = new CraftingRecipe("REDSTONE", "Redstone", 9, Station.HAND, shape("M"), ingredient("redstone block", 1, "redstone_block"));
    public static final CraftingRecipe RAW_IRON_BLOCK = new CraftingRecipe("RAW_IRON_BLOCK", "Raw Iron Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("raw iron", 9, "raw_iron"));
    public static final CraftingRecipe RAW_IRON = new CraftingRecipe("RAW_IRON", "Raw Iron", 9, Station.HAND, shape("M"), ingredient("raw iron block", 1, "raw_iron_block"));
    public static final CraftingRecipe RAW_GOLD_BLOCK = new CraftingRecipe("RAW_GOLD_BLOCK", "Raw Gold Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("raw gold", 9, "raw_gold"));
    public static final CraftingRecipe RAW_GOLD = new CraftingRecipe("RAW_GOLD", "Raw Gold", 9, Station.HAND, shape("M"), ingredient("raw gold block", 1, "raw_gold_block"));
    public static final CraftingRecipe RAW_COPPER_BLOCK = new CraftingRecipe("RAW_COPPER_BLOCK", "Raw Copper Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("raw copper", 9, "raw_copper"));
    public static final CraftingRecipe RAW_COPPER = new CraftingRecipe("RAW_COPPER", "Raw Copper", 9, Station.HAND, shape("M"), ingredient("raw copper block", 1, "raw_copper_block"));
    public static final CraftingRecipe HAY_BLOCK = new CraftingRecipe("HAY_BLOCK", "Hay Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("wheat", 9, "wheat"));
    public static final CraftingRecipe WHEAT = new CraftingRecipe("WHEAT", "Wheat", 9, Station.HAND, shape("M"), ingredient("hay block", 1, "hay_block"));
    public static final CraftingRecipe MELON_BLOCK = new CraftingRecipe("MELON_BLOCK", "Melon Block", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("melon slice", 9, "melon_slice"));
    public static final CraftingRecipe GOLD_NUGGET = new CraftingRecipe("GOLD_NUGGET", "Gold Nugget", 9, Station.HAND, shape("M"), ingredient("gold ingot", 1, "gold_ingot"));
    public static final CraftingRecipe IRON_NUGGET = new CraftingRecipe("IRON_NUGGET", "Iron Nugget", 9, Station.HAND, shape("M"), ingredient("iron ingot", 1, "iron_ingot"));
    public static final CraftingRecipe PACKED_ICE = new CraftingRecipe("PACKED_ICE", "Packed Ice", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("ice", 9, "ice"));
    public static final CraftingRecipe BLUE_ICE = new CraftingRecipe("BLUE_ICE", "Blue Ice", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("packed ice", 9, "packed_ice"));
    public static final CraftingRecipe STONE_BRICKS = new CraftingRecipe("STONE_BRICKS", "Stone Bricks", 4, Station.HAND, shape("MM", "MM"), ingredient("stone", 4, "stone"));
    public static final CraftingRecipe POLISHED_GRANITE = new CraftingRecipe("POLISHED_GRANITE", "Polished Granite", 4, Station.HAND, shape("MM", "MM"), ingredient("granite", 4, "granite"));
    public static final CraftingRecipe POLISHED_DIORITE = new CraftingRecipe("POLISHED_DIORITE", "Polished Diorite", 4, Station.HAND, shape("MM", "MM"), ingredient("diorite", 4, "diorite"));
    public static final CraftingRecipe POLISHED_ANDESITE = new CraftingRecipe("POLISHED_ANDESITE", "Polished Andesite", 4, Station.HAND, shape("MM", "MM"), ingredient("andesite", 4, "andesite"));
    public static final CraftingRecipe POLISHED_DEEPSLATE = new CraftingRecipe("POLISHED_DEEPSLATE", "Polished Deepslate", 4, Station.HAND, shape("MM", "MM"), ingredient("cobbled deepslate", 4, "cobbled_deepslate"));
    public static final CraftingRecipe DEEPSLATE_BRICKS = new CraftingRecipe("DEEPSLATE_BRICKS", "Deepslate Bricks", 4, Station.HAND, shape("MM", "MM"), ingredient("polished deepslate", 4, "polished_deepslate"));
    public static final CraftingRecipe DEEPSLATE_TILES = new CraftingRecipe("DEEPSLATE_TILES", "Deepslate Tiles", 4, Station.HAND, shape("MM", "MM"), ingredient("deepslate bricks", 4, "deepslate_bricks"));
    public static final CraftingRecipe POLISHED_BLACKSTONE = new CraftingRecipe("POLISHED_BLACKSTONE", "Polished Blackstone", 4, Station.HAND, shape("MM", "MM"), ingredient("blackstone", 4, "blackstone"));
    public static final CraftingRecipe POLISHED_BLACKSTONE_BRICKS = new CraftingRecipe("POLISHED_BLACKSTONE_BRICKS", "Polished Blackstone Bricks", 4, Station.HAND, shape("MM", "MM"), ingredient("polished blackstone", 4, "polished_blackstone"));
    public static final CraftingRecipe END_BRICKS = new CraftingRecipe("END_BRICKS", "End Bricks", 4, Station.HAND, shape("MM", "MM"), ingredient("end stone", 4, "end_stone"));
    public static final CraftingRecipe MUD_BRICKS = new CraftingRecipe("MUD_BRICKS", "Mud Bricks", 4, Station.HAND, shape("MM", "MM"), ingredient("packed mud", 4, "packed_mud"));
    public static final CraftingRecipe CUT_SANDSTONE = new CraftingRecipe("CUT_SANDSTONE", "Cut Sandstone", 4, Station.HAND, shape("MM", "MM"), ingredient("sandstone", 4, "sandstone"));
    public static final CraftingRecipe SANDSTONE = new CraftingRecipe("SANDSTONE", "Sandstone", 1, Station.HAND, shape("MM", "MM"), ingredient("sand", 4, "sand"));
    public static final CraftingRecipe RED_SANDSTONE = new CraftingRecipe("RED_SANDSTONE", "Red Sandstone", 1, Station.HAND, shape("MM", "MM"), ingredient("red sand", 4, "red_sand"));
    public static final CraftingRecipe GLOWSTONE = new CraftingRecipe("GLOWSTONE", "Glowstone", 1, Station.HAND, shape("MM", "MM"), ingredient("glowstone dust", 4, "glowstone_dust"));
    public static final CraftingRecipe BRICK_BLOCK = new CraftingRecipe("BRICK_BLOCK", "Brick Block", 1, Station.HAND, shape("MM", "MM"), ingredient("brick", 4, "brick"));
    public static final CraftingRecipe NETHER_BRICK = new CraftingRecipe("NETHER_BRICK", "Nether Brick", 1, Station.HAND, shape("MM", "MM"), ingredient("netherbrick", 4, "netherbrick"));
    public static final CraftingRecipe QUARTZ_BLOCK = new CraftingRecipe("QUARTZ_BLOCK", "Quartz Block", 1, Station.HAND, shape("MM", "MM"), ingredient("quartz", 4, "quartz"));
    public static final CraftingRecipe CLAY = new CraftingRecipe("CLAY", "Clay", 1, Station.HAND, shape("MM", "MM"), ingredient("clay ball", 4, "clay_ball"));
    public static final CraftingRecipe WHITE_WOOL = new CraftingRecipe("WHITE_WOOL", "White Wool", 1, Station.HAND, shape("MM", "MM"), ingredient("string", 4, "string"));
    public static final CraftingRecipe LEATHER = new CraftingRecipe("LEATHER", "Leather", 1, Station.HAND, shape("MM", "MM"), ingredient("rabbit hide", 4, "rabbit_hide"));
    public static final CraftingRecipe PRISMARINE = new CraftingRecipe("PRISMARINE", "Prismarine", 1, Station.HAND, shape("MM", "MM"), ingredient("prismarine shard", 4, "prismarine_shard"));
    public static final CraftingRecipe STONE = new CraftingRecipe("STONE", "Stone", 1, Station.FURNACE, ingredient("cobblestone", 1, "cobblestone"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe SMOOTH_STONE = new CraftingRecipe("SMOOTH_STONE", "Smooth Stone", 1, Station.FURNACE, ingredient("stone", 1, "stone"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe GLASS = new CraftingRecipe("GLASS", "Glass", 1, Station.FURNACE, ingredient("sand", 1, "sand"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe SMOOTH_SANDSTONE = new CraftingRecipe("SMOOTH_SANDSTONE", "Smooth Sandstone", 1, Station.FURNACE, ingredient("sandstone", 1, "sandstone"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe SMOOTH_QUARTZ = new CraftingRecipe("SMOOTH_QUARTZ", "Smooth Quartz", 1, Station.FURNACE, ingredient("quartz block", 1, "quartz_block"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe CRACKED_STONE_BRICKS = new CraftingRecipe("CRACKED_STONE_BRICKS", "Cracked Stone Bricks", 1, Station.FURNACE, ingredient("stone bricks", 1, "stone_bricks"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe BRICK = new CraftingRecipe("BRICK", "Brick", 1, Station.FURNACE, ingredient("clay ball", 1, "clay_ball"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe HARDENED_CLAY = new CraftingRecipe("HARDENED_CLAY", "Hardened Clay", 1, Station.FURNACE, ingredient("clay", 1, "clay"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe NETHERBRICK = new CraftingRecipe("NETHERBRICK", "Netherbrick", 1, Station.FURNACE, ingredient("netherrack", 1, "netherrack"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe GOLD_INGOT = new CraftingRecipe("GOLD_INGOT", "Gold Ingot", 1, Station.FURNACE, ingredient("raw gold", 1, "raw_gold"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe COPPER_INGOT = new CraftingRecipe("COPPER_INGOT", "Copper Ingot", 1, Station.FURNACE, ingredient("raw copper", 1, "raw_copper"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe BAKED_POTATO = new CraftingRecipe("BAKED_POTATO", "Baked Potato", 1, Station.FURNACE, ingredient("potato", 1, "potato"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe COOKED_MUTTON = new CraftingRecipe("COOKED_MUTTON", "Cooked Mutton", 1, Station.FURNACE, ingredient("mutton", 1, "mutton"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe COOKED_PORKCHOP = new CraftingRecipe("COOKED_PORKCHOP", "Cooked Porkchop", 1, Station.FURNACE, ingredient("porkchop", 1, "porkchop"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe COARSE_DIRT = new CraftingRecipe("COARSE_DIRT", "Coarse Dirt", 4, Station.HAND, shape("MS", "SM"), ingredient("dirt", 2, "dirt"), ingredient("gravel", 2, "gravel"));
    public static final CraftingRecipe DIORITE = new CraftingRecipe("DIORITE", "Diorite", 2, Station.HAND, shape("MS", "SM"), ingredient("cobblestone", 2, "cobblestone"), ingredient("quartz", 2, "quartz"));
    public static final CraftingRecipe ANDESITE = new CraftingRecipe("ANDESITE", "Andesite", 2, Station.HAND, ingredient("diorite", 1, "diorite"), ingredient("cobblestone", 1, "cobblestone"));
    public static final CraftingRecipe GRANITE = new CraftingRecipe("GRANITE", "Granite", 1, Station.HAND, ingredient("diorite", 1, "diorite"), ingredient("quartz", 1, "quartz"));
    public static final CraftingRecipe MOSSY_COBBLESTONE = new CraftingRecipe("MOSSY_COBBLESTONE", "Mossy Cobblestone", 1, Station.HAND, ingredient("cobblestone", 1, "cobblestone"), ingredient("moss block", 1, "moss_block"));
    public static final CraftingRecipe MOSSY_STONE_BRICKS = new CraftingRecipe("MOSSY_STONE_BRICKS", "Mossy Stone Bricks", 1, Station.HAND, ingredient("stone bricks", 1, "stone_bricks"), ingredient("moss block", 1, "moss_block"));
    public static final CraftingRecipe MAGMA_CREAM = new CraftingRecipe("MAGMA_CREAM", "Magma Cream", 1, Station.HAND, ingredient("slime ball", 1, "slime_ball"), ingredient("blaze powder", 1, "blaze_powder"));
    public static final CraftingRecipe MAGMA = new CraftingRecipe("MAGMA", "Magma Block", 1, Station.HAND, shape("MM", "MM"), ingredient("magma cream", 4, "magma_cream"));
    public static final CraftingRecipe PRISMARINE_BRICKS = new CraftingRecipe("PRISMARINE_BRICKS", "Prismarine Bricks", 1, Station.TABLE, shape("MMM", "MMM", "MMM"), ingredient("prismarine shards", 9, "prismarine_shard"));
    public static final CraftingRecipe SEA_LANTERN = new CraftingRecipe("SEA_LANTERN", "Sea Lantern", 1, Station.TABLE, shape("MSM", "SSS", "MSM"), ingredient("prismarine shards", 4, "prismarine_shard"), ingredient("prismarine crystals", 5, "prismarine_crystals"));
    public static final CraftingRecipe TNT_RED_SAND = new CraftingRecipe("TNT_RED_SAND", "Tnt", "tnt", 1, Station.TABLE, shape("MSM", "SMS", "MSM"), ingredient("gunpowder", 5, "gunpowder"), ingredient("red sand", 4, "red_sand"));
    public static final CraftingRecipe GLASS_RED_SAND = new CraftingRecipe("GLASS_RED_SAND", "Glass", "glass", 1, Station.FURNACE, List.of(), ingredient("red sand", 1, "red_sand"), ingredient("coal", 1, "coal"));
    public static final CraftingRecipe SPRUCE_SLAB = new CraftingRecipe("SPRUCE_SLAB", "Spruce Slab", 6, Station.TABLE, shape("MMM"), ingredient("spruce planks", 3, "spruce_planks"));
    public static final CraftingRecipe SPRUCE_STAIRS = new CraftingRecipe("SPRUCE_STAIRS", "Spruce Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("spruce planks", 6, "spruce_planks"));
    public static final CraftingRecipe BIRCH_SLAB = new CraftingRecipe("BIRCH_SLAB", "Birch Slab", 6, Station.TABLE, shape("MMM"), ingredient("birch planks", 3, "birch_planks"));
    public static final CraftingRecipe BIRCH_STAIRS = new CraftingRecipe("BIRCH_STAIRS", "Birch Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("birch planks", 6, "birch_planks"));
    public static final CraftingRecipe JUNGLE_SLAB = new CraftingRecipe("JUNGLE_SLAB", "Jungle Slab", 6, Station.TABLE, shape("MMM"), ingredient("jungle planks", 3, "jungle_planks"));
    public static final CraftingRecipe JUNGLE_STAIRS = new CraftingRecipe("JUNGLE_STAIRS", "Jungle Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("jungle planks", 6, "jungle_planks"));
    public static final CraftingRecipe ACACIA_SLAB = new CraftingRecipe("ACACIA_SLAB", "Acacia Slab", 6, Station.TABLE, shape("MMM"), ingredient("acacia planks", 3, "acacia_planks"));
    public static final CraftingRecipe ACACIA_STAIRS = new CraftingRecipe("ACACIA_STAIRS", "Acacia Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("acacia planks", 6, "acacia_planks"));
    public static final CraftingRecipe DARK_OAK_SLAB = new CraftingRecipe("DARK_OAK_SLAB", "Dark Oak Slab", 6, Station.TABLE, shape("MMM"), ingredient("dark oak planks", 3, "dark_oak_planks"));
    public static final CraftingRecipe DARK_OAK_STAIRS = new CraftingRecipe("DARK_OAK_STAIRS", "Dark Oak Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("dark oak planks", 6, "dark_oak_planks"));
    public static final CraftingRecipe CHERRY_SLAB = new CraftingRecipe("CHERRY_SLAB", "Cherry Slab", 6, Station.TABLE, shape("MMM"), ingredient("cherry planks", 3, "cherry_planks"));
    public static final CraftingRecipe CHERRY_STAIRS = new CraftingRecipe("CHERRY_STAIRS", "Cherry Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("cherry planks", 6, "cherry_planks"));
    public static final CraftingRecipe MANGROVE_SLAB = new CraftingRecipe("MANGROVE_SLAB", "Mangrove Slab", 6, Station.TABLE, shape("MMM"), ingredient("mangrove planks", 3, "mangrove_planks"));
    public static final CraftingRecipe MANGROVE_STAIRS = new CraftingRecipe("MANGROVE_STAIRS", "Mangrove Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("mangrove planks", 6, "mangrove_planks"));
    public static final CraftingRecipe PALE_OAK_SLAB = new CraftingRecipe("PALE_OAK_SLAB", "Pale Oak Slab", 6, Station.TABLE, shape("MMM"), ingredient("pale oak planks", 3, "pale_oak_planks"));
    public static final CraftingRecipe PALE_OAK_STAIRS = new CraftingRecipe("PALE_OAK_STAIRS", "Pale Oak Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("pale oak planks", 6, "pale_oak_planks"));
    public static final CraftingRecipe CRIMSON_SLAB = new CraftingRecipe("CRIMSON_SLAB", "Crimson Slab", 6, Station.TABLE, shape("MMM"), ingredient("crimson planks", 3, "crimson_planks"));
    public static final CraftingRecipe CRIMSON_STAIRS = new CraftingRecipe("CRIMSON_STAIRS", "Crimson Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("crimson planks", 6, "crimson_planks"));
    public static final CraftingRecipe WARPED_SLAB = new CraftingRecipe("WARPED_SLAB", "Warped Slab", 6, Station.TABLE, shape("MMM"), ingredient("warped planks", 3, "warped_planks"));
    public static final CraftingRecipe WARPED_STAIRS = new CraftingRecipe("WARPED_STAIRS", "Warped Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("warped planks", 6, "warped_planks"));
    public static final CraftingRecipe BAMBOO_SLAB = new CraftingRecipe("BAMBOO_SLAB", "Bamboo Slab", 6, Station.TABLE, shape("MMM"), ingredient("bamboo planks", 3, "bamboo_planks"));
    public static final CraftingRecipe BAMBOO_STAIRS = new CraftingRecipe("BAMBOO_STAIRS", "Bamboo Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("bamboo planks", 6, "bamboo_planks"));
    public static final CraftingRecipe POPLAR_SLAB = new CraftingRecipe("POPLAR_SLAB", "Poplar Slab", 6, Station.TABLE, shape("MMM"), ingredient("poplar planks", 3, "poplar_planks"));
    public static final CraftingRecipe POPLAR_STAIRS = new CraftingRecipe("POPLAR_STAIRS", "Poplar Stairs", 4, Station.TABLE, shape("M  ", "MM ", "MMM"), ingredient("poplar planks", 6, "poplar_planks"));
    public static final CraftingRecipe GOLDEN_PICKAXE = new CraftingRecipe("GOLDEN_PICKAXE", "Golden Pickaxe", 1, Station.TABLE, shape("MMM", " S ", " S "), ingredient("gold ingots", 3, "gold_ingot"), sticks());
    public static final CraftingRecipe GOLDEN_AXE = new CraftingRecipe("GOLDEN_AXE", "Golden Axe", 1, Station.TABLE, shape("MM", "MS", " S"), ingredient("gold ingot", 3, "gold_ingot"), ingredient("sticks", 2, "stick"));
    public static final CraftingRecipe GOLDEN_SHOVEL = new CraftingRecipe("GOLDEN_SHOVEL", "Golden Shovel", 1, Station.TABLE, shape("M", "S", "S"), ingredient("gold ingot", 1, "gold_ingot"), ingredient("sticks", 2, "stick"));

    public static final int MAX_CRAFTS = 64;
    public static final String TABLE_BLOCK = "minecraft:crafting_table";
    public static final String FURNACE_BLOCK = "minecraft:furnace";
    public enum Station { HAND, TABLE, FURNACE }
    static { loadCatalogue(); }
    private static volatile Map<Integer, List<CraftingRecipe>> byOutput = indexOutputs();

    private static Map<Integer, List<CraftingRecipe>> indexOutputs() {
        return BY_NAME.values().stream()
            .filter(recipe -> recipe.station != Station.FURNACE)
            .collect(Collectors.groupingBy(recipe -> recipe.output.materialIndex(), Collectors.toUnmodifiableList()));
    }
    private static final Map<Integer, BuildingInventory.Stack> SMELTING = BY_NAME.values().stream()
            .filter(recipe -> recipe.station == Station.FURNACE)
            .collect(Collectors.toUnmodifiableMap(CraftingRecipe::smeltingInput, CraftingRecipe::output));
    private static volatile List<CraftingRecipe> handRecipes = recipesFor(Station.HAND);
    private static volatile List<CraftingRecipe> tableRecipes = recipesFor(Station.TABLE);
    private static final List<CraftingRecipe> FURNACE_RECIPES = recipesFor(Station.FURNACE);
    private final String name;
    private final String title;
    private final BuildingInventory.Stack output;
    private final Station station;
    private final List<Ingredient> ingredients;
    private final List<String> pattern;

    private CraftingRecipe(String name, String title, int outputCount, Station station, Ingredient... ingredients) {
        this(name, title, outputCount, station, List.of(), ingredients);
    }

    private CraftingRecipe(String name, String title, int outputCount, Station station, List<String> pattern, Ingredient... ingredients) {
        this(name, title, null, outputCount, station, pattern, ingredients);
    }

    private CraftingRecipe(String name, String title, String result, int outputCount, Station station, List<String> pattern, Ingredient... ingredients) {
        this.name = name;
        this.title = title;
        this.output = new BuildingInventory.Stack(material(result == null ? name().toLowerCase(Locale.ROOT) : result), outputCount);
        this.station = station;
        this.ingredients = List.of(ingredients);
        this.pattern = pattern;
        if (BY_NAME.putIfAbsent(name, this) != null) throw new IllegalArgumentException("Duplicate recipe " + name);
    }

    public static AutoCloseable register(String id, String result, int count, List<String> inputs) {
        if (count < 1 || count > 64 || inputs.isEmpty() || inputs.size() > 9)
            throw new IllegalArgumentException("Invalid recipe size");
        var costs = new LinkedHashMap<String, Integer>();
        for (String input : inputs) costs.merge(input.replaceFirst("^minecraft:", ""), 1, Integer::sum);
        var ingredients = costs.entrySet().stream().map(e -> ingredient(e.getKey(), e.getValue(), e.getKey()))
                .toArray(Ingredient[]::new);
        CraftingRecipe recipe;
        synchronized (BY_NAME) {
            recipe = new CraftingRecipe(id, id, result.replaceFirst("^minecraft:", ""), count,
                    inputs.size() <= 4 ? Station.HAND : Station.TABLE, List.of(), ingredients);
            refreshRecipes();
        }
        return () -> {
            synchronized (BY_NAME) {
                if (BY_NAME.remove(id, recipe)) refreshRecipes();
            }
        };
    }

    private static void refreshRecipes() {
        byOutput = indexOutputs();
        handRecipes = recipesFor(Station.HAND);
        tableRecipes = recipesFor(Station.TABLE);
    }

    public String name() { return name; }
    public static CraftingRecipe[] values() {
        synchronized (BY_NAME) { return BY_NAME.values().toArray(CraftingRecipe[]::new); }
    }
    public static CraftingRecipe valueOf(String name) {
        CraftingRecipe recipe;
        synchronized (BY_NAME) { recipe = BY_NAME.get(name); }
        if (recipe == null) throw new IllegalArgumentException("Unknown recipe " + name);
        return recipe;
    }

    public static List<CraftingRecipe> forOutput(int material) {
        return byOutput.getOrDefault(material, List.of());
    }

    public boolean fitsGrid(int width) {
        return station == Station.HAND || station == Station.TABLE && width == 3;
    }

    public static BuildingInventory.Stack smelt(int material) {
        return SMELTING.getOrDefault(material, BuildingInventory.Stack.EMPTY);
    }

    private static void loadCatalogue() {
        var originals = List.copyOf(BY_NAME.values());
        String path = "/bedrock/1.26.70/recipes.tsv";
        try (var stream = CraftingRecipe.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing Bedrock resource " + path);
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                int index = 0;
                for (String line; (line = reader.readLine()) != null;) {
                    index++;
                    String[] fields = line.split("\t");
                    String result = fields[0];
                    int count = Integer.parseInt(fields[1]);
                    String shape = fields[2];
                    String[] inputs = fields[3].split(",");
                    boolean furnace = shape.equals("F");
                    boolean shapeless = shape.equals("-");
                    var pattern = furnace || shapeless ? List.<String>of()
                            : List.of(shape.replace('_', ' ').replace('A', 'M').replace('B', 'S').replace('C', 'T').split("/"));
                    int size = shapeless ? inputs.length : 0;
                    Station station = furnace ? Station.FURNACE : size > 4 || pattern.size() > 2
                            || !pattern.isEmpty() && pattern.getFirst().length() > 2 ? Station.TABLE : Station.HAND;
                    var costs = new LinkedHashMap<Integer, Integer>();
                    for (int i = 0; i < inputs.length; i++) {
                        int amount = furnace || shapeless ? 1 : occurrences(shape, (char) ('A' + i));
                        costs.merge(material(inputs[i]), amount, Integer::sum);
                    }
                    int outputIndex = material(result);
                    if (originals.stream().anyMatch(recipe -> recipe.output.materialIndex() == outputIndex
                            && (furnace ? recipe.station == Station.FURNACE && recipe.smeltingInput() == material(inputs[0])
                            : recipe.station != Station.FURNACE && recipe.matchesCosts(costs, 1)))) continue;
                    var ingredients = new ArrayList<Ingredient>();
                    costs.forEach((id, amount) -> ingredients.add(new Ingredient(
                            ItemRegistry.MATERIALS.get(id).identifier().substring(10).replace('_', ' '), amount, List.of(id))));
                    if (furnace) ingredients.add(ingredient("coal", 1, "coal"));
                    new CraftingRecipe(result.toUpperCase(Locale.ROOT) + "_" + index, result.replace('_', ' '),
                            result, count, station, pattern, ingredients.toArray(Ingredient[]::new));
                }
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static int occurrences(String shape, char symbol) {
        int count = 0;
        for (int i = 0; i < shape.length(); i++) if (shape.charAt(i) == symbol) count++;
        return count;
    }

    private static List<CraftingRecipe> recipesFor(Station station) {
        return BY_NAME.values().stream().filter(recipe -> recipe.station == station
                || station == Station.TABLE && recipe.station == Station.HAND).toList();
    }

    public static List<CraftingRecipe> recipes(Station station) {
        return switch (station) {
            case HAND -> handRecipes;
            case TABLE -> tableRecipes;
            case FURNACE -> FURNACE_RECIPES;
        };
    }
    public int outputCount() { return output.count(); }
    public String title() { return title; }
    public List<String> pattern() { return pattern; }
    public BuildingInventory.Stack output() { return output; }
    public List<Integer> materials(char symbol) {
        return switch (symbol) {
            case 'M' -> ingredients.getFirst().materials();
            case 'T' -> ingredients.size() > 2 ? ingredients.get(2).materials() : List.of();
            case 'S' -> ingredients.size() > 1 ? ingredients.get(1).materials() : List.of();
            default -> List.of();
        };
    }
    public boolean shapeless() { return station != Station.FURNACE && pattern.isEmpty(); }

    public List<String> descriptors() {
        var names = new ArrayList<String>();
        if (shapeless()) {
            for (var ingredient : ingredients) {
                for (int i = 0; i < ingredient.count(); i++) names.add(descriptor(ingredient.materials()));
            }
        } else {
            for (String row : pattern) {
                for (int i = 0; i < row.length(); i++) names.add(descriptor(materials(row.charAt(i))));
            }
        }
        return List.copyOf(names);
    }

    private static String descriptor(List<Integer> materials) {
        if (materials.isEmpty()) return "";
        if (materials.size() > 1) return "#minecraft:planks";
        return ItemRegistry.MATERIALS.get(materials.getFirst()).identifier();
    }

    public boolean matchesCosts(java.util.Map<Integer, Integer> costs, int crafts) {
        int total = 0;
        for (Ingredient ingredient : ingredients) {
            int supplied = 0;
            for (int index : ingredient.materials()) supplied += costs.getOrDefault(index, 0);
            if (supplied != ingredient.count() * crafts) return false;
            total += supplied;
        }
        return total == costs.values().stream().mapToInt(Integer::intValue).sum();
    }

    public int smeltingInput() { return ingredients.getFirst().materials().getFirst(); }

    private static List<String> shape(String... rows) { return List.of(rows); }

    public String requirements() {
        return String.join(" + ", ingredients.stream().map(ingredient -> ingredient.count() + " " + ingredient.label()).toList());
    }

    public List<BuildingInventory.Stack> consumeIngredients(BuildingInventory inventory, int crafts) {
        if (crafts < 1 || crafts > MAX_CRAFTS) return null;
        var remaining = new ArrayList<>(inventory.slots());
        for (Ingredient ingredient : ingredients) {
            int needed = ingredient.count() * crafts;
            for (int slot = 0; needed > 0 && slot < remaining.size(); slot++) {
                var stack = remaining.get(slot);
                if (!ingredient.materials().contains(stack.materialIndex())) continue;
                int consumed = Math.min(needed, stack.count());
                remaining.set(slot, stack.withCount(stack.count() - consumed));
                needed -= consumed;
            }
            if (needed > 0) return null;
        }
        return remaining;
    }

    public Result craft(BuildingInventory inventory, int crafts) {
        if (crafts < 1 || crafts > MAX_CRAFTS) return new Result(inventory, "Choose between 1 and 64 crafts.");
        var remaining = consumeIngredients(inventory, crafts);
        if (remaining == null) return new Result(inventory, "Missing ingredients. Each craft needs " + requirements() + ".");
        var crafted = new BuildingInventory(remaining, inventory.cursor());
        int maxStack = ItemRegistry.MATERIALS.get(output.materialIndex()).maxStackSize();
        for (int left = crafts * output.count(); left > 0; left -= maxStack) {
            var added = crafted.insert(output.withCount(Math.min(left, maxStack)));
            if (added.remainder().count() > 0) return new Result(inventory, "Make room in your inventory first.");
            crafted = added.inventory();
        }
        return new Result(crafted, null);
    }

    private static Ingredient planks(int count) {
        return new Ingredient("planks", count, ItemRegistry.MATERIALS.stream()
                .filter(item -> item.identifier().endsWith("_planks"))
                .map(item -> ItemRegistry.materialIndex(item.identifier())).toList());
    }
    private static Ingredient sticks() { return ingredient("sticks", 2, "stick"); }

    private static Ingredient ingredient(String label, int count, String... items) {
        return new Ingredient(label, count, Arrays.stream(items).map(CraftingRecipe::material).toList());
    }

    private static int material(String identifier) {
        int index = ItemRegistry.materialIndex("minecraft:" + identifier);
        if (index < 0) throw new IllegalStateException("Missing crafting material " + identifier);
        return index;
    }

    private record Ingredient(String label, int count, List<Integer> materials) {}
    public record Result(BuildingInventory inventory, String error) {}
}
