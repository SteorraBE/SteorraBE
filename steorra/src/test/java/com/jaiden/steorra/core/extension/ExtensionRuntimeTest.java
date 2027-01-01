package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.command.*;
import com.jaiden.steorra.api.event.*;
import com.jaiden.steorra.api.scheduler.Scheduler;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.*;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import com.jaiden.steorra.extension.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.jar.*;
import static org.junit.jupiter.api.Assertions.*;

public class ExtensionRuntimeTest {
    @TempDir Path folder;
    private final Scheduler scheduler = new Scheduler();
    private final EventBus bus = new EventBus();
    private final CommandManager commands = new CommandManager();
    private final PlayerManager players = new PlayerManager();
    private final ExtensionManager manager = new ExtensionManager(scheduler, bus, commands,
            new ExtensionBindings(players, new WorldManager(),
                    new com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker(),
                    new com.jaiden.steorra.api.item.ItemDropTables(), world -> null,
                    scope -> { throw new AssertionError("Unexpected world operation"); }));
    private static final List<String> calls = new ArrayList<>();

    @AfterEach void shutdown() {
        manager.disableAll();
        players.close();
        scheduler.shutdown();
        calls.clear();
    }

    public interface Greeting { String greet(); }

    public static class Provider implements Extension {
        public Activation define(Contributions plan) {
            plan.export(Greeting.class, () -> "hello");
            plan.permission("fixture.greet", true);
            plan.command("hello", "test", "fixture.greet", call -> call.reply().accept("ok"), "hi");
            plan.joined(p -> calls.add("joined"));
            plan.damage(d -> new Contributions.Verdict.Change(d.amount() / 2));
            plan.content().recipe("fixture:stone", "stone", 1, List.of("cobblestone"));
            return services -> {
                calls.add("provider");
                services.own(() -> calls.add("close provider"));
                services.use(Tasks.class).eachTick(() -> calls.add("tick"));
                services.use(Tasks.class).after(1, () -> calls.add("delayed"));
            };
        }
    }

    public static class Client implements Extension {
        public Activation define(Contributions plan) {
            return services -> {
                calls.add(services.from("Provider", Greeting.class).orElseThrow().greet());
                services.own(() -> calls.add("close client"));
            };
        }
    }

    public static class Broken implements Extension {
        public Activation define(Contributions plan) {
            plan.permission("broken.node", true);
            plan.command("broken", "", "", call -> {});
            return services -> {
                services.own(() -> calls.add("rollback"));
                throw new IllegalStateException("deliberate failure");
            };
        }
    }

    private void jar(String name, Class<?> type, String api, String dependency) throws Exception {
        try (var out = new JarOutputStream(Files.newOutputStream(folder.resolve(name + ".jar")))) {
            out.putNextEntry(new JarEntry("steorra.yml"));
            out.write(("id: " + name + "\nversion: '1'\nentry: " + type.getName() + "\napi-version: '"
                    + api + "'\ndependencies: [" + dependency + "]\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.closeEntry();
            String path = type.getName().replace('.', '/') + ".class";
            out.putNextEntry(new JarEntry(path));
            try (var input = type.getResourceAsStream("/" + path)) {
                Objects.requireNonNull(input).transferTo(out);
            }
        }
    }

    @Test void orderedServicesCommandsSignalsAndCleanup() throws Exception {
        jar("Client", Client.class, "2.0", "Provider");
        jar("Provider", Provider.class, "2.0", "");
        manager.init(folder.toFile());
        assertEquals(List.of("provider", "hello"), calls);
        assertTrue(manager.grantedByDefault("fixture.greet"));
        assertNotNull(CraftingRecipe.valueOf("fixture:stone"));
        assertNull(commands.findCommand(message -> {}, "hi"));
        commands.executeCommand(new CommandSender() {
            public boolean hasPermission(String node) { return manager.grantedByDefault(node); }
            public void sendMessage(String message) { calls.add(message); }
        }, "hi");
        var settings = WorldSettings.overworld("world", 1L, 1, new BlockPosition(0, 64, 0));
        try (var world = new World(settings, BedrockVanillaBlockData.load().blockStates(),
                new MemoryWorldProvider(), (context, chunk) -> {})) {
            var player = new SteorraPlayer(UUID.randomUUID(), "Tester", "123",
                    new InetSocketAddress(19132), 1, 1, world);
            var damage = new PlayerDamageEvent(player, 8, "fire");
            bus.call(new PlayerJoinEvent(player));
            bus.call(damage);
            assertEquals(4, damage.damage());
            manager.tickPlugins();
            manager.disableAll();
            manager.tickPlugins();
            scheduler.tick();
            bus.call(damage);
            assertEquals(4, damage.damage());
        }
        assertEquals(List.of("provider", "hello", "ok", "joined", "tick", "close client", "close provider"), calls);
        assertFalse(manager.grantedByDefault("fixture.greet"));
        assertTrue(commands.getCommands().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> CraftingRecipe.valueOf("fixture:stone"));
    }

    @Test void invalidGraphVersionAndFailedActivationDoNotPoisonHealthyExtensions() throws Exception {
        jar("Broken", Broken.class, "2.0", "");
        jar("Dependent", Client.class, "2.0", "Broken");
        jar("Cycle", Client.class, "2.0", "Cycle");
        jar("Old", Provider.class, "1.2", "");
        jar("Missing", Client.class, "2.0", "Unknown");
        jar("Provider", Provider.class, "2.0", "");
        manager.init(folder.toFile());
        assertEquals(List.of("rollback", "provider"), calls);
        assertEquals(1, manager.getPlugins().size());
        assertFalse(manager.grantedByDefault("broken.node"));
        assertNull(commands.findCommand(message -> {}, "broken"));
    }
}
