package com.jaiden.steorra.api.block;

import java.util.Map;

public final class VanillaBlocks {
    public static final BlockProperty<String> PILLAR_AXIS = BlockProperty.string("pillar_axis", "y", "x", "y", "z");

    public static final BlockType AIR = BlockType.builder("minecraft:air").build();
    public static final BlockType STONE = BlockType.builder("minecraft:stone").build();
    public static final BlockType DIRT = BlockType.builder("minecraft:dirt").build();
    public static final BlockType GRASS_BLOCK = BlockType.builder("minecraft:grass_block").build();
    public static final BlockType COBBLESTONE = BlockType.builder("minecraft:cobblestone").build();
    public static final BlockType BEDROCK = BlockType.builder("minecraft:bedrock").build();
    public static final BlockType OAK_LOG = BlockType.builder("minecraft:oak_log")
            .property(PILLAR_AXIS)
            .defaultState(Map.of("pillar_axis", "y"))
            .build();

    private VanillaBlocks() {}

    public static BlockStateRegistry createBootstrapRegistry() {
        BlockStateRegistry registry = new BlockStateRegistry();
        registry.register(AIR);
        registry.register(STONE);
        registry.register(DIRT);
        registry.register(GRASS_BLOCK);
        registry.register(COBBLESTONE);
        registry.register(BEDROCK);
        registry.register(OAK_LOG);
        registry.freeze();
        return registry;
    }
}
