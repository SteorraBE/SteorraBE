package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory.Action;
import com.jaiden.steorra.core.network.bedrock.packet.MoveActorAbsolutePacket;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ItemDropTest {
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

    private BedrockInventory.ItemStack item(Stack stack) {
        return BedrockBuilding.stack(world, stack, DATA.runtimeIds());
    }

    private void drop(int container, int count, int removed) {
        var source = new Action(Action.CONTAINER, container, 0, item(stone),
                item(removed == stone.count() ? Stack.EMPTY : stone.withCount(stone.count() - removed)));
        var target = new Action(Action.WORLD, null, 0, item(Stack.EMPTY), item(stone.withCount(count)));
        session.inventory.handleTransaction(new BedrockInventory.Transaction(null, true, List.of(source, target)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void singleDropMovesForwardLandsAndCannotBeReplayed(int mode) {
        player.setCommandGameMode(mode);
        drop(BedrockInventory.PLAYER_INVENTORY, 1, 1);
        assertEquals(11, player.inventory().held().count());
        var initial = storage.drops().getFirst();
        assertEquals(stone.withCount(1), initial.stack());
        assertFalse(storage.available(initial, initial.pickupAt() - 1));
        drop(BedrockInventory.PLAYER_INVENTORY, 1, 1);
        assertEquals(1, storage.drops().size());
        assertEquals(11, player.inventory().held().count());
        for (int i = 0; i < 30; i++) storage.tickBlocks();
        var landed = storage.drops().getFirst();
        assertEquals(64F, landed.y(), 0.001F);
        assertTrue(landed.z() > initial.z() + 1);
        assertFalse(landed.moving());
        assertTrue(storage.available(landed, landed.pickupAt()));
    }

    @Test
    void cursorStackStopsAtWall() {
        world.setBlockState(8, 64, 9, DATA.blockStates().type("minecraft:stone").defaultState());
        world.setBlockState(8, 65, 9, DATA.blockStates().type("minecraft:stone").defaultState());
        setInventory(new BuildingInventory(BuildingInventory.empty().slots(), stone));
        drop(BedrockInventory.UI_WINDOW, 12, 12);
        assertEquals(Stack.EMPTY, player.inventory().contents().cursor());
        for (int i = 0; i < 30; i++) storage.tickBlocks();
        var entity = storage.drops().getFirst();
        assertEquals(stone, entity.stack());
        assertTrue(entity.z() < 9);
        assertFalse(entity.moving());
    }

    @Test
    void staleTransactionCannotDamagePlayerOrCollectItems() throws InterruptedException {
        var transaction = new SessionTransaction(session);
        var inventory = player.inventory();
        int health = player.health();
        storage.drop(stone, 8.5F, 64, 8.5F);
        var drop = storage.drops().getFirst();
        Thread.sleep(Math.max(0L, drop.pickupAt() - System.currentTimeMillis()) + 10L);
        assertTrue(storage.available(drop, System.currentTimeMillis()));
        session.storage = new BuildingStorage(world, null);
        try {
            var equipment = inventory.equipment();
            assertFalse(transaction.applyDamage(1, com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind.MELEE,
                    equipment, equipment));
            assertNull(transaction.collect(drop));
            assertSame(inventory, player.inventory());
            assertEquals(health, player.health());
            assertEquals(List.of(drop), storage.drops());
        } finally {
            session.storage = storage;
        }
    }

    @Test
    void pickupUsesExpandedPlayerBoxAndCurrentPosture() throws InterruptedException {
        setInventory(BuildingInventory.empty());
        storage.drop(stone, 9.9F, 64, 9.9F);
        storage.drop(stone, 8.5F, 66.2F, 8.5F);
        storage.drop(stone, 8.5F, 63.3F, 8.5F);
        storage.drop(stone, 7.0F, 64, 8.5F);
        storage.drop(stone, 8.5F, 64, 10.0F);
        storage.drop(stone, 8.5F, 63.2F, 8.5F);
        storage.drop(stone, 8.5F, 66.4F, 8.5F);
        long ready = storage.drops().stream().mapToLong(BuildingStorage.Drop::pickupAt).max().orElseThrow();
        Thread.sleep(Math.max(0L, ready - System.currentTimeMillis()) + 10L);

        session.movement.posture = BedrockPlayerMovement.Posture.CROUCHING;
        session.tracking.collectNearbyDrops();
        assertEquals(5, storage.drops().size());
        assertEquals(stone.count() * 2, player.inventory().held().count());

        session.movement.posture = BedrockPlayerMovement.Posture.STANDING;
        session.tracking.collectNearbyDrops();
        assertEquals(4, storage.drops().size());
        assertEquals(stone.count() * 3, player.inventory().held().count());
    }

    @Test
    void fullStackPacketCanBePickedUpExactlyOnce() throws InterruptedException {
        var packet = Unpooled.buffer();
        var batch = Unpooled.buffer();
        try {
            packet.writeByte(BedrockProtocol.INVENTORY_TRANSACTION_PACKET);
            packet.writeByte(0).writeBoolean(false).writeByte(0).writeByte(2);
            packet.writeByte(Action.WORLD).writeBoolean(false).writeBoolean(true).writeByte(0).writeByte(0);
            writeStack(packet, Stack.EMPTY);
            writeStack(packet, stone);
            packet.writeByte(Action.CONTAINER).writeBoolean(true).writeByte(BedrockInventory.PLAYER_INVENTORY);
            packet.writeBoolean(false).writeByte(0);
            writeStack(packet, stone);
            writeStack(packet, Stack.EMPTY);
            batch.writeByte(BedrockProtocol.COMPRESSION_HEADER_NONE);
            BedrockBinary.writeUnsignedVarInt(batch, packet.readableBytes());
            batch.writeBytes(packet);
            session.handleBatch(ByteBufUtil.getBytes(batch));
        } finally {
            packet.release();
            batch.release();
        }
        assertEquals(Stack.EMPTY, player.inventory().held());
        session.tracking.collectNearbyDrops();
        assertEquals(1, storage.drops().size());
        for (int i = 0; i < 30; i++) storage.tickBlocks();
        var landed = storage.drops().getFirst();
        player.updateInput(landed.x(), landed.y() + BedrockProtocol.PLAYER_POSITION_OFFSET, landed.z(),
                0, 0, 0, true, 2);
        Thread.sleep(Math.max(0L, landed.pickupAt() - System.currentTimeMillis()) + 10L);
        session.tracking.collectNearbyDrops();
        session.tracking.collectNearbyDrops();
        assertTrue(storage.drops().isEmpty());
        assertEquals(stone, player.inventory().held());
    }

    private void writeStack(ByteBuf output, Stack stack) {
        var wire = item(stack);
        output.writeShortLE(wire.itemId()).writeShortLE(wire.count());
        BedrockBinary.writeUnsignedVarInt(output, wire.metadata());
        output.writeBoolean(false);
        BedrockBinary.writeUnsignedVarInt(output, wire.blockRuntimeId());
        output.writeByte(0);
    }

    @Test
    void watchingClientReceivesSpawnMotionAndGroundedLanding() {
        var view = session.chunks.chunkView;
        view.update(0, 0, 1, 0, 1);
        view.markSent(view.next());
        storage.listen(session.tracking.storageListener);
        transport.sent.clear();
        storage.drop(stone, 8.5F, 64.25F, 8.5F);
        transport.drain();
        var initial = storage.drops().getFirst();
        assertEquals(1, transport.sent.size());
        assertTrue(initial.velocityY() > 0);
        assertArrayEquals(BedrockBatch.encode(new BedrockInventory.AddItem(initial.id(), item(stone),
                initial.x(), initial.y(), initial.z(), 0, 0.2F, 0), true), transport.sent.getFirst());
        assertFalse(java.util.Arrays.equals(transport.sent.getFirst(), BedrockBatch.encode(
                new BedrockInventory.AddItem(initial.id(), item(stone), initial.x(), initial.y(), initial.z()), true)));
        float peak = initial.y();
        for (int i = 0; i < 30; i++) {
            storage.tickBlocks();
            transport.drain();
            peak = Math.max(peak, storage.drops().getFirst().y());
        }
        assertTrue(peak > initial.y());
        assertTrue(transport.sent.size() > 3);
        assertArrayEquals(BedrockBatch.encode(new MoveActorAbsolutePacket(initial.id(), 8.5F, 64, 8.5F, 0, true),
                true), transport.sent.getLast());
    }

    @Test
    void rejectsUnbalancedDrop() {
        drop(BedrockInventory.PLAYER_INVENTORY, 12, 1);
        assertTrue(storage.drops().isEmpty());
        assertEquals(stone, player.inventory().held());
    }
}
