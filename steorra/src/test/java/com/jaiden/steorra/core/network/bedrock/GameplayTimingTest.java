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
    void failedMobHitDoesNotExtendTheSwingCooldown() {
        var swings = new SessionCombat.SwingCooldown();
        long start = 1_000_000_000L;
        long interval = 350_000_000L;
        assertTrue(swings.begin(start, interval, true));
        swings.landed(start);
        assertFalse(swings.begin(start + 300_000_000L, interval, true));
        assertTrue(swings.begin(start + 400_000_000L, interval, true));
        assertFalse(swings.begin(start + 410_000_000L, interval, true));
        assertTrue(swings.begin(start + 500_000_000L, interval, true));
        swings.landed(start + 500_000_000L);
        assertFalse(swings.begin(start + 600_000_000L, interval, false));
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
