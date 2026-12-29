package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.event.BlockBurnEvent;
import com.jaiden.steorra.api.event.BlockSpreadEvent;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

class FireSimulationTest {
    private final BlockPosition source = new BlockPosition(8, 64, 8);
    private final World world = new World(WorldSettings.overworld("fire", 1L, 1, source),
            BedrockVanillaBlockData.load().blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
    private final FireSimulation fire = new FireSimulation(world, (pos, delay) -> {}, bound -> bound == 3 ? 1 : 0);

    private void place(int x, int y, String id) {
        world.setBlockState(x, y, 8, world.blockStates().type("minecraft:" + id).defaultState());
    }

    @BeforeEach void setup() {
        world.addBlockChangeListener(fire::changed);
        place(8, 63, "stone");
        place(8, 64, "fire");
    }

    @AfterEach void close() { world.close(); }

    @Test void spreadPrecedesBurnAndLosingSupportRemovesFire() {
        place(9, 64, "oak_planks");
        place(7, 64, "oak_planks");
        fire.tick(source);
        assertEquals("minecraft:fire", world.blockState(9, 65, 8).identifier());
        assertEquals("minecraft:air", world.blockState(7, 65, 8).identifier());
        fire.tick(source);
        assertEquals("minecraft:oak_planks", world.blockState(9, 64, 8).identifier());
        fire.tick(source);
        assertEquals("minecraft:air", world.blockState(9, 64, 8).identifier());
        assertEquals("minecraft:air", world.blockState(9, 65, 8).identifier());
        assertEquals("minecraft:oak_planks", world.blockState(7, 64, 8).identifier());
    }

    @Test void protectionCanCancelBothSpreadAndBurn() {
        var events = new EventBus();
        events.register(BlockSpreadEvent.class, e -> e.setCancelled(true));
        events.register(BlockBurnEvent.class, e -> e.setCancelled(true));
        fire.setEventBus(events);
        place(9, 64, "oak_planks");
        for (int i = 0; i < 6; i++) fire.tick(source);
        assertEquals("minecraft:air", world.blockState(9, 65, 8).identifier());
        assertEquals("minecraft:oak_planks", world.blockState(9, 64, 8).identifier());
    }

    @Test void wallFlamesTrackFuelAndKeepTheirShapeAsTheyAge() {
        place(8, 64, "air");
        place(8, 63, "air");
        assertNull(fire.placement(source));
        place(9, 64, "oak_planks");
        var state = fire.placement(source);
        assertEquals(true, state.get("minecraft:connection_east"));
        world.setBlockState(8, 64, 8, state);
        fire.tick(source);
        assertEquals(true, world.blockState(8, 64, 8).get("minecraft:connection_east"));
        place(7, 64, "oak_planks");
        place(9, 64, "air");
        var updated = world.blockState(8, 64, 8);
        assertEquals(false, updated.get("minecraft:connection_east"));
        assertEquals(true, updated.get("minecraft:connection_west"));
        assertEquals(1, updated.get("age"));
        place(7, 64, "air");
        assertEquals("minecraft:air", world.blockState(8, 64, 8).identifier());
    }

    @Test void expiresOnStoneButPersistsOnNetherrack() {
        for (int i = 0; i < 4; i++) fire.tick(source);
        assertEquals("minecraft:air", world.blockState(8, 64, 8).identifier());
        place(8, 63, "netherrack");
        place(8, 64, "fire");
        for (int i = 0; i < 20; i++) fire.tick(source);
        assertEquals("minecraft:fire", world.blockState(8, 64, 8).identifier());
        place(8, 63, "air");
        assertEquals("minecraft:air", world.blockState(8, 64, 8).identifier());
    }
}
