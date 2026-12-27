package com.jaiden.steorra.core.gameplay.block;

import com.jaiden.steorra.api.block.BlockState;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

import java.util.Map;
import java.util.Objects;

public final class VanillaBlockBreakRegistry {
    private static final BlockBreakProfile DEFAULT = new BlockBreakProfile(
            1.0F, MiningTool.ToolType.HAND, 0, true);
    private static final BlockBreakProfile PLANT = new BlockBreakProfile(0.0F, MiningTool.ToolType.HAND, 0, true);

    private static final Map<String, BlockBreakProfile> PROFILES = Map.ofEntries(
            Map.entry("minecraft:white_wool", new BlockBreakProfile(0.8F, MiningTool.ToolType.SHEARS, 0, true)),
            Map.entry("minecraft:white_concrete", new BlockBreakProfile(1.8F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:glass", new BlockBreakProfile(0.3F, MiningTool.ToolType.HAND, 0, true)),
            Map.entry("minecraft:air", new BlockBreakProfile(0.0F, MiningTool.ToolType.HAND, 0, true)),
            Map.entry("minecraft:bedrock", BlockBreakProfile.UNBREAKABLE),
            Map.entry("minecraft:water", BlockBreakProfile.UNBREAKABLE),
            Map.entry("minecraft:flowing_water", BlockBreakProfile.UNBREAKABLE),
            Map.entry("minecraft:lava", BlockBreakProfile.UNBREAKABLE),
            Map.entry("minecraft:flowing_lava", BlockBreakProfile.UNBREAKABLE),
            Map.entry("minecraft:stone", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:cobblestone", new BlockBreakProfile(2.0F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:stone_bricks", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:brick_block", new BlockBreakProfile(2.0F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:sandstone", new BlockBreakProfile(0.8F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:polished_andesite", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:deepslate", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:amethyst_block", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:obsidian", new BlockBreakProfile(50.0F, MiningTool.ToolType.PICKAXE, 4, false)),
            Map.entry("minecraft:dirt", new BlockBreakProfile(0.5F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:grass_block", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:farmland", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:sand", new BlockBreakProfile(0.5F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:red_sand", new BlockBreakProfile(0.5F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:bookshelf", new BlockBreakProfile(1.5F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:melon_block", new BlockBreakProfile(1F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:clay", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:glowstone", new BlockBreakProfile(0.3F, MiningTool.ToolType.HAND, 0, true)),
            Map.entry("minecraft:sea_lantern", new BlockBreakProfile(0.3F, MiningTool.ToolType.HAND, 0, true)),
            Map.entry("minecraft:gravel", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true)),
            Map.entry("minecraft:oak_log", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:spruce_log", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:oak_planks", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:spruce_planks", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:oak_slab", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:oak_double_slab", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:oak_stairs", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:chest", new BlockBreakProfile(2.5F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:cactus", new BlockBreakProfile(0.4F, MiningTool.ToolType.HAND, 0, true)),
            Map.entry("minecraft:short_grass", PLANT),
            Map.entry("minecraft:deadbush", PLANT),
            Map.entry("minecraft:dandelion", PLANT),
            Map.entry("minecraft:poppy", PLANT),
            Map.entry("minecraft:crafting_table", new BlockBreakProfile(2.5F, MiningTool.ToolType.AXE, 0, true)),
            Map.entry("minecraft:furnace", new BlockBreakProfile(3.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:lit_furnace", new BlockBreakProfile(3.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:coal_ore", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:deepslate_coal_ore", new BlockBreakProfile(4.5F, MiningTool.ToolType.PICKAXE, 1, false)),
            Map.entry("minecraft:iron_ore", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 2, false)),
            Map.entry("minecraft:deepslate_iron_ore", new BlockBreakProfile(4.5F, MiningTool.ToolType.PICKAXE, 2, false)),
            Map.entry("minecraft:diamond_ore", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 3, false)),
            Map.entry("minecraft:deepslate_diamond_ore", new BlockBreakProfile(4.5F, MiningTool.ToolType.PICKAXE, 3, false)),
            Map.entry("minecraft:wheat", PLANT),
            Map.entry("minecraft:carrots", PLANT),
            Map.entry("minecraft:potatoes", PLANT),
            Map.entry("minecraft:beetroot", PLANT)
    );

    private VanillaBlockBreakRegistry() {}

    private static final Map<String, BlockBreakProfile> CATALOGUE = loadProfiles();

    private static Map<String, BlockBreakProfile> loadProfiles() {
        var profiles = new HashMap<String, BlockBreakProfile>();
        try (var reader = new BufferedReader(new InputStreamReader(
                VanillaBlockBreakRegistry.class.getResourceAsStream("/bedrock/1.26.70/mining.tsv"), StandardCharsets.UTF_8))) {
            for (String row; (row = reader.readLine()) != null;) {
                var fields = row.split("\t");
                int tier = Integer.parseInt(fields[3]);
                profiles.put("minecraft:" + fields[0], new BlockBreakProfile(Float.parseFloat(fields[1]),
                        MiningTool.ToolType.valueOf(fields[2]), tier, tier == 0));
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        profiles.putAll(PROFILES);
        profiles.put("minecraft:lit_redstone_ore", profiles.get("minecraft:redstone_ore"));
        profiles.put("minecraft:lit_deepslate_redstone_ore", profiles.get("minecraft:deepslate_redstone_ore"));
        return Map.copyOf(profiles);
    }

    public static BlockBreakProfile profile(BlockState state) {
        return CATALOGUE.getOrDefault(Objects.requireNonNull(state, "state").identifier(), DEFAULT);
    }
}
