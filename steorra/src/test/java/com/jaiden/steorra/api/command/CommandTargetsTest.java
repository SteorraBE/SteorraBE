package com.jaiden.steorra.api.command;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CommandTargetsTest {
    private final List<String> messages = new ArrayList<>();
    private final CommandSender console = messages::add;
    private World world;
    private SteorraPlayer alice;
    private SteorraPlayer other;
    private CommandTargets targets;

    @BeforeEach
    void setup() {
        world = new World(WorldSettings.overworld("test", 1L, 1, new BlockPosition(8, 64, 8)),
                BedrockVanillaBlockData.load().blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
        var address = new InetSocketAddress("127.0.0.1", 19132);
        alice = new SteorraPlayer(UUID.randomUUID(), "Alice", "", address, 1, 1, world);
        other = new SteorraPlayer(UUID.randomUUID(), "Test User", "", address, 2, 2, world);
        alice.markInitialized();
        other.markInitialized();
        alice.updateInput(8.5F, 65.62F, 8.5F, 0, 0, 0, true, 1);
        other.updateInput(18.5F, 65.62F, 8.5F, 0, 0, 0, true, 1);
        targets = new CommandTargets(console, List.of(other, alice), world);
    }

    @AfterEach
    void close() {
        world.close();
    }

    @Test
    void invalidNamesNeverExpandToAllPlayers() {
        for (String input : List.of("@a[name=!]", "@a[name=]", "@a[name=!\"\"]", "@a[name=!\"  \"]",
                "@a[name=!\"Alice]", "@a[name=!Alice\"]", "@a[name=!!Alice]", "@a[name=!\"Alice\"extra]",
                "@a[name=!Alice][r=2]", "@a[name=!Alice m=0]", "@a[name=!Alice,NAME=Bob]")) {
            assertThrows(IllegalArgumentException.class, () -> targets.select(input), input);
        }
        assertEquals(List.of(other), targets.select("@a[name=!Alice]"));
        assertEquals(List.of(alice), targets.select("@a[name=!\"Test User\"]"));
    }

    @Test
    void dispatchKeepsSelectorAndFollowingArgumentSeparate() {
        var manager = new CommandManager();
        var selected = new ArrayList<SteorraPlayer>();
        var signature = new CommandOverload(CommandParameter.required("who", CommandParameter.Type.PLAYER),
                CommandParameter.required("item", CommandParameter.Type.STRING));
        manager.register(CommandNode.of("clear", "", "", List.of(signature), ctx -> {
            assertEquals("stone", ctx.argument("item"));
            selected.addAll(targets.select(ctx.argument("who")));
        }));
        manager.executeCommand(console, "/clear @a[name=\"Test User\", r=20] stone");
        assertEquals(List.of(other), selected);
        manager.executeCommand(console, "/clear \"Test User\" stone");
        assertEquals(List.of(other, other), selected);
        assertTrue(messages.isEmpty());
        selected.clear();
        manager.executeCommand(console, "/clear @a[name=!\"Alice] stone");
        manager.executeCommand(console, "/clear @a[name=!] stone");
        manager.executeCommand(console, "/clear @a[name=\"Test User\"]stone");
        assertTrue(selected.isEmpty());
        assertEquals(3, messages.size());
    }

    @Test
    void consoleUsesExplicitSpawnForDistanceAndCount() {
        assertSame(alice, targets.single("@p"));
        assertSame(other, targets.single("@a[c=-1]"));
        assertSame(alice, targets.single("@a[r=2]"));
        assertSame(other, targets.single("@p[x=18,z=8]"));
        assertThrows(IllegalArgumentException.class, () -> targets.select("@s"));
    }

    @Test
    void standaloneConsoleReportsMissingWorldOnlyForPositionalQueries() {
        var standalone = new CommandTargets(console, List.of(alice, other));
        assertEquals(List.of(alice, other), standalone.select("@a"));
        assertSame(other, standalone.single("test user"));
        var error = assertThrows(IllegalArgumentException.class, () -> standalone.select("@p"));
        assertTrue(error.getMessage().contains("world"));
        assertThrows(IllegalArgumentException.class, () -> standalone.select("@a[r=1]"));
    }

    @Test
    void invalidModeIsReportedEvenWhenNameMatchesNobody() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> targets.select("@a[name=Nobody,m=invalid]"));
        assertTrue(error.getMessage().contains("game mode"));
    }
}
