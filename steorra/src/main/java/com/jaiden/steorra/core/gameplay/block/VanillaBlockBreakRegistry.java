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

    private static void applyOverrides(Map<String, BlockBreakProfile> profiles) {
        profiles.put("minecraft:white_wool", new BlockBreakProfile(0.8F, MiningTool.ToolType.SHEARS, 0, true));
        profiles.put("minecraft:white_concrete", new BlockBreakProfile(1.8F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:glass", new BlockBreakProfile(0.3F, MiningTool.ToolType.HAND, 0, true));
        profiles.put("minecraft:air", new BlockBreakProfile(0.0F, MiningTool.ToolType.HAND, 0, true));
        profiles.put("minecraft:bedrock", BlockBreakProfile.UNBREAKABLE);
        profiles.put("minecraft:water", BlockBreakProfile.UNBREAKABLE);
        profiles.put("minecraft:flowing_water", BlockBreakProfile.UNBREAKABLE);
        profiles.put("minecraft:lava", BlockBreakProfile.UNBREAKABLE);
        profiles.put("minecraft:flowing_lava", BlockBreakProfile.UNBREAKABLE);
        profiles.put("minecraft:stone", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:cobblestone", new BlockBreakProfile(2.0F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:stone_bricks", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:brick_block", new BlockBreakProfile(2.0F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:sandstone", new BlockBreakProfile(0.8F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:polished_andesite", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:deepslate", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:amethyst_block", new BlockBreakProfile(1.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:obsidian", new BlockBreakProfile(50.0F, MiningTool.ToolType.PICKAXE, 4, false));
        profiles.put("minecraft:dirt", new BlockBreakProfile(0.5F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:grass_block", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:farmland", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:sand", new BlockBreakProfile(0.5F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:red_sand", new BlockBreakProfile(0.5F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:bookshelf", new BlockBreakProfile(1.5F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:melon_block", new BlockBreakProfile(1F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:clay", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:glowstone", new BlockBreakProfile(0.3F, MiningTool.ToolType.HAND, 0, true));
        profiles.put("minecraft:sea_lantern", new BlockBreakProfile(0.3F, MiningTool.ToolType.HAND, 0, true));
        profiles.put("minecraft:gravel", new BlockBreakProfile(0.6F, MiningTool.ToolType.SHOVEL, 0, true));
        profiles.put("minecraft:oak_log", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:spruce_log", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:oak_planks", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:spruce_planks", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:oak_slab", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:oak_double_slab", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:oak_stairs", new BlockBreakProfile(2.0F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:chest", new BlockBreakProfile(2.5F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:cactus", new BlockBreakProfile(0.4F, MiningTool.ToolType.HAND, 0, true));
        profiles.put("minecraft:short_grass", PLANT);
        profiles.put("minecraft:deadbush", PLANT);
        profiles.put("minecraft:dandelion", PLANT);
        profiles.put("minecraft:poppy", PLANT);
        profiles.put("minecraft:crafting_table", new BlockBreakProfile(2.5F, MiningTool.ToolType.AXE, 0, true));
        profiles.put("minecraft:furnace", new BlockBreakProfile(3.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:lit_furnace", new BlockBreakProfile(3.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:coal_ore", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:deepslate_coal_ore", new BlockBreakProfile(4.5F, MiningTool.ToolType.PICKAXE, 1, false));
        profiles.put("minecraft:iron_ore", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 2, false));
        profiles.put("minecraft:deepslate_iron_ore", new BlockBreakProfile(4.5F, MiningTool.ToolType.PICKAXE, 2, false));
        profiles.put("minecraft:diamond_ore", new BlockBreakProfile(3.0F, MiningTool.ToolType.PICKAXE, 3, false));
        profiles.put("minecraft:deepslate_diamond_ore", new BlockBreakProfile(4.5F, MiningTool.ToolType.PICKAXE, 3, false));
        profiles.put("minecraft:wheat", PLANT);
        profiles.put("minecraft:carrots", PLANT);
        profiles.put("minecraft:potatoes", PLANT);
        profiles.put("minecraft:beetroot", PLANT);
    }

    private VanillaBlockBreakRegistry() {}

    private static final Map<String, BlockBreakProfile> CATALOGUE = loadProfiles();

    private static Map<String, BlockBreakProfile> loadProfiles() {
        var profiles = new HashMap<String, BlockBreakProfile>();
        String path = "/bedrock/1.26.70/mining.tsv";
        try (var stream = VanillaBlockBreakRegistry.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing Bedrock resource " + path);
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                for (String row; (row = reader.readLine()) != null;) {
                    var fields = row.split("\t");
                    int tier = Integer.parseInt(fields[3]);
                    profiles.put("minecraft:" + fields[0], new BlockBreakProfile(Float.parseFloat(fields[1]),
                            MiningTool.ToolType.valueOf(fields[2]), tier, tier == 0));
                }
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        applyOverrides(profiles);
        profiles.put("minecraft:lit_redstone_ore", profiles.get("minecraft:redstone_ore"));
        profiles.put("minecraft:lit_deepslate_redstone_ore", profiles.get("minecraft:deepslate_redstone_ore"));
        return Map.copyOf(profiles);
    }

    public static BlockBreakProfile profile(BlockState state) {
        return CATALOGUE.getOrDefault(Objects.requireNonNull(state, "state").identifier(), DEFAULT);
    }
}
