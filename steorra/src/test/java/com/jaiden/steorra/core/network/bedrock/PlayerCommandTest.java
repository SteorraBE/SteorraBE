package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.PlayerLocation;
import com.jaiden.steorra.core.player.SurvivalSlots;
import java.util.ArrayList;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlayerCommandTest {
    private static final BedrockVanillaBlockData.LoadedBlockData DATA = BedrockVanillaBlockData.load();
    private final BedrockSessionTest.Transport transport = new BedrockSessionTest.Transport();
    private final BedrockSession session = new BedrockSession(transport);
    private final Stack stone = new Stack(ItemRegistry.materialIndex("minecraft:stone"), 12);
    private World world;
    private SteorraPlayer player;
    private BuildingStorage storage;

    @BeforeEach
    void join() {
        var settings = WorldSettings.overworld("drops", 1L, 1, new BlockPosition(8, 64, 8));
        world = new World(settings, DATA.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
        for (int z = 7; z < 16; z++) world.setBlockState(8, 63, z, DATA.blockStates().type("minecraft:stone").defaultState());
        session.handleBatch(BedrockSessionTest.settings(BedrockProtocol.PROTOCOL_VERSION));
        session.attachWorld(world);
        session.blockRuntimeIds = DATA.runtimeIds();
        player = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
        session.player = player;
        player.markInitialized();
        player.updateInput(8.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 8.5F, 0, 0, 0, true, 1);
        storage = new BuildingStorage(world, null);
        session.storage = storage;
        session.enterPlay();
        setInventory(BuildingInventory.empty().withSlot(0, stone));
    }

    @AfterEach
    void leave() {
        session.close();
        world.close();
    }

    private void setInventory(BuildingInventory inventory) {
        var snapshot = player.inventory();
        assertTrue(player.commitInventory(snapshot, player.gameMode(), inventory, snapshot.equipment()));
    }

    @Test
    void targetResolutionHandlesNamesAndSelectors() {
        var sender = new com.jaiden.steorra.api.command.CommandSender() {
            public UUID playerId() { return player.uniqueId(); }
            public void sendMessage(String text) {}
        };
        var targets = new com.jaiden.steorra.api.command.CommandTargets(sender, List.of(player));
        for (String name : List.of("pLaYeR", "@s", "@p", "@r", "@a")) assertSame(player, targets.single(name));
        assertThrows(IllegalArgumentException.class, () -> targets.select("unknown"));
    }

    @Test
    void clearCountsWithoutMutationAndLimitsAcrossSlots() {
        setInventory(BuildingInventory.empty().withSlot(0, stone).withSlot(1, stone));
        var counts = new ArrayList<Integer>();
        var original = player.inventory();
        session.clearByCommand(player, stone.materialIndex(), -1, 0, counts::add);
        transport.drain();
        assertSame(original, player.inventory());
        session.clearByCommand(player, stone.materialIndex(), 1, -1, counts::add);
        session.clearByCommand(player, stone.materialIndex(), 0, 15, counts::add);
        transport.drain();
        assertEquals(List.of(24, 0, 15), counts);
        assertEquals(Stack.EMPTY, player.inventory().held());
        assertEquals(stone.withCount(9), player.activeInventory().slots().get(1));
    }

    @Test
    void clearIncludesArmorCursorAndGrid() {
        var empty = SurvivalSlots.EMPTY;
        var helmet = new Stack(ItemRegistry.materialIndex("minecraft:diamond_helmet"), 1);
        var equipment = new SurvivalSlots(List.of(helmet, Stack.EMPTY, Stack.EMPTY, Stack.EMPTY),
                List.of(stone, Stack.EMPTY, Stack.EMPTY, Stack.EMPTY), empty.tableGrid());
        assertTrue(player.commitInventory(player.inventory(), player.gameMode(),
                new BuildingInventory(BuildingInventory.empty().slots(), stone), equipment));
        var counts = new ArrayList<Integer>();
        session.clearByCommand(player, -1, -1, -1, counts::add);
        transport.drain();
        assertEquals(List.of(25), counts);
        assertEquals(BuildingInventory.empty(), player.activeInventory());
        assertEquals(empty, player.survivalSlots());
    }

    @Test
    void teleportPreparesDistantChunkAndKeepsExactRotation() {
        var results = new ArrayList<Boolean>();
        var target = new PlayerLocation(world, -135.25F, 82.62F, 103.5F, 90, 45);
        session.teleportByCommand(player, target, true, results::add);
        transport.drain();
        assertEquals(List.of(true), results);
        assertEquals(target.x(), player.x());
        assertEquals(target.y(), player.y());
        assertEquals(target.z(), player.z());
        assertEquals(90F, player.yaw());
        assertEquals(45F, player.pitch());
        assertTrue(session.movement.awaitingTeleport);
        assertFalse(session.travel.busy());
    }

    @Test
    void crossDimensionSendsServerAckAndPreservesFractions() {
        var settings = new WorldSettings(UUID.randomUUID(), "nether", 1L, 1, 0, 128, 1, new BlockPosition(0, 64, 0));
        try (var other = new World(settings, DATA.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            var results = new ArrayList<Boolean>();
            var target = new PlayerLocation(other, 7.75F, 65.62F, -9.25F, 30, 5);
            session.teleportByCommand(player, target, false, results::add);
            transport.drain();
            var zero = new BedrockBinary.BlockPosition(0, 0, 0);
            var ack = new com.jaiden.steorra.core.network.bedrock.packet.PlayerActionPacket(
                    player.entityRuntimeId(), 14, zero, zero, 0);
            assertTrue(transport.sent.stream().anyMatch(bytes -> java.util.Arrays.equals(bytes, BedrockBatch.encode(ack, true))));
            session.handleBatch(BedrockBatch.encode(ack, true));
            transport.drain();
            assertEquals(List.of(true), results);
            assertSame(other, player.world());
            assertEquals(target.x(), player.x());
            assertEquals(target.z(), player.z());
            session.close();
        }
    }

    @Test
    void teleportRejectsBlockedAndInvalidDestinations() {
        var results = new ArrayList<Boolean>();
        session.teleportByCommand(player, new PlayerLocation(world, 8.5F, 64.62F, 9.5F, 0, 0), true, results::add);
        transport.drain();
        session.teleportByCommand(player, new PlayerLocation(world, 0, 5000, 0, 0, 0), false, results::add);
        transport.drain();
        assertEquals(List.of(false, false), results);
        assertEquals(8.5F, player.z());
        assertFalse(session.travel.busy());
    }
}
