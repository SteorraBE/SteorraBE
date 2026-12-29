package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.*;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TeleportCommandTest {
    @Test
    void planPlayerCoordinatesRotationAndFacing() {
        var settings = WorldSettings.overworld("test", 1L, 1, new BlockPosition(8, 64, 8));
        try (var world = new World(settings, BedrockVanillaBlockData.load().blockStates(),
                new MemoryWorldProvider(), (context, chunk) -> {})) {
            var addr = new InetSocketAddress("127.0.0.1", 19132);
            var a = new SteorraPlayer(UUID.randomUUID(), "Alice", "", addr, 1, 1, world);
            var b = new SteorraPlayer(UUID.randomUUID(), "Bob", "", addr, 2, 2, world);
            a.markInitialized();
            b.markInitialized();
            b.updateInput(13.5F, 65.62F, 8.5F, 0, 0, 0, true, 1);
            var sender = new CommandSender() {
                public UUID playerId() { return a.uniqueId(); }
                public void sendMessage(String text) {}
            };
            var targets = new CommandTargets(sender, List.of(a, b));
            var cmd = new TeleportCommand();
            java.util.function.Function<String, List<TeleportCommand.Move>> plan = input ->
                    TeleportCommand.plan(cmd.parse(sender, "tp", input.split(" ")).orElseThrow(), targets);
            assertEquals(b.x(), plan.apply("Bob").getFirst().location().x());
            assertTrue(plan.apply("Bob true").getFirst().check());
            assertSame(b, plan.apply("Bob Alice").getFirst().actor());
            assertEquals(2, plan.apply("@a @s").size());
            var rot = plan.apply("1 64 2 90 15 true").getFirst();
            assertEquals(90, rot.location().yaw());
            assertEquals(15, rot.location().pitch());
            assertTrue(rot.check());
            assertEquals(64 + BedrockProtocol.PLAYER_POSITION_OFFSET, rot.location().y());
            assertEquals(-90, plan.apply("Bob 8 64 8 facing Bob").getFirst().location().yaw());
            assertEquals(a.y() + 5, plan.apply("@s ~ ~5 ~").getFirst().location().y(), 0.001);
            assertThrows(IllegalArgumentException.class, () -> plan.apply("@a"));
            assertThrows(IllegalArgumentException.class, () -> plan.apply("Bob Alice invalid"));
        }
    }
}
