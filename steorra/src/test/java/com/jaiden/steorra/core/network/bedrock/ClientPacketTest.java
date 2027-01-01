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

    @Test
    void survivalInventoryGetsRecipeCatalogueBeforeOpening() {
        session.inventory.sendCatalogues();
        var catalogue = session.inventory.catalogue();
        assertFalse(catalogue.isEmpty());
        assertArrayEquals(BedrockBatch.encode(com.jaiden.steorra.core.network.bedrock.packet.CreativeGroup.content(catalogue), true),
                transport.sent.getFirst());
        transport.sent.clear();
        session.inventory.handleInteract(new InteractPacket(InteractPacket.ACTION_OPEN_INVENTORY, 1, null));
        assertTrue(session.inventory.playerInventoryOpen);
        assertEquals(2, session.inventory.craftingGridWidth());
        assertEquals(0, session.player.gameMode());
    }

    @Test
    void craftingSlotsUseCraftingInputInsteadOfCursor() {
        for (int slot = 28; slot <= 40; slot++) {
            var input = BedrockPacketCodec.encode(new BedrockInventory.UiItem(slot, BedrockInventory.ItemStack.EMPTY));
            try {
                assertEquals(124, BedrockBinary.readUnsignedVarInt(input));
                assertEquals(slot, BedrockBinary.readUnsignedVarInt(input));
                assertTrue(input.readBoolean());
                assertEquals(13, input.readUnsignedByte());
            } finally {
                input.release();
            }
        }
    }

    @Test
    void commandSwitchRefreshesLocalModeVitalsAndSharedInventory() {
        var player = session.player;
        var stack = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 12);
        var contents = BuildingInventory.empty().withSlot(4, stack);
        player.setActiveInventory(contents);
        player.selectHotbarSlot(4);
        player.damage(5);
        int health = player.health();
        assertTrue(health < SteorraPlayer.MAX_HEALTH);
        var survivalOptions = new BedrockInventory.ScreenOptions(6, 3, false, 1, 2);
        session.inventory.options = survivalOptions;
        session.inventory.sendCatalogues();
        for (int mode : new int[]{1, 0, 1, 0}) {
            session.inventory.handleInteract(new InteractPacket(InteractPacket.ACTION_OPEN_INVENTORY, 1, null));
            assertTrue(session.inventory.playerInventoryOpen);
            transport.sent.clear();
            session.changeGameMode(mode, result -> assertTrue(result));
            transport.drain();
            assertFalse(session.inventory.playerInventoryOpen);
            assertEquals(mode, player.gameMode());
            assertEquals(health, player.health());
            assertEquals(contents, player.activeInventory());
            assertEquals(4, player.selectedSlot());
            int local = packetIndex(new SetPlayerGameTypePacket(mode));
            assertTrue(local < packetIndex(new UpdatePlayerGameTypePacket(mode, player.entityUniqueId(), player.inputTick())));
            assertTrue(local < packetIndex(new BedrockInventory.Abilities(player.entityUniqueId(), mode, false, false)));
            assertTrue(local < packetIndex(new PlayerAttributesPacket(player.entityRuntimeId(), player.inputTick(),
                    health, player.hunger(), true)));
            var items = contents.slots().stream().map(s -> BedrockBuilding.stack(world, s, DATA.runtimeIds())).toList();
            assertTrue(local < packetIndex(new BedrockInventory.Content(items)));
            assertTrue(local < packetIndex(new BedrockInventory.Selection(4, BedrockInventory.PLAYER_INVENTORY, true)));
            assertTrue(local < packetIndex(mode == 1 ? new BedrockInventory.ScreenOptions() : survivalOptions));
        }
    }

    private int packetIndex(BedrockPacket expected) {
        var bytes = BedrockBatch.encode(expected, true);
        for (int i = 0; i < transport.sent.size(); i++)
            if (Arrays.equals(bytes, transport.sent.get(i))) return i;
        throw new AssertionError("Missing " + expected.getClass().getSimpleName());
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
    void gameplayProbeUsesNormalPacketPathAndDoesNotEchoReplies() {
        session.checkConnection();
        assertEquals(1, transport.sent.size());
        var data = Unpooled.wrappedBuffer(transport.sent.getFirst());
        try {
            assertEquals(BedrockProtocol.COMPRESSION_HEADER_NONE, data.readUnsignedByte());
            BedrockBinary.readUnsignedVarInt(data);
            var ping = assertInstanceOf(NetworkStackLatencyPacket.class,
                    BedrockPacketCodec.decode(BedrockBinary.readUnsignedVarInt(data), data));
            assertTrue(ping.fromServer());
            session.handleBatch(BedrockBatch.encode(new NetworkStackLatencyPacket(ping.timestamp(), false), true));
            assertFalse(session.clientLatencySummary().contains("Echo peak n/a"));
            assertEquals(1, transport.sent.size());
        } finally {
            data.release();
        }
    }

    @Test
    void actorEventWireFormatPreservesDataAndOptionalPosition() {
        for (var event : List.of(new ActorEventPacket(1, ActorEventPacket.Type.HURT),
                new ActorEventPacket(300, 57, -123456, new LevelSoundEventPacket.Position(1, 2, -3)),
                new ActorEventPacket(3, 255, 17, null))) {
            var buf = BedrockPacketCodec.encode(event);
            try {
                if (event.type() == ActorEventPacket.Type.HURT) assertEquals("01020000", ByteBufUtil.hexDump(buf));
                assertEquals(event, BedrockPacketCodec.decode(0x1b, buf));
            } finally {
                buf.release();
            }
        }
        for (String invalid : List.of("01020002", "0102000000")) {
            var buf = Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(invalid));
            try {
                assertThrows(IllegalArgumentException.class, () -> BedrockPacketCodec.decode(0x1b, buf));
            } finally {
                buf.release();
            }
        }
    }

    @Test
    void actorEventsRelayOnlyValidatedConsumptionWithoutChangingInventoryOrHealth() {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var other = new BedrockSessionTest.Transport();
        var viewer = join(other, 2);
        try {
            viewer.playerTracker = tracker;
            tracker.join(viewer, viewer.playerSnapshot());
            var apple = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:golden_apple"), 2);
            session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, apple));
            var item = BedrockBuilding.stack(session.player, 0, DATA.runtimeIds());
            var use = new BedrockInventory.ItemUse(1, new BedrockBinary.BlockPosition(0, 0, 0), 0, 0, 0, item);
            session.survival.handleFoodUse(use, System.nanoTime());
            assertTrue(session.survival.isEating());
            transport.drain();
            other.drain();
            transport.sent.clear();
            other.sent.clear();
            int data = item.itemId() << 16;
            receive(0x1b, 1, 3, 0, 0);
            receive(0x1b, 1, 255, 0, 0);
            for (var invalid : List.of(new ActorEventPacket(2, 57, data, null),
                    new ActorEventPacket(1, 57, data + 1, null),
                    new ActorEventPacket(1, 57, data, new LevelSoundEventPacket.Position(1, 2, 3)))) {
                session.handleBatch(BedrockBatch.encode(invalid, true));
            }
            other.drain();
            assertTrue(transport.sent.isEmpty());
            assertTrue(other.sent.isEmpty());
            byte[] valid = BedrockBatch.encode(new ActorEventPacket(1, 57, data, null), true);
            session.handleBatch(valid);
            other.drain();
            assertEquals(1, transport.sent.size());
            assertArrayEquals(valid, transport.sent.getFirst());
            assertEquals(1, other.sent.size());
            assertArrayEquals(valid, other.sent.getFirst());
            assertEquals(apple, session.player.heldItem());
            assertEquals(SteorraPlayer.MAX_HEALTH, session.player.health());
        } finally {
            viewer.close();
        }
    }

    @Test
    void pickActorOnlyCreatesEggInCreativeAndUsesVisibleTarget() {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        for (int x = 7; x <= 11; x++) for (int z = 7; z <= 10; z++)
            world.setBlockState(x, 63, z, DATA.blockStates().type("minecraft:stone").defaultState());
        assertTrue(tracker.summonCow(world, 10.5F, 64, 8.5F));
        session.tracking.refreshMobView();
        long id = tracker.mobs().getFirst().runtimeId();
        int[] request = new int[10];
        for (int i = 0; i < 8; i++) request[i] = (int) (id >>> (i * 8)) & 255;
        receive(0x23, request);
        assertEquals(0, session.player.heldItem().count());
        session.player.setGameMode(1);
        receive(0x23, request);
        assertEquals(ItemRegistry.materialIndex("minecraft:cow_spawn_egg"), session.player.heldItem().materialIndex());
        var held = BedrockBuilding.stack(session.player, 0, DATA.runtimeIds());
        session.building.handleItemUse(new BedrockInventory.ItemUse(0, new BedrockBinary.BlockPosition(9, 63, 9),
                1, 0, 0, held), 0);
        assertEquals(2, tracker.mobs().size());
    }

    @Test
    void settingsRequestsRespectServerAuthority() {
        receive(0x69, 2);
        assertArrayEquals(BedrockBatch.encode(new ClientRequests.DefaultMode(0), true), transport.sent.getLast());
        receive(0x3c, 3);
        assertArrayEquals(BedrockBatch.encode(new SetDifficultyPacket(1), true), transport.sent.getLast());
        receive(0x40, 2, 0);
        assertArrayEquals(BedrockBatch.encode(new SetCommandsEnabledPacket(true), true), transport.sent.getLast());
        receive(0xb9, 1, 0, 0, 0, 0, 0, 0, 0, 4, 255, 255);
        assertArrayEquals(BedrockBatch.encode(new BedrockInventory.Abilities(1, 0, false, false), true), transport.sent.getLast());
        receive(0x97, 2, 2, 1);
        assertEquals(0, session.player.gameMode());
        assertFalse(session.client.flying());
    }

    @Test
    void silentSettingsCommandsStillCheckPermissionsAndPlugins() throws ReflectiveOperationException {
        var commands = new com.jaiden.steorra.api.command.CommandManager();
        var calls = new java.util.ArrayList<String>();
        for (String name : List.of("allowed", "restricted", "cancelled")) {
            commands.register(new com.jaiden.steorra.api.command.CommandNode(name, name,
                    name.equals("restricted") ? "test.admin" : "") {
                @Override public void execute(com.jaiden.steorra.api.command.CommandContext context) {
                    calls.add(name);
                    context.getSender().sendMessage("ok");
                }
            });
        }
        var bus = new com.jaiden.steorra.api.event.EventBus();
        var field = BedrockSession.class.getDeclaredField("eventBus");
        field.setAccessible(true);
        field.set(session, bus);
        bus.register(com.jaiden.steorra.api.event.PlayerCommandEvent.class, event -> {
            if (event.command().equals("/cancelled")) event.setCancelled(true);
        });
        session.executePlayerCommand(commands, "/restricted", true);
        session.executePlayerCommand(commands, "/cancelled", true);
        session.executePlayerCommand(commands, "/allowed", true);
        transport.drain();
        assertEquals(List.of("allowed"), calls);
        assertTrue(transport.sent.isEmpty());
        session.executePlayerCommand(commands, "/allowed", false);
        transport.drain();
        assertEquals(1, transport.sent.size());
    }

    @Test
    void settingsCommandAndPreferencePacketsRejectTrailingData() {
        var request = new ClientRequests.SettingsCommand("/gamemode survival @s", true);
        var data = BedrockPacketCodec.encode(request);
        try {
            assertEquals(request, BedrockPacketCodec.decode(0x8c, data.duplicate()));
            data.writeByte(0);
            assertThrows(IllegalArgumentException.class, () -> BedrockPacketCodec.decode(0x8c, data));
        } finally {
            data.release();
        }
        receive(0x8c, 4, 47, 116, 112, 115, 1);
        receive(0x143, 1, 2, 1, 1);
        receive(0x143, 0, 1, 0);
        assertEquals(new ClientRequests.Options(2, false), session.requests.preferences());
        receive(0x143, 1, 3, 0);
        assertEquals(new ClientRequests.Options(3, false), session.requests.preferences());
        assertFalse(transport.isClosed());
    }

    @Test
    void nativeSignWritesRequireMatchingOpenEditor() {
        session.storage = new com.jaiden.steorra.core.gameplay.BuildingStorage(world, null);
        var pos = new BlockPosition(9, 64, 8);
        world.setBlockState(9, 64, 8, DATA.blockStates().type("minecraft:standing_sign").defaultState());
        var write = BedrockBatch.encode(new BedrockInventory.SignData(SessionInventory.networkPosition(pos), "hello"), true);
        session.handleBatch(write);
        assertEquals("", session.storage.sign(pos).text());
        receive(0x12f, 18, 128, 1, 16, 1);
        session.handleBatch(write);
        assertEquals("hello", session.storage.sign(pos).text());
        session.handleBatch(BedrockBatch.encode(new BedrockInventory.SignData(SessionInventory.networkPosition(pos), "again"), true));
        assertEquals("hello", session.storage.sign(pos).text());
    }

    @Test
    void trackingFilterAndMusicReplyWithMatchingRequestIds() {
        receive(0x9a, 0, 14);
        assertArrayEquals(BedrockBatch.encode(new ClientRequests.MissingTracking(7), true), transport.sent.getLast());
        receive(0xa3, 2, 104, 105, 0);
        assertArrayEquals(BedrockBatch.encode(new ClientRequests.Filter("hi", true), true), transport.sent.getLast());
        receive(0xa3, 2, 104, 105, 1);
        assertEquals(2, transport.sent.size());
        receive(0x16a, 42, 0, 0, 0, 0);
        assertArrayEquals(BedrockBatch.encode(new ClientRequests.MissingMusic(42), true), transport.sent.getLast());
    }

    @Test
    void clientDiagnosticsReportFpsAndUnknownIdsRemainUnknown() {
        var payload = new int[41];
        payload[2] = 0x70;
        payload[3] = 0x42;
        receive(0x13b, payload);
        assertTrue(session.clientLatencySummary().contains("Client FPS 60"));
        assertNull(BedrockPacketCodec.decode(0x3ff, Unpooled.EMPTY_BUFFER));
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
    void armorVisibilityChangesMetadataOnly() {
        var before = session.player.inventory();
        session.hazards.air = 83;
        for (int hidden : new int[]{1, 0}) {
            transport.sent.clear();
            receive(0x16c, hidden);
            receive(0x16c, hidden);
            assertEquals(1, transport.sent.size());
            assertEquals(83, session.hazards.air);
            assertEquals(hidden == 1, session.playerSnapshot().metadata().hideArmor());
            assertEquals(before, session.player.inventory());
            var bytes = BedrockPacketCodec.encode(session.movement.lastActorData);
            try {
                assertEquals(1, BedrockBinary.readUnsignedVarLong(bytes));
                assertEquals(6, BedrockBinary.readUnsignedVarInt(bytes));
                bytes.skipBytes(3);
                BedrockBinary.readVarLong(bytes);
                assertEquals(139, BedrockBinary.readUnsignedVarInt(bytes));
                assertEquals(7, BedrockBinary.readUnsignedVarInt(bytes));
                assertEquals(7, bytes.readUnsignedByte());
                assertEquals(hidden * 16, BedrockBinary.readVarLong(bytes));
            } finally {
                bytes.release();
            }
        }
        assertThrows(IllegalArgumentException.class, () -> receive(0x16c, 2));
        assertThrows(IllegalArgumentException.class, () -> receive(0x16c, 1, 0));
    }

    @Test
    void furnacePreferencesAreScopedAndReplayedOnOpen() {
        receive(0x15f, 1, 8, 1, 4);
        receive(0x15f, 2, 0, 0, 0);
        var options = new BedrockInventory.FurnaceOptions(1, 4, true, 2);
        assertEquals(options, session.inventory.furnaceOptions);
        assertThrows(IllegalArgumentException.class, () -> receive(0x15f, 1, 12, 1, 4));
        assertThrows(IllegalArgumentException.class, () -> receive(0x15f, 1, 8, 1, 6));
        assertThrows(IllegalArgumentException.class, () -> receive(0x15f, 1, 8, 1));
        world.setBlockState(8, 63, 8, DATA.blockStates().type("minecraft:furnace").defaultState());
        session.storage = new com.jaiden.steorra.core.gameplay.BuildingStorage(world, null);
        session.inventory.openBlockInventory(new BlockPosition(8, 63, 8), SessionInventory.ContainerKind.FURNACE);
        assertTrue(transport.sent.stream().anyMatch(b -> Arrays.equals(b, BedrockBatch.encode(options, true))));
    }

    @Test
    void onlySuccessfulPearlsConsumeItemsAndStartCooldown() {
        session.playerTracker = new BedrockPlayerTracker();
        var pearls = new BuildingInventory.Stack(ItemRegistry.materialIndex(ItemRegistry.ENDER_PEARL_ID), 3);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, pearls).withSlot(1, pearls));
        var use = new BedrockInventory.ItemUse(1, new BedrockBinary.BlockPosition(0, 0, 0), 0, 0, 0,
                BedrockBuilding.stack(world, pearls, DATA.runtimeIds()));
        var cooldown = new BedrockInventory.ItemCooldown("ender_pearl", 20);
        var encoded = BedrockPacketCodec.encode(cooldown);
        try {
            assertEquals(0xb0, cooldown.packetId());
            assertEquals("0b656e6465725f706561726c28", ByteBufUtil.hexDump(encoded));
        } finally {
            encoded.release();
        }
        session.projectiles.handleThrow(use, Float.NaN, 0, 100_000_000L);
        assertEquals(3, session.player.heldItem().count());
        assertFalse(transport.sent.stream().anyMatch(b -> Arrays.equals(b, BedrockBatch.encode(cooldown, true))));
        session.projectiles.handleThrow(use, 0, 0, 100_000_000L);
        assertEquals(2, session.player.heldItem().count());
        assertTrue(transport.sent.stream().anyMatch(b -> Arrays.equals(b, BedrockBatch.encode(cooldown, true))));
        session.player.selectHotbarSlot(1);
        var otherSlot = new BedrockInventory.ItemUse(1, use.clickedBlock(), 0, 1, 0, use.item());
        for (int i = 0; i < 19; i++) session.projectiles.tickCooldowns();
        session.projectiles.handleThrow(otherSlot, 0, 0, 1_050_000_000L);
        assertEquals(3, session.player.heldItem().count());
        session.projectiles.tickCooldowns();
        session.projectiles.handleThrow(otherSlot, 0, 0, 1_100_000_000L);
        assertEquals(2, session.player.heldItem().count());
    }

    @Test
    void recentEventLoopStallIsReportedThenExpires() {
        session.hazards.recordWait(1_000_000_000L, 2_000_000_000L);
        session.hazards.recordWait(7_000_000_000L, 7_001_000_000L);
        assertTrue(session.connectionMetrics().contains("1000 ms"));
        session.hazards.recordWait(12_001_000_000L, 12_003_000_000L);
        assertEquals(2, session.hazards.peakWaitMillis());
    }

    @Test
    void terrainBudgetAllowsOneOversizedColumnAndDefersTheRest() {
        var view = session.chunks.chunkView;
        var pending = session.chunks.preparingChunks;
        try (var worker = new com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation(DATA.runtimeIds())) {
            view.visitPending(8, pos -> {
                var prepared = worker.tryPrepare(world, pos);
                prepared.join();
                pending.put(pos, prepared);
                return true;
            });
            transport.streamBudget = 0;
            int queued = pending.size();
            session.chunks.scheduleChunkStream();
            transport.drain();
            assertEquals(queued, pending.size());
            assertTrue(transport.sent.isEmpty());
            transport.streamBudget = 1;
            assertTrue(pending.size() >= 2);
            while (!pending.isEmpty()) {
                int before = pending.size();
                var first = view.next();
                session.chunks.scheduleChunkStream();
                transport.drain();
                assertFalse(transport.isClosed());
                assertFalse(pending.containsKey(first));
                assertEquals(before - 1, pending.size());
            }
            assertNull(view.next());
        }
    }

    @Test
    void scheduledWallFireKeepsVisibleFaceUntilFuelIsRemoved() {
        var storage = new com.jaiden.steorra.core.gameplay.BuildingStorage(world, null);
        var pos = new BlockPosition(9, 64, 8);
        world.setBlockState(10, 64, 8, DATA.blockStates().type("minecraft:oak_planks").defaultState());
        world.setBlockState(9, 64, 8, storage.firePlacement(pos));
        for (int i = 0; i < 40; i++) storage.tickBlocks();
        transport.drain();
        var fire = world.blockState(9, 64, 8);
        assertEquals(1, fire.get("age"));
        assertEquals(true, fire.get("minecraft:connection_east"));
        var packet = new UpdateBlockPacket(new BedrockBinary.BlockPosition(9, 64, 8),
                DATA.runtimeIds().runtimeId(fire), UpdateBlockPacket.FLAG_NETWORK
                        | UpdateBlockPacket.FLAG_NEIGHBORS | UpdateBlockPacket.FLAG_PRIORITY, 0);
        assertTrue(transport.sent.stream().anyMatch(bytes -> Arrays.equals(bytes, BedrockBatch.encode(packet, true))));
        world.setBlockState(10, 64, 8, DATA.blockStates().type("minecraft:air").defaultState());
        transport.drain();
        assertEquals("minecraft:air", world.blockState(9, 64, 8).identifier());
    }

    @Test
    void fireAndRemovalNotifyWatchingClientWithNeighborUpdates() {
        var position = new BedrockBinary.BlockPosition(9, 64, 8);
        int flags = UpdateBlockPacket.FLAG_NETWORK | UpdateBlockPacket.FLAG_NEIGHBORS | UpdateBlockPacket.FLAG_PRIORITY;
        for (String id : List.of("minecraft:fire", "minecraft:air")) {
            var state = DATA.blockStates().type(id).defaultState();
            world.setBlockState(9, 64, 8, state);
            transport.drain();
            var packet = new UpdateBlockPacket(position, DATA.runtimeIds().runtimeId(state), flags, 0);
            assertArrayEquals(BedrockBatch.encode(packet, true), transport.sent.getLast());
        }
    }

    @Test
    void queuedMovesShareOneBatchAndRetainBothPositions() {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var a = join(new BedrockSessionTest.Transport(), 2);
        var b = join(new BedrockSessionTest.Transport(), 3);
        try {
            for (var peer : List.of(a, b)) {
                peer.playerTracker = tracker;
                tracker.join(peer, peer.playerSnapshot());
            }
            transport.drain();
            transport.sent.clear();
            for (var peer : List.of(a, b)) {
                peer.player.updateInput(8 + peer.player.entityRuntimeId(), peer.player.y(), 8, 0, 0, 0, true, 2);
                peer.publishPlayerState();
            }
            transport.drain();
            assertEquals(1, transport.sent.size());
            var data = Unpooled.wrappedBuffer(transport.sent.getFirst());
            try {
                assertEquals(BedrockProtocol.COMPRESSION_HEADER_NONE, data.readUnsignedByte());
                var expected = new java.util.HashSet<>(List.of(a.playerSnapshot().movePlayer(0), b.playerSnapshot().movePlayer(0)));
                while (data.isReadable()) {
                    var packet = data.readSlice(BedrockBinary.readUnsignedVarInt(data));
                    assertTrue(expected.remove(BedrockPacketCodec.decode(BedrockBinary.readUnsignedVarInt(packet), packet)));
                }
                assertTrue(expected.isEmpty());
            } finally {
                data.release();
            }
        } finally {
            a.close();
            b.close();
        }
    }

    @Test
    void knockbackPreservesLimitedStrafeAndClearsAfterImpulse() {
        moveAroundCorner(8.70F, 8.90F, 8.90F, 8.70F, 0);
        session.movement.sendKnockback(0.3F, 0.28F, 0);
        var data = Unpooled.wrappedBuffer(transport.sent.getLast());
        try {
            data.skipBytes(1);
            BedrockBinary.readUnsignedVarInt(data);
            var packet = assertInstanceOf(SetActorMotionPacket.class,
                    BedrockPacketCodec.decode(BedrockBinary.readUnsignedVarInt(data), data));
            assertEquals(-0.05, packet.motionZ(), 0.00001);
            assertEquals(0.3, Math.hypot(packet.motionX(), packet.motionZ()), 0.00001);
            assertEquals(0.28F, packet.motionY());
        } finally {
            data.release();
        }
        session.movement.sendKnockback(0.3F, 0.28F, 0);
        assertArrayEquals(BedrockBatch.encode(new SetActorMotionPacket(1, 0.3F, 0.28F, 0, 2), true), transport.sent.getLast());
    }

    @Test
    void rapidPeerMovesWaitForOneFrameWhileCombatSeesLivePosition() throws ReflectiveOperationException {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var other = new BedrockSessionTest.Transport();
        other.timers = true;
        var peer = join(other, 2);
        try {
            peer.playerTracker = tracker;
            tracker.join(peer, peer.playerSnapshot());
            transport.drain();
            other.drain();
            transport.sent.clear();
            peer.player.updateInput(8.6F, peer.player.y(), 8, 0, 0, 0, true, 2);
            peer.publishPlayerState();
            transport.drain();
            assertEquals(1, transport.sent.size());
            assertTrue(other.scheduled.isEmpty());
            var last = SessionTracking.class.getDeclaredField("lastBroadcast");
            last.setAccessible(true);
            last.setLong(peer.tracking, System.nanoTime());
            for (int i = 1; i <= 5; i++) {
                peer.player.updateInput(8.6F + i * 0.1F, peer.player.y(), 8, 0, 0, 0, true, 2 + i);
                peer.publishPlayerState();
                transport.drain();
                assertEquals(peer.player.x(), tracker.snapshotOf(peer).position().x());
            }
            assertEquals(1, transport.sent.size());
            assertEquals(1, other.scheduled.size());
            assertTrue(other.delayNanos > 0 && other.delayNanos <= 40_000_000L);
            other.scheduled.remove().run();
            transport.drain();
            assertEquals(2, transport.sent.size());
            assertArrayEquals(BedrockBatch.encode(peer.playerSnapshot().movePlayer(0), true), transport.sent.getLast());
        } finally {
            peer.close();
        }
    }

    @Test
    void movementBurstPublishesLatestPositionAndKeepsVisibilityCorrect() {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var other = new BedrockSessionTest.Transport();
        var peer = join(other, 2);
        try {
            peer.playerTracker = tracker;
            tracker.join(peer, peer.playerSnapshot());
            transport.drain();
            other.drain();
            transport.sent.clear();
            other.sent.clear();
            for (int i = 1; i <= 20; i++) {
                peer.player.updateInput(8.5F + i * 0.1F, peer.player.y(), 8.5F, 0, i, i, true, i + 1);
                peer.publishPlayerState();
            }
            transport.drain();
            other.drain();
            assertTrue(other.sent.isEmpty());
            assertEquals(1, transport.sent.size());
            assertArrayEquals(BedrockBatch.encode(peer.playerSnapshot().movePlayer(0), true), transport.sent.getFirst());
            peer.player.updateInput(60, peer.player.y(), 8, 0, 0, 0, true, 22);
            peer.publishPlayerState();
            transport.drain();
            assertFalse(session.tracking.playerView.sees(2));
            peer.player.updateInput(10, peer.player.y(), 8, 0, 0, 0, true, 23);
            peer.publishPlayerState();
            transport.drain();
            assertTrue(session.tracking.playerView.sees(2));
        } finally {
            peer.close();
        }
    }

    private void sprintInput(int tick, boolean sprint) {
        var flags = sprint ? List.of(PlayerAuthInputPacket.FLAG_SPRINTING) : List.<Integer>of();
        var input = new PlayerAuthInputPacket(0, 0, session.player.x() + 0.1F, session.player.y(), 8.5F,
                0, 0, 0, flags, 1, 0, 0, 0, 0, tick, 0.1F, 0, 0, List.of(), null, null,
                0, 0, 0, 0, 1, 0, 0, null, null);
        session.handleBatch(BedrockBatch.encode(input, true));
    }

    @Test
    void heldSprintSurvivesHitButBonusRequiresRelease() {
        sprintInput(2, true);
        assertTrue(session.movement.sprinting());
        session.combat.onMeleeHit(session.playerSnapshot().equipment());
        assertTrue(session.movement.sprinting());
        sprintInput(3, true);
        assertTrue(session.movement.sprinting());
        assertTrue(session.combat.sprintBonusSpent);
        sprintInput(4, false);
        assertFalse(session.movement.sprinting());
        sprintInput(5, true);
        assertTrue(session.movement.sprinting());
        assertFalse(session.combat.sprintBonusSpent);
    }

    @Test
    void immuneSwingDoesNotChargeASecondCooldown() throws ReflectiveOperationException {
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var other = new BedrockSessionTest.Transport();
        var peer = join(other, 2);
        try {
            peer.player.updateInput(10, peer.player.y(), 8, 0, 0, 0, true, 2);
            peer.playerTracker = tracker;
            tracker.join(peer, peer.playerSnapshot());
            transport.drain();
            other.drain();
            var hit = new BedrockInventory.Attack(2, 0, 0);
            var last = SessionCombat.class.getDeclaredField("lastMeleeHitNanos");
            last.setAccessible(true);
            last.setLong(peer.combat, System.nanoTime());
            long before = peer.player.damageSequence();
            session.combat.handleMeleeAttack(hit);
            other.drain();
            assertEquals(before, peer.player.damageSequence());
            last.setLong(peer.combat, System.nanoTime() - 501_000_000L);
            var field = SessionCombat.class.getDeclaredField("swings");
            field.setAccessible(true);
            var check = SessionCombat.SwingCooldown.class.getDeclaredField("lastCheck");
            check.setAccessible(true);
            check.setLong(field.get(session.combat), System.nanoTime() - 60_000_000L);
            session.combat.handleMeleeAttack(hit);
            other.drain();
            transport.drain();
            assertEquals(before + 1, peer.player.damageSequence());
            assertTrue(session.gameplaySummary().contains("Immune 1"));
            assertTrue(session.gameplaySummary().contains("Hits 1"));
            var impulses = other.sent.stream().filter(bytes -> {
                var data = Unpooled.wrappedBuffer(bytes);
                try {
                    if (data.readUnsignedByte() != BedrockProtocol.COMPRESSION_HEADER_NONE) return false;
                    BedrockBinary.readUnsignedVarInt(data);
                    return BedrockBinary.readUnsignedVarInt(data) == BedrockProtocol.SET_ACTOR_MOTION_PACKET;
                } finally {
                    data.release();
                }
            }).toList();
            assertEquals(1, impulses.size());
            assertEquals(1, transport.sent.stream().filter(bytes -> Arrays.equals(bytes, impulses.getFirst())).count());
            assertTrue(peer.player.health() < SteorraPlayer.MAX_HEALTH);
        } finally {
            peer.close();
        }
    }

    @Test
    void teleportAllToSenderKeepsBothTrackedSessionsConnected() {
        var tracker = new BedrockPlayerTracker();
        var other = new BedrockSessionTest.Transport();
        var guest = join(other, 2);
        try {
            guest.player.updateInput(12.5F, session.player.y(), 10.5F, 0, 0, 0, true, 2);
            var sender = session.player;
            var target = new com.jaiden.steorra.api.event.PlayerLocation(world,
                    sender.x(), sender.y(), sender.z(), sender.yaw(), sender.pitch());
            var participants = List.of(session, guest);
            for (var participant : participants) {
                participant.playerTracker = tracker;
                tracker.join(participant, participant.playerSnapshot());
            }
            var results = new java.util.ArrayList<Boolean>();
            for (var participant : participants)
                participant.teleportByCommand(participant.player, target, false, results::add);
            transport.drain();
            other.drain();
            transport.drain();
            assertEquals(List.of(true, true), results);
            assertFalse(transport.isClosed());
            assertFalse(other.isClosed());
            for (var participant : participants) {
                assertNotNull(participant.playerSnapshot().metadata());
                assertEquals(target.x(), participant.player.x());
                assertEquals(target.z(), participant.player.z());
            }
        } finally {
            guest.close();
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

    @Test
    void stackTransfersUseServerContentsAndRejectReplays() {
        var stack = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 12);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, stack));
        int[] take = {1, 1, 1, 0, 0, 5, 12, 0, 0, 0, 0, 0, 0, 59, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1};
        receive(0x93, take);
        assertEquals(7, session.player.heldItem().count());
        assertEquals(5, session.player.activeInventory().cursor().count());
        var ok = new StackPackets.Responses(List.of(new StackPackets.Result(-1, true)));
        assertArrayEquals(BedrockBatch.encode(ok, true), transport.sent.getLast());
        transport.sent.clear();
        receive(0x93, take);
        assertEquals(7, session.player.heldItem().count());
        assertArrayEquals(BedrockBatch.encode(new StackPackets.Responses(List.of(
                new StackPackets.Result(-1, false))), true), transport.sent.getFirst());
        receive(0x93, 1, 3, 1, 1, 1, 5, 59, 0, 0, 0, 0, 0, 0, 12, 0, 9, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(5, session.player.activeInventory().slots().get(9).count());
        assertEquals(0, session.player.activeInventory().cursor().count());
        receive(0x93, 1, 5, 1, 2, 2, 12, 0, 9, 0, 0, 0, 0, 28, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(5, session.player.heldItem().count());
        assertEquals(7, session.player.activeInventory().slots().get(9).count());
    }

    @Test
    void stackRequestRollsBackAllActionsAndRejectsUnknownIds() {
        var stack = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 12);
        var before = BuildingInventory.empty().withSlot(0, stack);
        session.player.setActiveInventory(before);
        receive(0x93, 1, 1, 2, 0, 0, 5, 12, 0, 0, 0, 0, 0, 0, 59, 0, 0, 0, 0, 0, 0,
                1, 1, 6, 59, 0, 0, 0, 0, 0, 0, 12, 0, 3, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(before, session.player.activeInventory());
        receive(0x93, 1, 3, 1, 0, 0, 1, 12, 0, 0, 99, 0, 0, 0, 59, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(before, session.player.activeInventory());
        receive(0x93, 1, 5, 1, 12, 14, 1, 1, 0, -1, -1, -1, -1);
        assertEquals(before, session.player.activeInventory());
        assertThrows(IllegalArgumentException.class, () -> receive(0x93, 17));
        assertThrows(IllegalArgumentException.class, () -> receive(0x93, 1, 1, 33));
        assertThrows(IllegalArgumentException.class, () -> receive(0x93, 1, 1, 1, 0, 0));
    }

    private void moveAroundCorner(float fromX, float fromZ, float x, float z, float rise) {
        world.setBlockState(9, 64, 9, DATA.blockStates().type("minecraft:stone").defaultState());
        float y = 64 + BedrockProtocol.PLAYER_POSITION_OFFSET;
        session.player.updateInput(fromX, y, fromZ, 0, 0, 0, true, 1);
        var flags = rise > 0 ? List.of(PlayerAuthInputPacket.FLAG_SPRINTING, PlayerAuthInputPacket.FLAG_START_JUMPING)
                : List.of(PlayerAuthInputPacket.FLAG_SPRINTING);
        var input = new PlayerAuthInputPacket(0, 0, x, y + rise, z,
                0, 0, 0, flags, 1, 0, 0, 0, 0, 2, x - fromX, rise, z - fromZ, List.of(), null, null,
                0, 0, 0, 0, 1, 0, 0, null, null);
        session.handleBatch(BedrockBatch.encode(input, true));
    }

    @Test
    void strafeCanSlideAroundCorner() {
        moveAroundCorner(8.70F, 8.90F, 8.90F, 8.70F, 0);
        assertEquals(8.90F, session.player.x());
        assertEquals(8.70F, session.player.z());
    }

    @Test
    void sprintJumpCanRoundCornerInReverseDirection() {
        moveAroundCorner(8.90F, 8.70F, 8.70F, 8.90F, 0.42F);
        assertEquals(8.70F, session.player.x());
        assertEquals(8.90F, session.player.z());
        assertEquals(64 + BedrockProtocol.PLAYER_POSITION_OFFSET + 0.42F, session.player.y());
    }

    @Test
    void sprintJumpCannotEndInsideCorner() {
        moveAroundCorner(8.70F, 8.90F, 8.90F, 8.85F, 0.42F);
        assertTrue(session.gameplaySummary().contains("Corrections 1"));
        assertEquals(8.70F, session.player.x());
    }

    @Test
    void diagonalCannotPassThroughWall() {
        moveAroundCorner(8.70F, 9.30F, 10.30F, 9.70F, 0);
        assertEquals(8.70F, session.player.x());
    }

    @Test
    void rejectedMovementRejectsEmbeddedRequestAndRestoresInventory() {
        var action = new StackPackets.Action(0, 1, new StackPackets.Slot(12, 0, 0), new StackPackets.Slot(59, 0, 0));
        var request = new StackPackets.Request(-9, List.of(action));
        var stack = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 2);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, stack));
        var input = new PlayerAuthInputPacket(0, 0, 1000, session.player.y(), 8.5F,
                0, 0, 0, List.of(36), 1, 0, 0, 0, 0, 2, 0, 0, 0, List.of(), null, null,
                0, 0, 0, 0, 1, 0, 0, null, request);
        session.handleBatch(BedrockBatch.encode(input, true));
        var rejection = new StackPackets.Responses(List.of(new StackPackets.Result(-9, false)));
        assertArrayEquals(BedrockBatch.encode(rejection, true), transport.sent.getFirst());
        assertTrue(transport.sent.size() > 2);
        session.stacks.handle(List.of(request));
        assertEquals(2, session.player.activeInventory().slots().getFirst().count());
        assertEquals(0, session.player.activeInventory().cursor().count());
    }

    @Test
    void rejectedItemUseReturnsAuthoritativeInventoryEvenDuringCorrectionCooldown() {
        var use = new BedrockInventory.ItemUse(1, null, 0, 0, 0, BedrockInventory.ItemStack.EMPTY);
        for (int tick : new int[]{2, 3}) {
            transport.sent.clear();
            var input = new PlayerAuthInputPacket(0, 0, 1000, session.player.y(), 8.5F,
                    0, 0, 0, List.of(34), 1, 0, 0, 0, 0, tick, 0, 0, 0, List.of(), null, null,
                    0, 0, 0, 0, 1, 0, 0, use, null);
            session.movement.handlePlayerAuthInput(input);
            var cursor = BedrockBatch.encode(new BedrockInventory.CursorItem(BedrockInventory.ItemStack.EMPTY), true);
            assertTrue(transport.sent.stream().anyMatch(bytes -> Arrays.equals(bytes, cursor)));
        }
    }

    @Test
    void skippedInputNumbersCannotStepUpAFullBlock() {
        world.setBlockState(9, 64, 8, DATA.blockStates().type("minecraft:stone").defaultState());
        for (int tick : new int[]{2, 20}) {
            var input = new PlayerAuthInputPacket(0, 0, tick == 2 ? 8.5F : 9.5F,
                    64 + BedrockProtocol.PLAYER_POSITION_OFFSET + (tick == 2 ? 0 : 1), 8.5F,
                    0, 0, 0, List.of(), 1, 0, 0, 0, 0, tick, 0, 0, 0, List.of(), null, null,
                    0, 0, 0, 0, 1, 0, 0, null, null);
            session.handleBatch(BedrockBatch.encode(input, true));
        }
        assertEquals(8.5F, session.player.x());
        assertEquals(2, session.player.inputTick());
    }

    @Test
    void embeddedStackRequestPreservesMovementFields() {
        var action = new StackPackets.Action(0, 1, new StackPackets.Slot(12, 0, 0), new StackPackets.Slot(59, 0, 0));
        var request = new StackPackets.Request(-1, List.of(action));
        var input = new PlayerAuthInputPacket(0, 0, 8.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 8.5F,
                0, 0, 0, List.of(36), 1, 0, 0, 0, 0, 2, 0, 0, 0, List.of(), null, null,
                0, 0, 0, 0, 1, 0, 0, null, request);
        var buf = BedrockPacketCodec.encode(input);
        try {
            assertEquals(input, BedrockPacketCodec.decode(0x90, buf));
        } finally {
            buf.release();
        }
        var stack = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 2);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, stack));
        session.handleBatch(BedrockBatch.encode(input, true));
        assertEquals(1, session.player.activeInventory().cursor().count());
        assertEquals(2, session.player.inputTick());
    }

    @Test
    void classicSkinLoginAndChangeValidateIdentityAndPixels() {
        byte[] pixels = new byte[64 * 64 * 4];
        Arrays.fill(pixels, (byte) 255);
        var data = new java.util.HashMap<String, Object>();
        data.put("SkinImageWidth", 64);
        data.put("SkinImageHeight", 64);
        data.put("SkinData", java.util.Base64.getEncoder().encodeToString(pixels));
        data.put("ArmSize", "slim");
        var skin = PlayerSkinPacket.Skin.login(data);
        assertNotNull(skin);
        data.put("PersonaSkin", true);
        assertNull(PlayerSkinPacket.Skin.login(data));
        data.remove("PersonaSkin");
        data.put("SkinData", "bad!");
        assertNull(PlayerSkinPacket.Skin.login(data));
        session.handleBatch(BedrockBatch.encode(new PlayerSkinPacket(UUID.randomUUID(), skin), true));
        assertNull(session.client.skin);
        session.handleBatch(BedrockBatch.encode(new PlayerSkinPacket(session.player.uniqueId(), skin), true));
        assertNotNull(session.playerSnapshot().entry().skin());
        var encoded = BedrockPacketCodec.encode(new PlayerListPacket(List.of(session.playerSnapshot().entry()), true));
        try {
            assertTrue(ByteBufUtil.hexDump(encoded).contains("ff".repeat(16384)));
        } finally {
            encoded.release();
        }
    }

    @Test
    void soundAndEntityPacketsAreBoundToTrackedPlayers() throws ReflectiveOperationException {
        var bus = new com.jaiden.steorra.api.event.EventBus();
        var field = BedrockSession.class.getDeclaredField("eventBus");
        field.setAccessible(true);
        field.set(session, bus);
        var interactions = new java.util.ArrayList<com.jaiden.steorra.api.event.PlayerInteractEntityEvent>();
        bus.register(com.jaiden.steorra.api.event.PlayerInteractEntityEvent.class, event -> {
            interactions.add(event);
            event.setCancelled(true);
        });
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var other = new BedrockSessionTest.Transport();
        var viewer = join(other, 2);
        try {
            viewer.playerTracker = tracker;
            tracker.join(viewer, viewer.playerSnapshot());
            transport.drain();
            other.drain();
            other.sent.clear();
            var pos = new LevelSoundEventPacket.Position(100, 100, 100);
            for (var sound : List.of(
                    new LevelSoundEventPacket("attack", pos, 0, "", false, true, 1, null),
                    new LevelSoundEventPacket("attack", pos, 0, "", false, false, 2, null),
                    new LevelSoundEventPacket("explode", pos, 0, "", false, false, 1, null),
                    new LevelSoundEventPacket("attack", pos, 0, "", false, false, 1, pos))) {
                session.handleBatch(BedrockBatch.encode(sound, true));
            }
            other.drain();
            assertTrue(other.sent.isEmpty());
            session.handleBatch(BedrockBatch.encode(new LevelSoundEventPacket("attack", pos, 100, "fake", true,
                    false, -1, null), true));
            other.drain();
            var audible = new LevelSoundEventPacket("attack", new LevelSoundEventPacket.Position(8.5F, 64, 8.5F),
                    -1, "minecraft:player", false, false, 1, null);
            assertArrayEquals(BedrockBatch.encode(audible, true), other.sent.getFirst());
            int[] payload = new int[40];
            payload[2] = 3;
            payload[4] = 3;
            receive(0x1e, payload);
            payload[4] = 2;
            payload[6] = 2;
            receive(0x1e, payload);
            assertTrue(interactions.isEmpty());
            payload[6] = 0;
            payload[5] = 4;
            receive(0x1e, payload);
            assertEquals(1, interactions.size());
            assertEquals(2, interactions.getFirst().targetRuntimeId());
            assertEquals("minecraft:player", interactions.getFirst().entityType());
            assertEquals("ITEM_INTERACT", interactions.getFirst().action().name());
            payload[19] = 127;
            payload[18] = 128;
            assertThrows(IllegalArgumentException.class, () -> receive(0x1e, payload));
        } finally {
            viewer.close();
        }
    }

    @Test
    void stackDropsUseNormalTossAndCancellation() throws ReflectiveOperationException {
        var bus = new com.jaiden.steorra.api.event.EventBus();
        var field = BedrockSession.class.getDeclaredField("eventBus");
        field.setAccessible(true);
        field.set(session, bus);
        session.storage = new com.jaiden.steorra.core.gameplay.BuildingStorage(world, null);
        var stone = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:stone"), 8);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, stone));
        receive(0x93, 1, 1, 1, 3, 3, 2, 12, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(6, session.player.heldItem().count());
        assertEquals(1, session.storage.drops().size());
        assertEquals(2, session.storage.drops().getFirst().stack().count());
        bus.register(com.jaiden.steorra.api.event.PlayerItemDropEvent.class, event -> event.setCancelled(true));
        receive(0x93, 1, 3, 1, 3, 3, 2, 12, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(6, session.player.heldItem().count());
        assertEquals(1, session.storage.drops().size());
    }

    @Test
    void skinChangesReachRosterAndDistantPlayersCannotBeUsed() throws ReflectiveOperationException {
        var bus = new com.jaiden.steorra.api.event.EventBus();
        var field = BedrockSession.class.getDeclaredField("eventBus");
        field.setAccessible(true);
        field.set(session, bus);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        bus.register(com.jaiden.steorra.api.event.PlayerInteractEntityEvent.class, event -> calls.incrementAndGet());
        var tracker = new BedrockPlayerTracker();
        session.playerTracker = tracker;
        tracker.join(session, session.playerSnapshot());
        var other = new BedrockSessionTest.Transport();
        var viewer = join(other, 2);
        try {
            viewer.player.updateInput(0.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 8.5F, 0, 0, 0, true, 2);
            viewer.playerTracker = tracker;
            tracker.join(viewer, viewer.playerSnapshot());
            transport.drain();
            other.drain();
            assertTrue(session.tracking.playerView.sees(2));
            session.combat.interact(new BedrockInventory.ActorUse(2, 0, 0, 0));
            assertEquals(0, calls.get());
            other.sent.clear();
            byte[] pixels = new byte[64 * 64 * 4];
            Arrays.fill(pixels, (byte) 255);
            var skin = PlayerSkinPacket.Skin.login(java.util.Map.of("SkinImageWidth", 64, "SkinImageHeight", 64,
                    "SkinData", java.util.Base64.getEncoder().encodeToString(pixels)));
            session.handleBatch(BedrockBatch.encode(new PlayerSkinPacket(session.player.uniqueId(), skin), true));
            other.drain();
            assertEquals(1, other.sent.size());
            assertArrayEquals(BedrockBatch.encode(new PlayerSkinPacket(session.player.uniqueId(), session.client.skin),
                    true), other.sent.getFirst());
        } finally {
            viewer.close();
        }
    }

    private void craftRequest(int request, int type, int id, int times, int output, int source, int slot) {
        var buf = Unpooled.buffer();
        try {
            buf.writeByte(1);
            BedrockBinary.writeVarInt(buf, request);
            buf.writeByte(source < 0 ? 2 : 3).writeByte(type).writeByte(type + 2);
            BedrockBinary.writeUnsignedVarInt(buf, id);
            if (type == 13) buf.writeIntLE(-1);
            else buf.writeByte(times);
            if (type == 11) buf.writeByte(0);
            if (source >= 0) buf.writeByte(5).writeByte(5).writeByte(times).writeByte(source)
                    .writeByte(0).writeByte(slot).writeIntLE(0);
            buf.writeByte(0).writeByte(0).writeByte(output).writeByte(60).writeByte(0).writeByte(50).writeIntLE(request);
            buf.writeByte(59).writeByte(0).writeByte(0).writeIntLE(0).writeByte(0).writeIntLE(-1);
            int[] raw = new int[buf.readableBytes()];
            for (int i = 0; i < raw.length; i++) raw[i] = buf.readUnsignedByte();
            receive(0x93, raw);
        } finally {
            buf.release();
        }
    }

    private int planksId() {
        return 1 + BedrockItems.networkRecipes().indexOf(com.jaiden.steorra.core.gameplay.CraftingRecipe.OAK_PLANKS);
    }

    @Test
    void recipeBookUsesServerCostsAndRejectsExcessOutput() {
        session.inventory.playerInventoryOpen = true;
        var logs = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:oak_log"), 3);
        var before = BuildingInventory.empty().withSlot(0, logs);
        session.player.setActiveInventory(before);
        craftRequest(-1, 11, planksId(), 2, 9, 12, 0);
        craftRequest(-2, 11, planksId(), 4, 16, 12, 0);
        craftRequest(-3, 11, 999999, 2, 8, 12, 0);
        craftRequest(-4, 12, 1, 1, 1, -1, 0);
        assertEquals(before, session.player.activeInventory());
        craftRequest(-5, 11, planksId(), 2, 8, 12, 0);
        assertEquals(1, session.player.heldItem().count());
        assertEquals(8, session.player.activeInventory().cursor().count());
        assertEquals(ItemRegistry.materialIndex("minecraft:oak_planks"), session.player.activeInventory().cursor().materialIndex());
        craftRequest(-6, 11, planksId(), 1, 4, -1, 0);
        assertEquals(0, session.player.heldItem().count());
        assertEquals(12, session.player.activeInventory().cursor().count());
    }

    @Test
    void manualGridCraftUsesServerRecipeOnce() {
        session.inventory.playerInventoryOpen = true;
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0,
                new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:oak_log"), 2)));
        receive(0x93, 1, 1, 1, 1, 1, 2, 12, 0, 0, 0, 0, 0, 0, 13, 0, 28, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        assertEquals(2, session.player.survivalSlots().handGrid().getFirst().count());
        craftRequest(-2, 10, planksId(), 1, 4, 13, 28);
        craftRequest(-2, 10, planksId(), 1, 4, 13, 28);
        assertEquals(1, session.player.survivalSlots().handGrid().getFirst().count());
        assertEquals(4, session.player.activeInventory().cursor().count());
        craftRequest(-3, 13, planksId(), 1, 4, -1, 0);
        assertEquals(0, session.player.survivalSlots().handGrid().getFirst().count());
        assertEquals(8, session.player.activeInventory().cursor().count());
    }

    @Test
    void creativeOutputUsesAdvertisedCatalogue() {
        session.player.setGameMode(1);
        session.inventory.sendCreativeCatalogue();
        var first = session.inventory.catalogue().getFirst();
        craftRequest(-1, 12, 1, 1, 1, -1, 0);
        assertEquals(first.itemId(), BedrockBuilding.stack(world, session.player.activeInventory().cursor(), DATA.runtimeIds()).itemId());
        assertEquals(1, session.player.activeInventory().cursor().count());
    }

    @Test
    void tableRecipeRequiresNearbyTableAndSurvivesPluginCancellation() throws ReflectiveOperationException {
        var wheat = new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:wheat"), 3);
        session.player.setActiveInventory(BuildingInventory.empty().withSlot(0, wheat));
        int bread = BedrockItems.networkRecipes().indexOf(com.jaiden.steorra.core.gameplay.CraftingRecipe.BREAD) + 1;
        session.inventory.playerInventoryOpen = true;
        craftRequest(-1, 11, bread, 1, 1, -1, 0);
        assertEquals(wheat, session.player.heldItem());
        session.inventory.playerInventoryOpen = false;
        world.setBlockState(8, 63, 8, DATA.blockStates().type("minecraft:crafting_table").defaultState());
        session.inventory.openBlockInventory(new BlockPosition(8, 63, 8), SessionInventory.ContainerKind.TABLE);
        assertEquals(3, session.inventory.craftingGridWidth());
        for (int i = 0; i < 3; i++) {
            receive(0x93, 1, 3 + 2 * i, 1, 1, 1, 1, 12, 0, 0, 0, 0, 0, 0, 13, 0, 32 + i, 0, 0, 0, 0, 0, -1, -1, -1, -1);
        }
        assertEquals(0, session.player.heldItem().count());
        var bus = new com.jaiden.steorra.api.event.EventBus();
        var field = BedrockSession.class.getDeclaredField("eventBus");
        field.setAccessible(true);
        field.set(session, bus);
        var count = new java.util.concurrent.atomic.AtomicInteger();
        bus.register(com.jaiden.steorra.api.event.ItemCraftEvent.class, event -> event.setCancelled(count.incrementAndGet() == 1));
        var before = session.player.inventory();
        craftRequest(-5, 10, bread, 1, 1, -1, 0);
        assertEquals(before, session.player.inventory());
        craftRequest(-6, 10, bread, 1, 1, -1, 0);
        assertEquals(2, count.get());
        assertEquals(ItemRegistry.materialIndex("minecraft:bread"), session.player.activeInventory().cursor().materialIndex());
        assertTrue(session.player.survivalSlots().tableGrid().stream().allMatch(s -> s.count() == 0));
    }
}
