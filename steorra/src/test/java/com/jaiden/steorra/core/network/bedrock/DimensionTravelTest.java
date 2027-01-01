package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.packet.*;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.*;
import com.jaiden.steorra.core.world.*;
import com.jaiden.steorra.core.world.generator.FlatWorldGenerator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class DimensionTravelTest {
    private static final BedrockVanillaBlockData.LoadedBlockData DATA = BedrockVanillaBlockData.load();
    private final WorldManager worlds = new WorldManager();
    private final BedrockSessionTest.Transport transport = new BedrockSessionTest.Transport();
    private final BedrockSession session = new BedrockSession(transport);
    private final World home = new World(WorldSettings.overworld("home", 42, 1, new BlockPosition(8, 64, 8)),
            DATA.blockStates(), new MemoryWorldProvider(), new FlatWorldGenerator(63));

    @BeforeEach void setup() {
        worlds.register(home);
        new WorldEngine(Map.of("nether", true, "end", true)).initialize(worlds, false, true);
        session.handleBatch(BedrockSessionTest.settings(BedrockProtocol.PROTOCOL_VERSION));
        session.attachWorld(home);
        session.storage = new BuildingStorage(home, null);
        session.blockRuntimeIds = DATA.runtimeIds();
        session.player = new SteorraPlayer(UUID.randomUUID(), "Traveler", "", transport.remoteAddress(), 1, 1, home);
        session.player.markInitialized();
        session.player.setGameMode(1);
        session.enterPlay();
        move(8, 64, 8);
        session.movement.updatePlayerActorData(false, true);
        session.playerTracker = new BedrockPlayerTracker();
        session.playerTracker.join(session, session.playerSnapshot());
        transport.drain();
    }

    private void move(int x, int y, int z) {
        session.player.updateInput(x + .5F, y + BedrockProtocol.PLAYER_POSITION_OFFSET, z + .5F, 0, 0, 0, true, 1);
    }

    @AfterEach void close() {
        session.close();
        worlds.close();
    }

    private BedrockInventory.ItemUse held(String id, BlockPosition pos, int face) {
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0,
                new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:" + id), 1)));
        var block = new BedrockBinary.BlockPosition(pos.x(), pos.y(), pos.z());
        return new BedrockInventory.ItemUse(0, block, face, 0, 0, BedrockBuilding.stack(session.player, 0, DATA.runtimeIds()));
    }

    @ParameterizedTest @ValueSource(strings = {"home_nether", "home_end"})
    void worldCommandDoesNotRequireClientToAcknowledgeFirst(String name) {
        for (var target : List.of(worlds.world(name), home)) {
            var results = new ArrayList<Boolean>();
            session.transferToWorld(session.player, target, results::add);
            transport.drain();
            assertEquals(List.of(true), results);
            assertSame(target, session.currentWorld);
            assertSame(target, session.player.world());
            assertFalse(session.travel.busy());
            assertFalse(transport.isClosed());
        }
    }

    @Test void frameFacesBuilderAndSurvivalConsumesOneEye() {
        var floor = new BlockPosition(8, 63, 10);
        var frame = new BlockPosition(8, 64, 10);
        var placement = BedrockBuilding.resolvePlacement(home, held("end_portal_frame", floor, 1), frame, 0);
        assertNotNull(placement);
        assertEquals("north", placement.replacement().get("minecraft:cardinal_direction"));
        home.setBlockState(8, 64, 10, placement.replacement());
        session.player.setGameMode(0);
        var eye = held("ender_eye", frame, 1);
        session.building.insertEye(eye, frame, worlds);
        assertTrue(Boolean.TRUE.equals(home.blockState(8, 64, 10).get("end_portal_eye_bit")));
        assertEquals(0, session.player.heldItem().count());
        session.building.insertEye(held("ender_eye", frame, 1), frame, worlds);
        assertEquals(1, session.player.heldItem().count());
    }

    @Test void conventionalNetherFrameRequiresIntactRim() {
        var obsidian = DATA.blockStates().type("minecraft:obsidian").defaultState();
        for (int z = 6; z <= 9; z++) for (int y = 63; y <= 67; y++)
            if ((z == 6 || z == 9) != (y == 63 || y == 67)) home.setBlockState(8, y, z, obsidian);
        var bottom = new BlockPosition(8, 63, 7);
        session.building.handleFlintAndSteel(held("flint_and_steel", bottom, 1), bottom, worlds);
        assertEquals("minecraft:portal", home.blockState(8, 64, 7).identifier());
        home.setBlockState(8, 65, 6, DATA.blockStates().type("minecraft:air").defaultState());
        assertEquals("minecraft:air", home.blockState(8, 64, 7).identifier());
        assertTrue(Portals.ignition(worlds, home, new BlockPosition(8, 64, 7)).isEmpty());
    }

    @Test void terrainEncodesForBothDimensions() {
        try (var worker = new com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation(DATA.runtimeIds())) {
            for (var name : List.of("home_nether", "home_end")) {
                var target = worlds.world(name);
                var prepared = worker.tryPrepare(target, new ChunkPos(0, 0)).join();
                assertTrue(prepared.isCurrent(target));
                assertTrue(prepared.batch().length > 0);
            }
        }
    }

    @Test void sideIgnitionOfLargeFrameAndNetherRoundTrip() {
        var obsidian = DATA.blockStates().type("minecraft:obsidian").defaultState();
        for (int x = 6; x <= 10; x++) for (int y = 63; y <= 68; y++)
            if (x == 6 || x == 10 || y == 63 || y == 68) home.setBlockState(x, y, 8, obsidian);
        var side = new BlockPosition(6, 66, 8);
        session.building.handleFlintAndSteel(held("flint_and_steel", side, 5), side, worlds);
        assertEquals("minecraft:portal", home.blockState(8, 64, 8).identifier());
        session.hazards.checkPortal(worlds);
        transport.drain();
        assertSame(worlds.world("home_nether"), session.currentWorld);
        move(0, 65, 0);
        session.hazards.checkPortal(worlds);
        move(0, 65, 5);
        session.hazards.checkPortal(worlds);
        transport.drain();
        assertSame(home, session.currentWorld);
        assertFalse(transport.isClosed());
    }

    @Test void eyesOpenEndRingOverLavaAndExitReturnsHome() {
        var frames = new ArrayList<BlockPosition>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (Math.abs(x) == 2 && Math.abs(z) == 2) continue;
            if (Math.max(Math.abs(x), Math.abs(z)) == 2) {
                String face = x == -2 ? "east" : x == 2 ? "west" : z == -2 ? "south" : "north";
                home.setBlockState(8+x, 64, 8+z, DATA.blockStates().requireState("minecraft:end_portal_frame",
                        Map.of("minecraft:cardinal_direction", face, "end_portal_eye_bit", false)));
                frames.add(new BlockPosition(8+x, 64, 8+z));
            } else home.setBlockState(8+x, 64, 8+z, DATA.blockStates().type("minecraft:lava").defaultState());
        }
        for (var frame : frames) {
            assertEquals("minecraft:lava", home.blockState(8, 64, 8).identifier());
            session.building.insertEye(held("ender_eye", frame, 1), frame, worlds);
        }
        assertEquals("minecraft:end_portal", home.blockState(8, 64, 8).identifier());
        session.hazards.checkPortal(worlds);
        transport.drain();
        assertSame(worlds.world("home_end"), session.currentWorld);
        session.hazards.checkPortal(worlds);
        move(0, 65, 6);
        session.hazards.checkPortal(worlds);
        transport.drain();
        assertSame(home, session.currentWorld);
        assertFalse(transport.isClosed());
    }
}
