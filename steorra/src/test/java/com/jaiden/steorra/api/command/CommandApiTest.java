package com.jaiden.steorra.api.command;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static com.jaiden.steorra.api.command.CommandParameter.*;
import static com.jaiden.steorra.api.command.CommandParameter.Type.*;
import static org.junit.jupiter.api.Assertions.*;

class CommandApiTest {
    private final CommandManager commands = new CommandManager();
    private final List<String> messages = new ArrayList<>();
    private final CommandSender op = new CommandSender() {
        public void sendMessage(String message) { messages.add(message); }
        public boolean hasPermission(String permission) { return true; }
    };

    @Test
    void builtinsArePrivateAndAliasesUseSameNode() {
        commands.init();
        assertSame(commands.findCommand(op, "tp"), commands.findCommand(op, "teleport"));
        assertSame(commands.findCommand(op, "clear"), commands.findCommand(op, "ckear"));
        for (var label : List.of("tp", "teleport", "clear", "ckear")) {
            assertNull(commands.findCommand(messages::add, label));
            commands.executeCommand(messages::add, "/" + label + " @a");
            assertTrue(messages.getLast().contains("permission"));
        }
        var clear = commands.findCommand(op, "clear");
        assertTrue(clear.parse(op, "clear").isPresent());
        assertEquals(0, clear.parse(op, "clear", "@s", "stone", "-1", "0").orElseThrow().integer("maxCount", -1));
        assertTrue(clear.parse(op, "clear", "@a", "stone", "bad").isEmpty());
        commands.executeCommand(op, "/clear @a stone -1 -2");
        assertTrue(messages.getLast().contains("maxCount"));
    }

    @Test
    void pluginGetsTypedArgumentsAndCanUnregister() {
        var node = CommandNode.of("award", "Award points", "sample.award", List.of(
                new CommandOverload(required("name", PLAYER), optional("points", INTEGER))),
                ctx -> ctx.getSender().sendMessage(ctx.label() + " " + ctx.argument("name") + " " + ctx.integer("points", 1)), "aw");
        commands.register(node);
        commands.executeCommand(op, "/AW \"My Player\" 5");
        commands.executeCommand(op, "/award Steve");
        assertEquals(List.of("aw My Player 5", "award Steve 1"), messages);
        commands.executeCommand(op, "/aw Steve 5.4");
        assertTrue(messages.getLast().startsWith("Usage"));
        assertTrue(commands.unregister(node));
        assertNull(commands.findCommand(op, "aw"));
        assertThrows(IllegalArgumentException.class, () -> new CommandOverload(optional("x", FLOAT), required("y", FLOAT)));
    }

    @Test
    void positionsValidateAndUseLeftUpForwardAxes() {
        var origin = new CommandPosition(10, 60, 10);
        assertEquals(new CommandPosition(10, 62, 8), origin.resolve("~ ~2 ~-2", 0, 0));
        assertEquals(new CommandPosition(11, 62, 13), origin.resolve("^1 ^2 ^3", 0, 0));
        assertEquals(new CommandPosition(7, 60, 10), origin.resolve("^ ^ ^3", 90, 0));
        assertEquals(new CommandPosition(-1.5F, 64, 4.25F), origin.resolve("-2 64 4.25", 0, 0));
        var signature = new CommandOverload(required("pos", POSITION));
        assertNull(signature.match(new String[]{"^", "~", "^"}));
        assertNull(signature.match(new String[]{"1", "NaN", "2"}));
    }
}
