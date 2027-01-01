package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.ItemBuilder;
import com.jaiden.steorra.api.world.BlockBreakProgress;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.gameplay.MobManager;
import com.jaiden.steorra.core.gameplay.MobSpecies;
import com.jaiden.steorra.core.gameplay.PlayerBlockBreakProcessor;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAuthInputPacket;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GameplayTimingTest {
    private static World world() {
        return new World(WorldSettings.overworld("timing", 1L, 1, new BlockPosition(8, 64, 8)),
                BedrockVanillaBlockData.load().blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
    }

    @Test
    void latencyReportsStallsWithoutConfusingOldOrMissingRepliesWithZeroPing() {
        var monitor = new ClientLatency();
        long ms = 1_000_000L;
        var first = monitor.probe(0);
        monitor.input(0);
        assertNull(monitor.probe(500 * ms));
        assertNull(monitor.probe(1000 * ms));
        monitor.reply(first.timestamp() + 1, 1100 * ms);
        assertTrue(monitor.summary(1100 * ms).contains("Waiting 1100 ms"));
        monitor.input(1200 * ms);
        monitor.reply(first.timestamp(), 1300 * ms);
        monitor.reply(first.timestamp(), 1500 * ms);
        var second = monitor.probe(2000 * ms);
        var third = monitor.probe(6000 * ms);
        monitor.reply(second.timestamp(), 6100 * ms);
        monitor.reply(third.timestamp(), 6150 * ms);
        String summary = monitor.summary(6200 * ms);
        assertTrue(summary.contains("Echo peak 1300 ms"));
        assertTrue(summary.contains("Input gap peak 1200 ms"));
        assertTrue(summary.contains("Unanswered 1"));
        assertTrue(monitor.summary(12000 * ms).contains("Echo peak 150 ms"));
        monitor.reset();
        assertTrue(monitor.summary(12000 * ms).contains("Echo peak n/a"));
    }

    @Test
    void fightMetricsExpireAfterTenSeconds() {
        var counters = new GameplayMetrics();
        long start = 50_000_000_000L;
        for (var event : GameplayMetrics.Event.values()) counters.record(event, start, 32_000_000L);
        String summary = counters.summary(start + 9_000_000_000L);
        for (String label : List.of("Hits", "Cooldown", "Immune", "Reach/sight", "Late", "Cancelled", "Corrections"))
            assertTrue(summary.contains(label + " 1"));
        assertTrue(summary.contains("32 ms"));
        assertTrue(counters.summary(start + 10_000_000_000L).contains("Hits 0"));
        counters.record(GameplayMetrics.Event.HIT, start + 10_000_000_000L, 1_000_000L);
        assertTrue(counters.summary(start + 10_000_000_000L).contains("peak 1 ms"));
    }

    @Test
    void onlyAcceptedMovementConsumesSpeedBudget() {
        var budget = new MovementBudget();
        for (int i = 0; i < 30; i++) assertTrue(budget.allow(1, 1, 0, true, 1));
        budget.consume(10, 4, 0);
        assertFalse(budget.allow(0.1, 0, 0, true, 1));
        assertFalse(budget.allow(0, 0.1, 0, true, 1));
        assertTrue(budget.allow(0.6, 0.5, 0, true, 50_000_001));
        budget.reset();
        assertTrue(budget.allow(10, 4, 0, true, 50_000_001));
    }

    @Test
    void failedMobHitDoesNotExtendTheSwingCooldown() {
        var swings = new SessionCombat.SwingCooldown();
        long start = 1_000_000_000L;
        long interval = 350_000_000L;
        assertTrue(swings.begin(start, interval));
        assertTrue(swings.reserve(start, interval));
        swings.finish(start, true);
        assertFalse(swings.begin(start + 300_000_000L, interval));
        assertTrue(swings.begin(start + 400_000_000L, interval));
        assertFalse(swings.begin(start + 410_000_000L, interval));
        assertTrue(swings.begin(start + 500_000_000L, interval));
        assertTrue(swings.reserve(start + 500_000_000L, interval));
        swings.finish(start + 500_000_000L, true);
        assertFalse(swings.begin(start + 600_000_000L, interval));
    }

    @Test
    void nearBoundaryClicksWaitOnlyForRemainingImmunity() {
        long ms = 1_000_000L;
        assertEquals(0, SessionCombat.hitDelay(0, 490 * ms, 500 * ms));
        assertEquals(0, SessionCombat.hitDelay(100 * ms, 574 * ms, 500 * ms));
        assertEquals(25 * ms, SessionCombat.hitDelay(100 * ms, 575 * ms, 500 * ms));
        assertEquals(ms, SessionCombat.hitDelay(100 * ms, 599 * ms, 500 * ms));
        assertEquals(0, SessionCombat.hitDelay(100 * ms, 600 * ms, 500 * ms));
    }

    @Test
    void immuneHitDoesNotBlockNextEligiblePvpHitOrAllowParallelHits() {
        var swings = new SessionCombat.SwingCooldown();
        long ms = 1_000_000L;
        long interval = 350 * ms;
        assertTrue(swings.begin(1000 * ms, interval));
        assertTrue(swings.reserve(1000 * ms, interval));
        swings.finish(1000 * ms, true);
        assertFalse(swings.begin(1300 * ms, interval));
        assertTrue(swings.begin(1400 * ms, interval));
        assertFalse(swings.begin(1410 * ms, interval));
        assertTrue(swings.begin(1500 * ms, interval));
        assertTrue(swings.reserve(1500 * ms, interval));
        assertFalse(swings.reserve(1501 * ms, interval));
        swings.finish(1500 * ms, true);
        assertFalse(swings.reserve(1499 * ms, interval));
        assertFalse(swings.reserve(1550 * ms, interval));
        assertTrue(swings.reserve(1850 * ms, interval));
        swings.finish(1850 * ms, false);
        assertTrue(swings.reserve(1900 * ms, interval));
    }

    @Test
    void animalUpdatesAreSmootherAtTheSameWalkingSpeed() {
        try (var world = world()) {
            var stone = world.blockStates().type("minecraft:stone").defaultState();
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) world.setBlockState(x, 63, z, stone);
            var mobs = new MobManager();
            assertTrue(mobs.spawnCow(world, 4.5F, 64, 8.5F));
            var goal = new MobManager.SpawnPoint(world, 11.5F, 64, 8.5F);
            var targets = List.of(new MobManager.FollowTarget(goal, MobSpecies.COW.foodId()));
            for (int t = 0; t < 20; t += MobManager.UPDATE_INTERVAL) {
                assertTrue(mobs.tick(mob -> true, targets));
                assertEquals(4.5 + (t + MobManager.UPDATE_INTERVAL) * 0.08, mobs.snapshot().getFirst().x(), 0.001);
            }
        }
    }

    @Test
    void advertisedMiningTimeMatchesEfficiencyAndChangesUnderwater() {
        try (var world = world()) {
            var actor = new SteorraPlayer(UUID.randomUUID(), "Test", "", new InetSocketAddress("127.0.0.1", 19132), 1, 1, world);
            actor.updateInput(8.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 8.5F, 0, 0, 0, true, 1);
            var tool = ItemBuilder.of("minecraft:iron_pickaxe").enchant("minecraft:efficiency", 1).build();
            var processor = new PlayerBlockBreakProcessor();
            processor.setMiningTool(world, ItemRegistry.MATERIALS.get(tool.materialIndex()).miningTool(), tool);
            world.setBlockState(9, 64, 8, world.blockStates().type("minecraft:stone").defaultState());
            var events = new ArrayList<BlockBreakProgress>();
            world.addBlockBreakProgressListener(events::add);
            var start = new PlayerAuthInputPacket.BlockAction(0, new BedrockBinary.BlockPosition(9, 64, 8), 1);
            processor.handle(actor, input(1, List.of(start)));
            assertEquals(4, events.getFirst().ticksToBreak());
            world.setBlockState(8, 65, 8, world.blockStates().type("minecraft:water").defaultState());
            processor.handle(actor, input(2, List.of()));
            assertEquals(BlockBreakProgress.Phase.SPEED, events.getLast().phase());
            assertEquals(19, events.getLast().ticksToBreak());
        }
    }

    private static PlayerAuthInputPacket input(long tick, List<PlayerAuthInputPacket.BlockAction> actions) {
        return new PlayerAuthInputPacket(0, 0, 8.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 8.5F,
                0, 0, 0, List.of(), 1, 0, 0, 0, 0, tick, 0, 0, 0, actions, null, null,
                0, 0, 0, 0, 1, 0, 0, null, null);
    }
}
