package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.extension.PluginEntity;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MobPlacementTest {
    @Test void spawnedEntityRequiresSupportAndCanBeRemoved() {
        var states = BedrockVanillaBlockData.load().blockStates();
        var settings = WorldSettings.overworld("mobs", 1L, 1, new BlockPosition(8, 64, 8));
        try (var world = new World(settings, states, new MemoryWorldProvider(), (context, chunk) -> {})) {
            var mobs = new MobManager();
            var type = new PluginEntity.Type("test:hen", "minecraft:chicken", 4);
            assertTrue(mobs.spawnCustom(type, world, 8.5f, 64, 8.5f, () -> {}).isEmpty());
            world.setBlockState(8, 63, 8, states.type("minecraft:stone").defaultState());
            var actor = mobs.spawnCustom(type, world, 8.5f, 64, 8.5f, () -> {}).orElseThrow();
            assertEquals(4, actor.state().orElseThrow().health());
            assertFalse(actor.move(Float.NaN, 64, 8, 0));
            actor.close();
            assertTrue(mobs.snapshot().isEmpty());
        }
    }
}
