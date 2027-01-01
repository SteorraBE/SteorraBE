package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.extension.PluginScreen;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockForms;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacketCodec;
import com.jaiden.steorra.core.network.bedrock.packet.ClientMovementPredictionSyncPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActionPacket;
import com.jaiden.steorra.core.network.bedrock.packet.RequestChunkRadiusPacket;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation.PreparedChunk;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.gameplay.EquipmentWorkstation;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.network.bedrock.packet.StackPackets;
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
    void serverHostCreatesGameplaySessionsAndReportsAdmittedPlayers() {
        var host = new com.jaiden.steorra.core.network.GameplayHost(
                () -> com.jaiden.steorra.core.security.AccessRules.from(java.util.Map.of()), () -> 7);
        var policy = new com.jaiden.steorra.core.network.NetworkPolicy(java.util.Map.of(), host);
        var connection = policy.host().open(new Transport(), policy);
        try {
            org.junit.jupiter.api.Assertions.assertInstanceOf(BedrockSession.class, connection);
            org.junit.jupiter.api.Assertions.assertEquals(7, policy.host().online(12));
        } finally {
            connection.close();
        }
    }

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
    void closedWorldRejectsTransfersWithoutKeepingATicket() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("closed", 1L, 1, new BlockPosition(0,64,0));
        var result = new CompletableFuture<Boolean>();
        World destination;
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            destination = world;
        }
        session.transferToWorld(null, destination, result::complete);
        assertEquals(Boolean.FALSE, result.getNow(null));
        assertFalse(destination.hasChunkUsers());
        session.close();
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
    void inventoryBootstrapPrecedesWorldAttachmentOnJoin() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("bootstrap", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.blockRuntimeIds = data.runtimeIds();
            session.player = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
            assertNull(session.currentWorld);
            transport.sent.clear();
            session.sendInventoryBootstrap();
            assertTrue(session.inventory.catalogue().isEmpty());
            assertFalse(sentPacketIds().contains(BedrockProtocol.CREATIVE_CONTENT_PACKET));
            assertFalse(sentPacketIds().contains(BedrockProtocol.CRAFTING_DATA_PACKET));
            assertFalse(transport.sent.isEmpty());
            assertFalse(transport.isClosed());
            assertNull(session.currentWorld);
            session.chunks.applyChunkRadius(new RequestChunkRadiusPacket(8, 8), world, 4, true);
            assertSame(world, session.currentWorld);
            assertEquals(81, pendingCount(session.chunks));
            session.player.setGameMode(1);
            session.enterPlay();
            transport.sent.clear();
            byte[] initialized = {(byte) BedrockProtocol.COMPRESSION_HEADER_NONE, 2,
                    BedrockProtocol.SET_LOCAL_PLAYER_AS_INITIALIZED_PACKET, 1};
            session.handleBatch(initialized);
            assertTrue(session.player.initialized());
            assertFalse(session.inventory.catalogue().isEmpty());
            assertTrue(sentPacketIds().contains(BedrockProtocol.CREATIVE_CONTENT_PACKET));
            assertTrue(sentPacketIds().contains(BedrockProtocol.CRAFTING_DATA_PACKET));
            transport.sent.clear();
            session.handleBatch(initialized);
            assertTrue(transport.sent.isEmpty());
            session.close();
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

    @Test
    void predictionSyncDecodesVariableFlagsAndRejectsMalformedData() {
        var payload = Unpooled.buffer();
        try {
            for (int i = 0; i < 7; i++) payload.writeByte(0x80);
            payload.writeByte(1);
            for (int i = 1; i <= 12; i++) payload.writeFloatLE(i);
            payload.writeByte(3).writeBoolean(true);
            assertEquals(58, payload.readableBytes());
            var prediction = assertInstanceOf(ClientMovementPredictionSyncPacket.class,
                    BedrockPacketCodec.decode(0x142, payload.duplicate()));
            assertEquals(java.math.BigInteger.ONE.shiftLeft(49), prediction.actorFlags());
            assertEquals(-2, prediction.entityUniqueId());
            assertEquals(12F, prediction.airDrag());
            assertTrue(prediction.flying());
            var encoded = BedrockPacketCodec.encode(prediction);
            try {
                assertEquals(payload, encoded);
            } finally {
                encoded.release();
            }
            assertThrows(IllegalArgumentException.class, () -> BedrockPacketCodec.decode(0x142, payload.slice(0, 57)));
            payload.setByte(57, 2);
            assertThrows(IllegalArgumentException.class, () -> BedrockPacketCodec.decode(0x142, payload.duplicate()));
            payload.setByte(57, 0).setFloatLE(8, Float.NaN);
            assertThrows(IllegalArgumentException.class, () -> BedrockPacketCodec.decode(0x142, payload.duplicate()));
            payload.clear();
            for (int i = 0; i < 80; i++) payload.writeByte(128);
            assertThrows(IllegalArgumentException.class, () -> BedrockPacketCodec.decode(0x142, payload.duplicate()));
        } finally {
            payload.release();
        }
    }

    @Test
    void predictionSyncOnlyResendsServerStateForTheLocalPlayer() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("prediction", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.attachWorld(world);
            session.player = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 7, world);
            session.player.markInitialized();
            session.enterPlay();
            session.movement.syncPlayerMetadata(false, true);
            transport.sent.clear();
            session.handleBatch(prediction(7, 0.2F, true));
            session.handleBatch(prediction(1, 0.6F, false));
            assertTrue(transport.sent.isEmpty());
            session.handleBatch(prediction(1, 0.2F, true));
            session.handleBatch(prediction(1, 0.2F, true));
            assertEquals(List.of(BedrockProtocol.UPDATE_ABILITIES_PACKET, BedrockProtocol.SET_ACTOR_DATA_PACKET),
                    sentPacketIds());
            assertFalse(session.client.flying());
            assertFalse(transport.isClosed());
            session.close();
        }
    }

    private static byte[] prediction(long id, float width, boolean flying) {
        return BedrockBatch.encode(new ClientMovementPredictionSyncPacket(java.math.BigInteger.ONE.shiftLeft(132),
                1, width, 1.8F, 0.1F, 0, 0, 0, 20, 20, 0, 0, 0, id, flying), true);
    }

    @Test
    void nativeEquipmentWindowsConsumeInputsAndReturnTheRemainder() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("station", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.attachWorld(world);
            session.storage = new BuildingStorage(world, null);
            session.blockRuntimeIds = data.runtimeIds();
            var actor = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
            session.player = actor;
            actor.prepareJoinPosition();
            actor.markInitialized();
            session.enterPlay();
            var pos = new BlockPosition(1, 64, 0);
            world.setBlockState(1, 64, 0, world.blockStates().type(EquipmentWorkstation.TABLE).defaultState());
            var sword = new Stack(ItemRegistry.materialIndex("minecraft:diamond_sword"), 1);
            var lapis = new Stack(ItemRegistry.materialIndex("minecraft:lapis_lazuli"), 3);
            actor.setActiveInventory(BuildingInventory.empty().withSlot(0, sword).withSlot(1, lapis));
            transport.sent.clear();
            var inventory = session.inventory;
            inventory.openBlockInventory(pos, SessionInventory.ContainerKind.ENCHANTMENT);
            assertTrue(sentPacketIds().contains(BedrockProtocol.CONTAINER_OPEN_PACKET));
            assertFalse(sentPacketIds().contains(0x64));
            assertTrue(sentPacketIds().contains(BedrockProtocol.PLAYER_ENCHANT_OPTIONS_PACKET));
            transferToStation(0, 22, 14, -1);
            transferToStation(1, 23, 15, -2);
            assertEquals(sword, actor.survivalSlots().tableGrid().getFirst());
            assertEquals(lapis, actor.survivalSlots().tableGrid().get(1));
            int id = firstEnchantId();
            var position = new BedrockBinary.BlockPosition(1, 64, 0);
            var legacySeed = BedrockBatch.encode(new PlayerActionPacket(actor.entityRuntimeId(), 20, position, position, 0), true);
            var snapshot = actor.inventory();
            transport.sent.clear();
            session.handleBatch(legacySeed);
            session.handleBatch(legacySeed);
            assertFalse(transport.isClosed());
            assertSame(snapshot, actor.inventory());
            assertTrue(transport.sent.isEmpty());
            var select = new StackPackets.Action(10, 1, null, null, id);
            session.stacks.handle(List.of(new StackPackets.Request(-3, List.of(select))));
            assertEquals(sword, actor.survivalSlots().tableGrid().getFirst());
            actor.awardExperience(2500);
            int levels = actor.experience().level();
            var request = new StackPackets.Request(-4, List.of(select));
            session.stacks.handle(List.of(request));
            session.stacks.handle(List.of(request));
            assertEquals(levels - 1, actor.experience().level());
            var enchanted = actor.survivalSlots().tableGrid().getFirst();
            assertFalse(enchanted.metadata().enchantments().isEmpty());
            assertEquals(2, actor.survivalSlots().tableGrid().get(1).count());
            inventory.closeBlockInventory(false);
            assertTrue(actor.activeInventory().slots().contains(enchanted));
            assertTrue(actor.activeInventory().slots().contains(lapis.withCount(2)));
            world.setBlockState(1, 64, 0, world.blockStates().type(EquipmentWorkstation.ANVIL).defaultState());
            inventory.openBlockInventory(pos, SessionInventory.ContainerKind.ANVIL);
            transferToStation(actor.activeInventory().slots().indexOf(enchanted), 0, 1, -5);
            var rename = new StackPackets.Request(-6, List.of(
                    new StackPackets.Action(13, 1, null, null, 0),
                    new StackPackets.Action(0, 1, new StackPackets.Slot(60, 50, 0),
                            new StackPackets.Slot(59, 0, 0))), "Star");
            session.handleBatch(BedrockBatch.encode(new StackPackets.Requests(List.of(rename)), true));
            assertEquals("Star", actor.activeInventory().cursor().metadata().name());
            assertEquals(enchanted.metadata().enchantments(), actor.activeInventory().cursor().metadata().enchantments());
            assertEquals(levels - 2, actor.experience().level());
            assertEquals(Stack.EMPTY, actor.survivalSlots().tableGrid().getFirst());
            inventory.closeBlockInventory(false);
            assertEquals(2, actor.inventory().survivalContents().size());
            session.close();
        }
    }

    @Test
    void creativeEnchantingRequiresLapisInTheTableForEachTier() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("lapis", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.attachWorld(world);
            session.storage = new BuildingStorage(world, null);
            session.blockRuntimeIds = data.runtimeIds();
            var actor = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
            session.player = actor;
            actor.prepareJoinPosition();
            actor.setGameMode(1);
            actor.markInitialized();
            session.enterPlay();
            var pos = new BlockPosition(1, 64, 0);
            world.setBlockState(1, 64, 0, world.blockStates().type(EquipmentWorkstation.TABLE).defaultState());
            var sword = new Stack(ItemRegistry.materialIndex("minecraft:diamond_sword"), 1);
            var lapis = new Stack(ItemRegistry.materialIndex("minecraft:lapis_lazuli"), 3);
            int request = -1;
            for (int cost = 1; cost <= 3; cost++) {
                actor.setActiveInventory(BuildingInventory.empty().withSlot(0, sword)
                        .withSlot(1, lapis.withCount(cost - 1)).withSlot(2, lapis.withCount(1)));
                session.inventory.openBlockInventory(pos, SessionInventory.ContainerKind.ENCHANTMENT);
                transferToStation(0, 22, 14, request--);
                if (cost > 1) transferToStation(1, 23, 15, request--);
                var select = new StackPackets.Action(10, 1, null, null, firstEnchantId() + cost - 1);
                var before = actor.inventory();
                session.stacks.handle(List.of(new StackPackets.Request(request--, List.of(select))));
                assertSame(before, actor.inventory());
                transferToStation(2, 23, 15, request--);
                session.stacks.handle(List.of(new StackPackets.Request(request--, List.of(select))));
                assertFalse(actor.survivalSlots().tableGrid().getFirst().metadata().enchantments().isEmpty());
                assertEquals(Stack.EMPTY, actor.survivalSlots().tableGrid().get(1));
                assertEquals(0, actor.experience().level());
                session.inventory.closeBlockInventory(false);
            }
            session.close();
        }
    }

    @Test
    void anvilUsesOnlyItsMaterialAndPreservesEnchants() {
        int sword = ItemRegistry.materialIndex("minecraft:diamond_sword");
        var damaged = new Stack(sword, 1, 10);
        var diamonds = new Stack(ItemRegistry.materialIndex("minecraft:diamond"), 3);
        var fixed = EquipmentWorkstation.anvil(damaged, diamonds, "Star");
        assertEquals(0, fixed.output().damage());
        assertEquals("Star", fixed.output().metadata().name());
        assertEquals(2, fixed.levels());
        assertEquals(diamonds.withCount(2), fixed.remainder());
        assertNull(EquipmentWorkstation.anvil(damaged, new Stack(ItemRegistry.materialIndex("minecraft:dirt"), 1), null));
        assertNull(EquipmentWorkstation.anvil(damaged, Stack.EMPTY, "x".repeat(51)));
        var choice = EquipmentWorkstation.enchantments(damaged, 15, 42).getLast();
        assertEquals(30, choice.required());
        var book = new Stack(ItemRegistry.materialIndex(EquipmentWorkstation.BOOK), 1)
                .withMetadata(choice.result().metadata());
        var applied = EquipmentWorkstation.anvil(damaged, book, null);
        assertEquals(choice.result(), applied.output());
        assertEquals(Stack.EMPTY, applied.remainder());
        assertEquals(2, applied.levels());
    }

    @Test
    void legacyAnvilUsesTheDisplayNameButRejectsForgedOutput() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("legacy", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {})) {
            session.handleBatch(settings(BedrockProtocol.PROTOCOL_VERSION));
            session.attachWorld(world);
            session.storage = new BuildingStorage(world, null);
            session.blockRuntimeIds = data.runtimeIds();
            var actor = new SteorraPlayer(UUID.randomUUID(), "Player", "", transport.remoteAddress(), 1, 1, world);
            session.player = actor;
            actor.prepareJoinPosition();
            actor.markInitialized();
            session.enterPlay();
            var pos = new BlockPosition(1, 64, 0);
            world.setBlockState(1, 64, 0, world.blockStates().type(EquipmentWorkstation.ANVIL).defaultState());
            var sword = new Stack(ItemRegistry.materialIndex("minecraft:diamond_sword"), 1);
            actor.setActiveInventory(BuildingInventory.empty().withSlot(0, sword));
            actor.awardExperience(2500);
            int levels = actor.experience().level();
            var inventory = session.inventory;
            inventory.openBlockInventory(pos, SessionInventory.ContainerKind.ANVIL);
            var item = BedrockBuilding.stack(world, sword, data.runtimeIds());
            var empty = BedrockInventory.ItemStack.EMPTY;
            assertTrue(inventory.handleInventoryChanges(new BedrockInventory.Transaction(null, true, List.of(
                    new BedrockInventory.Action(0, 0, 0, item, empty),
                    new BedrockInventory.Action(0, 124, 1, empty, item)))));
            var remove = new BedrockInventory.Action(0, 124, 1, item, empty);
            var display = new BedrockInventory.Preview("Star", -1, 0);
            var fake = BedrockBuilding.stack(world, new Stack(ItemRegistry.materialIndex("minecraft:diamond"), 1),
                    data.runtimeIds());
            assertFalse(inventory.handleInventoryChanges(new BedrockInventory.Transaction(null, true, List.of(
                    remove, new BedrockInventory.Action(0, 124, 0, empty, fake, display)))));
            assertEquals(levels, actor.experience().level());
            assertTrue(inventory.handleInventoryChanges(new BedrockInventory.Transaction(null, true, List.of(
                    remove, new BedrockInventory.Action(0, 124, 0, empty, item, display)))));
            assertEquals("Star", actor.activeInventory().cursor().metadata().name());
            assertEquals(levels - 1, actor.experience().level());
            inventory.closeBlockInventory(false);
            assertEquals(1, actor.inventory().survivalContents().size());
            session.close();
        }
    }

    private void transferToStation(int source, int container, int slot, int request) {
        int count = session.player.activeInventory().slots().get(source).count();
        session.stacks.handle(List.of(new StackPackets.Request(request, List.of(new StackPackets.Action(
                1, count, new StackPackets.Slot(12, source, 0), new StackPackets.Slot(container, slot, 0))))));
    }

    private int firstEnchantId() {
        for (var batch : transport.sent.reversed()) {
            byte[] body = java.util.Arrays.copyOfRange(batch, 1, batch.length);
            var buffer = Unpooled.wrappedBuffer(batch[0] == BedrockProtocol.COMPRESSION_HEADER_ZLIB
                    ? BedrockCompression.decompressZlib(body) : body);
            try {
                BedrockBinary.readUnsignedVarInt(buffer);
                if (BedrockBinary.readUnsignedVarInt(buffer) != 0x92) continue;
                assertEquals(3, BedrockBinary.readUnsignedVarInt(buffer));
                buffer.skipBytes(5);
                int entries = BedrockBinary.readUnsignedVarInt(buffer);
                assertTrue(entries >= 1 && entries <= 3);
                buffer.skipBytes(2 * entries + 2);
                BedrockBinary.readString(buffer, 64);
                return BedrockBinary.readUnsignedVarInt(buffer);
            } finally {
                buffer.release();
            }
        }
        return fail("Missing enchant options");
    }

    private List<Integer> sentPacketIds() {
        return transport.sent.stream().map(batch -> {
            byte[] body = java.util.Arrays.copyOfRange(batch, 1, batch.length);
            var buffer = Unpooled.wrappedBuffer(batch[0] == BedrockProtocol.COMPRESSION_HEADER_ZLIB
                    ? BedrockCompression.decompressZlib(body) : body);
            try {
                assertEquals(BedrockBinary.readUnsignedVarInt(buffer), buffer.readableBytes());
                return BedrockBinary.readUnsignedVarInt(buffer);
            } finally {
                buffer.release();
            }
        }).toList();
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

    @Test
    void pendingLimitIsIndependentOfAuthenticationWorkers() {
        var policy = new com.jaiden.steorra.core.network.NetworkPolicy(java.util.Map.of());
        var first = new BedrockSession(new Transport(), policy);
        assertTrue(policy.attach(first));
        for (int i = 1; i < 128; i++) assertTrue(policy.attach(new BedrockSession(new Transport(), policy)));
        var next = new BedrockSession(new Transport(), policy);
        assertFalse(policy.attach(next));
        assertTrue(policy.beginAuthentication());
        policy.endAuthentication();
        policy.loginComplete(first);
        assertTrue(policy.attach(next));
        next.close();
        assertTrue(policy.attach(new BedrockSession(new Transport(), policy)));
    }

    static final class Transport implements BedrockTransport {
        private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        final List<byte[]> sent = new ArrayList<>();
        int streamBudget = Integer.MAX_VALUE;
        boolean timers;
        final ArrayDeque<Runnable> scheduled = new ArrayDeque<>();
        long delayNanos;

        @Override public boolean scheduleNanos(Runnable task, long delay) {
            if (!timers) return false;
            delayNanos = delay;
            scheduled.add(task);
            return true;
        }

        @Override public int chunkStreamByteBudget() { return streamBudget; }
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
