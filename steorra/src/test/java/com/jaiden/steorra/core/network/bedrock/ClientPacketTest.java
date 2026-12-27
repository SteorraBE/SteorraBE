package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.packet.*;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.*;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClientPacketTest {
    private static final BedrockVanillaBlockData.LoadedBlockData DATA = BedrockVanillaBlockData.load();
    private final World world = new World(WorldSettings.overworld("packets", 1L, 1, new BlockPosition(8, 64, 8)),
            DATA.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
    private final BedrockSessionTest.Transport transport = new BedrockSessionTest.Transport();
    private final BedrockSession session = join(transport, 1);

    private BedrockSession join(BedrockSessionTest.Transport connection, long id) {
        var s = new BedrockSession(connection);
        s.handleBatch(BedrockSessionTest.settings(BedrockProtocol.PROTOCOL_VERSION));
        s.attachWorld(world);
        s.blockRuntimeIds = DATA.runtimeIds();
        s.player = new SteorraPlayer(UUID.randomUUID(), "Player" + id, "123", connection.remoteAddress(), id, id, world);
        s.player.setGameMode(0);
        s.player.setActiveInventory(BuildingInventory.empty());
        s.player.markInitialized();
        s.player.updateInput(8.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 8.5F, 0, 0, 0, true, 1);
        s.enterPlay();
        s.movement.updatePlayerActorData(false, true);
        var view = s.chunks.chunkView;
        view.update(0, 0, 1, 0, 1);
        view.markSent(view.next());
        connection.sent.clear();
        return s;
    }

    @AfterEach
    void close() {
        session.close();
        world.close();
    }

    private void receive(int id, int... payload) {
        var buf = Unpooled.buffer();
        try {
            buf.writeByte(0xff);
            BedrockBinary.writeUnsignedVarInt(buf, payload.length + (id < 128 ? 1 : 2));
            BedrockBinary.writeUnsignedVarInt(buf, id);
            for (int b : payload) buf.writeByte(b);
            session.handleBatch(ByteBufUtil.getBytes(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    void survivalPicksOnlyOwnedStacks() {
        world.setBlockState(8, 63, 8, DATA.blockStates().type("minecraft:stone").defaultState());
        receive(0x22, 16, 126, 16, 0, 9);
        assertEquals(0, session.player.heldItem().count());
        var stack = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 12);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(17, stack));
        receive(0x22, 16, 126, 16, 0, 9);
        assertEquals(stack, session.player.heldItem());
        assertEquals(0, session.player.activeInventory().slots().get(17).count());
    }

    @Test
    void creativePickChecksReachAndData() {
        session.player.setGameMode(1);
        for (int x : new int[]{0, 8}) world.setBlockState(x, 63, 8, DATA.blockStates().type("minecraft:stone").defaultState());
        receive(0x22, 0, 126, 16, 0, 9);
        receive(0x22, 16, 126, 16, 1, 9);
        assertEquals(0, session.player.heldItem().count());
        receive(0x22, 16, 126, 16, 0, 9);
        assertEquals(1, session.player.heldItem().count());
    }

    @Test
    void flightFollowsGameModeAndStopAction() {
        receive(0xb8, 18, 1, 1, 0, 0, 0, 0);
        assertFalse(session.client.flying());
        session.player.setGameMode(1);
        receive(0xb8, 18, 1, 1, 0, 0, 0, 0);
        assertTrue(session.client.flying());
        receive(0x24, 1, 70, 0, 0, 0, 0, 0, 0, 0);
        assertFalse(session.client.flying());
    }

    @Test
    void noLatencyReplyLoop() {
        receive(0x73, 42, 0, 0, 0, 0, 0, 0, 0, 0);
        assertTrue(transport.sent.isEmpty());
        receive(0x73, 42, 0, 0, 0, 0, 0, 0, 0, 1);
        assertEquals(1, transport.sent.size());
        assertArrayEquals(BedrockBatch.encode(new NetworkStackLatencyPacket(42, false), true), transport.sent.getFirst());
    }

    @Test
    void inventoryPreferencesAndMalformedValues() {
        receive(0x133, 2, 4, 0, 2, 4);
        assertEquals(new BedrockInventory.ScreenOptions(1, 2, false, 1, 2), session.inventory.options);
        assertThrows(IllegalArgumentException.class, () -> receive(0x133, 2, 4, 2, 2, 4));
        assertThrows(IllegalArgumentException.class, () -> receive(0x98, 1, 7));
        assertThrows(IllegalArgumentException.class, () -> receive(0xb8, 18, 1, 1, 0, 0, 128, 127));
        assertThrows(IllegalArgumentException.class, () -> receive(0x22, 16, 126, 16, 0, 9, 1));
    }

    @Test
    void rejectsInvalidOptionalFlags() {
        assertThrows(IllegalArgumentException.class, () -> receive(0x21, 4, 1, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> receive(0x2c, 1, 1, 0, 0, 0, 0, 2, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> receive(0x73, 0, 0, 0, 0, 0, 0, 0, 0, 2));
    }

    @Test
    void ignoresClientWritesToAuthoritativeState() {
        var health = session.player.health();
        receive(0x2a, 0);
        receive(0x13);
        assertEquals(health, session.player.health());
        assertTrue(transport.sent.isEmpty());
    }

    @Test
    void abilityLayerEnforcesGameMode() {
        for (int mode : new int[]{0, 1, 2, 6}) {
            for (boolean requested : new boolean[]{true, false}) {
                var bytes = BedrockPacketCodec.encode(new BedrockInventory.Abilities(1, mode, true, requested));
                try {
                    assertEquals(mode == 6 || (mode == 1 && requested), (bytes.getIntLE(17) & 512) != 0);
                } finally {
                    bytes.release();
                }
            }
        }
    }

    @Test
    void emotesUseServerIdentityAndTrackedViewers() {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var id = UUID.randomUUID();
        var equipped = new EmoteListPacket(1, List.of(id));
        session.handleBatch(BedrockBatch.encode(equipped, true));
        assertEquals(equipped, session.client.equipped);
        var other = new BedrockSessionTest.Transport();
        var viewer = join(other, 2);
        try {
            viewer.playerTracker = tracker;
            tracker.join(viewer, viewer.playerSnapshot());
            transport.drain();
            other.drain();
            assertTrue(other.sent.stream().anyMatch(b -> Arrays.equals(b, BedrockBatch.encode(equipped, true))));
            other.sent.clear();
            session.handleBatch(BedrockBatch.encode(new EmotePacket(2, id, 20, "fake", "fake", 255), true));
            other.drain();
            assertTrue(other.sent.isEmpty());
            session.handleBatch(BedrockBatch.encode(new EmotePacket(1, id, 20, "fake", "fake", 255), true));
            other.drain();
            assertArrayEquals(BedrockBatch.encode(new EmotePacket(1, id, 20, "123", "", 3), true), other.sent.getFirst());
        } finally {
            viewer.close();
        }
    }
}
