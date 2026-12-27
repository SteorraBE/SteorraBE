package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.plugin.PluginScreen;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockForms;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.RequestChunkRadiusPacket;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation.PreparedChunk;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class BedrockSessionTest {
    private final Transport transport = new Transport();
    private final BedrockSession session = new BedrockSession(transport);

    @Test
    void queuedTransfersHoldDestinationUntilRejectedOrDisconnected() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("queued", 1L, 1, new BlockPosition(0,64,0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            var result = new CompletableFuture<Boolean>();
            session.transferToWorld(null,world,result::complete);
            assertTrue(world.hasChunkUsers());
            transport.drain();
            assertFalse(result.join());
            assertFalse(world.hasChunkUsers());
            session.transferToWorld(null,world,ignored -> {});
            assertTrue(world.hasChunkUsers());
            session.close();
            assertFalse(world.hasChunkUsers());
            transport.drain();
            assertFalse(world.hasChunkUsers());
        }
    }

    @Test
    void negotiationEnablesLoginAndRejectsPrematureGameplay() {
        session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
        assertEquals(BedrockSession.State.AWAITING_LOGIN, session.state());
        assertEquals(1, transport.sent.size());
        for (int id : new int[]{BedrockProtocol.INVENTORY_TRANSACTION_PACKET, BedrockProtocol.PLAYER_AUTH_INPUT_PACKET}) {
            byte[] input = id < 128
                    ? new byte[]{(byte) BedrockProtocol.COMPRESSION_HEADER_NONE, 1, (byte) id}
                    : new byte[]{(byte) BedrockProtocol.COMPRESSION_HEADER_NONE, 2, (byte) id, 1};
            var error = assertThrows(IllegalArgumentException.class, () -> session.handleBatch(input));
            assertTrue(error.getMessage().contains("Gameplay input before login"));
        }
        assertNull(session.lastPlayerAuthInput());
        assertEquals(BedrockSession.State.AWAITING_LOGIN, session.state());
    }

    @Test
    void incompatibleProtocolSchedulesDisconnectWithoutStartingLogin() {
        session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION - 1));
        transport.drain();
        assertTrue(transport.isClosed());
        assertEquals(1, transport.sent.size());
        assertEquals(BedrockSession.State.AWAITING_NETWORK_SETTINGS, session.state());
    }

    @Test
    void pendingGameplayTasksCoalesceAndRespectTransportClosure() {
        for (int i = 0; i < 3; i++) {
            session.scheduleChunkStream();
            session.scheduleHazardTick();
            session.schedulePlayerViewRefresh();
            session.scheduleMobViewRefresh();
        }
        assertEquals(4, transport.tasks.size());
        transport.close("closed");
        session.close();
        transport.drain();
        assertTrue(transport.sent.isEmpty());
    }

    @Test
    void hotbarAndFormsFollowTheActivePlayerAndClosePendingScreens() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("session", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.attachWorld(world);
            session.blockRuntimeIds = data.runtimeIds();
            var player = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
            session.player = player;
            player.markInitialized();
            session.enterPlay();
            session.inventory.handleHotbarSelection(3, BedrockInventory.PLAYER_INVENTORY);
            assertEquals(3, player.selectedSlot());

            var form = new PluginScreen.Form("Choose", "Select an option", List.of("A", "B"));
            var selected = new CompletableFuture<OptionalInt>();
            session.show(player, form, selected);
            transport.drain();
            session.forms.handleResponse(new BedrockForms.Response(1, "1"));
            assertEquals(OptionalInt.of(1), selected.getNow(null));

            var pending = new CompletableFuture<OptionalInt>();
            session.show(player, form, pending);
            transport.drain();
            session.forms.handleResponse(new BedrockForms.Response(1, "0"));
            assertFalse(pending.isDone());
            session.close();
            assertEquals(OptionalInt.empty(), pending.getNow(null));
        }
    }

    @Test
    void joiningAlwaysNegotiatesRadiusAndSliderChangesOnlyRebuildWhenNeeded() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("radius", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.player = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
            session.attachWorld(world);
            var chunks = session.chunks;
            transport.sent.clear();
            chunks.applyChunkRadius(new RequestChunkRadiusPacket(72, 28), world, 4, true);
            assertEquals(2, transport.sent.size());
            assertEquals(81, pendingCount(chunks));
            session.enterPlay();
            transport.sent.clear();
            var first = chunks.chunkView.next();
            var pending = new CompletableFuture<PreparedChunk>();
            chunks.preparingChunks.put(first, pending);
            for (int distance = 4; distance <= 72; distance++) {
                chunks.applyChunkRadius(new RequestChunkRadiusPacket(distance, 28), world, 4, false);
            }
            assertTrue(transport.sent.isEmpty());
            assertSame(pending, chunks.preparingChunks.get(first));
            chunks.applyChunkRadius(new RequestChunkRadiusPacket(2, 28), world, 4, false);
            assertEquals(25, pendingCount(chunks));
            chunks.applyChunkRadius(new RequestChunkRadiusPacket(72, 28), world, 4, false);
            assertEquals(81, pendingCount(chunks));
            chunks.applyChunkRadius(new RequestChunkRadiusPacket(72, 3), world, 4, false);
            assertEquals(49, pendingCount(chunks));
            assertEquals(6, transport.sent.size());
            session.close();
        }
    }

    private static int pendingCount(SessionChunks chunks) {
        var pending = new ArrayList<>();
        chunks.chunkView.visitPending(100, pending::add);
        return pending.size();
    }

    static byte[] settings(int version) {
        var packet = Unpooled.buffer();
        try {
            BedrockBinary.writeUnsignedVarInt(packet, BedrockProtocol.REQUEST_NETWORK_SETTINGS_PACKET);
            packet.writeInt(version);
            byte[] batch = new byte[1 + packet.readableBytes()];
            batch[0] = (byte) packet.readableBytes();
            packet.readBytes(batch, 1, packet.readableBytes());
            return batch;
        } finally {
            packet.release();
        }
    }

    static final class Transport implements BedrockTransport {
        private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        final List<byte[]> sent = new ArrayList<>();
        private boolean closed;

        @Override public InetSocketAddress remoteAddress() { return new InetSocketAddress("127.0.0.1", 19132); }
        @Override public void execute(Runnable task) { tasks.add(task); }
        @Override public boolean isClosed() { return closed; }
        @Override public void close(String reason) { closed = true; }
        @Override public void sendBatch(byte[] batch) { sent.add(batch); }

        void drain() {
            while (!tasks.isEmpty()) tasks.remove().run();
        }
    }
}
