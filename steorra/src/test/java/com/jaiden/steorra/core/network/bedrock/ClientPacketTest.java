package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.DataPacketReceiveEvent;
import com.jaiden.steorra.api.event.DataPacketSendEvent;
import com.jaiden.steorra.api.event.EventBus;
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
        assertArrayEquals(BedrockBatch.encode(new BedrockInventory.CreativeContent(catalogue), true),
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

    @Test
    void playHooksFilterOptionalTrafficAndProtectState() throws ReflectiveOperationException {
        var bus = new EventBus();
        var field = BedrockSession.class.getDeclaredField("eventBus");
        field.setAccessible(true);
        field.set(session, bus);
        var inbound = new java.util.ArrayList<DataPacketReceiveEvent>();
        var outbound = new java.util.ArrayList<DataPacketSendEvent>();
        bus.register(DataPacketReceiveEvent.class, event -> {
            inbound.add(event);
            event.setCancelled(true);
        });
        bus.register(DataPacketSendEvent.class, event -> {
            outbound.add(event);
            event.setCancelled(true);
            if (event.cancellable()) session.sendPacket(TextPacket.raw("replacement"), true);
        });
        receive(BedrockProtocol.CLIENT_CACHE_STATUS_PACKET, 1);
        assertTrue(session.clientSupportsBlobCache());
        assertEquals(1, inbound.getFirst().payloadBytes());
        assertFalse(inbound.getFirst().isCancelled());
        assertEquals(session.player.uniqueId(), inbound.getFirst().playerId());
        var emote = new EmotePacket(1, UUID.randomUUID(), 20, "", "", 0);
        session.handleBatch(BedrockBatch.encode(emote, true));
        assertEquals(BedrockProtocol.EMOTE_PACKET, inbound.getLast().packetId());
        assertTrue(inbound.getLast().isCancelled());
        session.sendPacket(TextPacket.raw("hide"), true);
        assertEquals(1, outbound.size());
        assertEquals(session.player.uniqueId(), outbound.getFirst().playerId());
        assertTrue(outbound.getFirst().isCancelled());
        assertEquals(1, transport.sent.size());
        assertArrayEquals(BedrockBatch.encode(TextPacket.raw("replacement"), true), transport.sent.getFirst());
        session.inventory.sendCatalogues();
        assertTrue(outbound.stream().anyMatch(e -> e.packetId() == BedrockProtocol.CRAFTING_DATA_PACKET));
        assertEquals(outbound.size(), transport.sent.size());
        for (int i = 1; i < outbound.size(); i++) {
            assertFalse(outbound.get(i).isCancelled());
            assertEquals(transport.sent.get(i).length, outbound.get(i).batchBytes());
        }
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
        return 1 + BedrockItems.NETWORK_RECIPES.indexOf(com.jaiden.steorra.core.gameplay.CraftingRecipe.OAK_PLANKS);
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
        int bread = BedrockItems.NETWORK_RECIPES.indexOf(com.jaiden.steorra.core.gameplay.CraftingRecipe.BREAD) + 1;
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
