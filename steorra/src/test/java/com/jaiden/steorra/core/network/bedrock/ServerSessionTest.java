package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.NativeItemRegistry;
import com.jaiden.steorra.api.command.CommandSender;
import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.core.network.NetworkCommands;
import com.jaiden.steorra.api.event.EventListener;
import com.jaiden.steorra.api.event.PlayerLoginEvent;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.TimingsProfiler;
import com.jaiden.steorra.core.player.OperatorStore;
import com.jaiden.steorra.core.network.bedrock.auth.LoginFixture;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAuthInputPacket;
import com.jaiden.steorra.core.network.bedrock.packet.TextPacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.DatagramSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class ServerSessionTest {
    @Test
    void isolatedServerLifecycle(@TempDir Path work) throws Exception {
        runServer(work, Boolean.getBoolean("steorra.soak") ? "soak" : "quick");
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "steorra.load", matches = "true")
    void simultaneousPlayers(@TempDir Path work) throws Exception {
        runServer(work, "load");
    }

    private static void runServer(Path work, String mode) throws Exception {
        var log = work.resolve("session.log");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var args = work.resolve("java.args");
        Files.writeString(args, "-cp \"" + classpath.replace("\\", "/") + "\"");
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "@" + args, ServerSessionTest.class.getName(), mode)
                .directory(work.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(180, TimeUnit.SECONDS), "Server session test timed out");
            String output = Files.readString(log);
            assertEquals(0, process.exitValue(), output.substring(Math.max(0, output.length() - 4000)));
            output.lines().filter(line -> line.startsWith("Load ")).forEach(System.out::println);
            assertTrue(output.contains("Session checks complete"), output);
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
    }

    public static void main(String[] args) throws Exception {
        boolean soak = args[0].equals("soak");
        boolean baseline = args[0].equals("baseline");
        boolean load = baseline || args[0].equals("load");
        String names = java.util.stream.IntStream.range(0, 100).mapToObj(i -> "Load" + i)
                .collect(java.util.stream.Collectors.joining(", "));
        try (var socket = new DatagramSocket(0)) {
            Files.writeString(Path.of("steorra.yml"), """
                    view-distance: 4
                    raknet-port: %d
                    nethernet:
                      enabled: %s
                      webrtc-port: %d
                    network:
                      max-players: %d
                      queue-timeout-seconds: %d
                      whitelist-enabled: true
                      whitelist: [%s]
                    world:
                      generator: %s
                      seed: 45
                      persistent: false
                    """.formatted(socket.getLocalPort(), Boolean.getBoolean("steorra.nethernet"),
                            socket.getLocalPort() - 1, load ? 100 : 1, soak ? 2 : 15,
                            load ? names : "Tester, Second", baseline ? "overworld" : "flat"), java.nio.file.StandardOpenOption.CREATE_NEW);
        }
        NativeItemRegistry.global().register("test:session", "minecraft:stone", 64);
        var server = new Server();
        server.start(new String[0]);
        try {
            var fixture = new LoginFixture();
            if (load) {
                if (baseline) measureTerrain(server);
                exercisePlayers(server, fixture, baseline);
                System.out.println("Session checks complete");
                return;
            }
            if (soak) {
                long tick = server.getTickCount();
                Thread.sleep(60_000);
                assertTrue(server.getTickCount() > tick);
            }
            checkAdmission(server, fixture);
            var pack = server.getNativeItemPack();
            int retained = server.getDefaultWorld().retainedChunkCount();
            try (var refused = new Client(fixture, false)) {
                int sent = refused.transport.sent.size();
                byte response = BedrockProtocol.RESOURCE_PACK_CLIENT_RESPONSE_PACKET;
                refused.session.handleBatch(new byte[]{(byte) BedrockProtocol.COMPRESSION_HEADER_NONE,
                        3, response, 0, 0, 3, response, 2, 0, 3, response, 3, 0});
                assertTrue(refused.transport.closed);
                assertEquals(sent, refused.transport.sent.size());
            }
            try (var interrupted = new Client(fixture, false)) {
                assertThrows(IllegalArgumentException.class, () -> interrupted.respond(3));
                interrupted.request(pack);
            }
            EventListener<PlayerLoginEvent> deny = event -> event.deny("Login cancelled by plugin");
            server.getEventBus().register(PlayerLoginEvent.class, deny);
            try (var denied = new Client(fixture, false)) {
                denied.join();
                denied.awaitClose();
                assertEquals("Login cancelled by plugin", denied.transport.reason);
            } finally {
                server.getEventBus().unregister(PlayerLoginEvent.class, deny);
            }
            assertEquals(0, server.getPlayerManager().onlineCount());
            var events = new ArrayList<BedrockSessionEvent>();
            server.getEventBus().register(BedrockSessionEvent.class, events::add);
            float savedX;
            try (var first = new Client(fixture, false)) {
                assertThrows(IllegalArgumentException.class, () -> first.requestChunk(pack, 0));
                first.download(pack);
                first.join();
                first.spawn();
                savedX = first.session.player.x();
                assertEquals(List.of(BedrockSessionEvent.Stage.PACKS, BedrockSessionEvent.Stage.ADMITTED,
                        BedrockSessionEvent.Stage.PLAYING), events.stream().map(BedrockSessionEvent::stage).toList());
                var diagnostics = new CommandManager();
                NetworkCommands.register(server, diagnostics);
                checkCommands(server, diagnostics, first);
                var identity = first.session.identity();
                var commands = server.getCommandManager();
                assertTrue(command(commands, "op Tester", null, true).contains("now an operator"));
                assertTrue(server.getOperatorStore().isOperator(identity));
                assertTrue(new OperatorStore(Path.of("data/operators.tsv")).isOperator(identity));
                assertTrue(command(commands, "deop Tester", null, true).contains("no longer an operator"));
                assertFalse(server.getOperatorStore().isOperator(identity));
                assertFalse(new OperatorStore(Path.of("data/operators.tsv")).isOperator(identity));
                checkInputLimits(server, first);
                try (var duplicate = new Client(fixture, false)) {
                    duplicate.join();
                    duplicate.awaitClose();
                    assertEquals("Already connected or queued.", duplicate.transport.reason);
                }
                try (var cancelled = new Client(fixture, true)) {
                    cancelled.join();
                    assertEquals(BedrockSession.State.QUEUED, cancelled.session.state());
                    cancelled.session.checkLogin();
                    assertEquals(1, events.stream().filter(e -> e.stage() == BedrockSessionEvent.Stage.QUEUED
                            && e.queuePosition() == 1).count());
                    assertTrue(command(diagnostics, "network Second", null, true).contains("Queue #1"));
                }
                if (soak) {
                    try (var expired = new Client(fixture, true)) {
                        expired.join();
                        assertEquals(BedrockSession.State.QUEUED, expired.session.state());
                        Thread.sleep(2100);
                        expired.session.checkLogin();
                        expired.awaitClose();
                        assertEquals("Login queue expired. Please reconnect.", expired.transport.reason);
                    }
                }
                assertEquals(1, server.getPlayerManager().onlineCount());
                try (var waiting = new Client(fixture, true)) {
                    waiting.join();
                    assertEquals(BedrockSession.State.QUEUED, waiting.session.state());
                    first.disconnect();
                    waiting.session.checkLogin();
                    waiting.startTerrain();
                }
            }
            assertReleased(server, retained);
            try (var active = new Client(fixture, false); var queued = new Client(fixture, true)) {
                active.join();
                active.await(BedrockSession.State.AWAITING_START_GAME);
                assertEquals(savedX, active.session.player.x(), 0.001F);
                assertFalse(server.getOperatorStore().isOperator(active.session.identity()));
                queued.join();
                assertEquals(BedrockSession.State.QUEUED, queued.session.state());
                var rules = server.accessRules();
                rules.set("ban.xuid:456", "test restriction");
                try {
                    active.disconnect();
                    queued.session.checkLogin();
                    queued.awaitClose();
                    assertEquals("Banned: test restriction", queued.transport.reason);
                } finally {
                    rules.set("ban.xuid:456", null);
                }
            }
            assertReleased(server, retained);
            for (int i = 0; i < (soak ? 20 : 1); i++) {
                try (var client = new Client(fixture, false)) {
                    client.join();
                    client.spawn();
                }
                assertReleased(server, retained);
            }
            try (var active = new Client(fixture, false); var queued = new Client(fixture, true)) {
                active.join();
                active.spawn();
                queued.join();
                var drained = java.util.concurrent.CompletableFuture.runAsync(server.networkPolicy()::drain);
                for (var client : List.of(active, queued)) {
                    client.awaitClose();
                    assertEquals("Server stopping", client.transport.reason);
                    client.disconnect();
                }
                drained.get(3, TimeUnit.SECONDS);
                assertTrue(server.networkPolicy().summary().draining());
                assertEquals(0, server.networkPolicy().summary().connections());
                assertEquals(0, server.networkPolicy().summary().active());
                assertEquals(0, server.networkPolicy().summary().queued());
            }
            assertReleased(server, retained);
            assertEquals(events.stream().filter(e -> e.stage() == BedrockSessionEvent.Stage.PACKS).count(),
                    events.stream().filter(e -> e.stage() == BedrockSessionEvent.Stage.CLOSED).count());
            System.out.println("Session checks complete");
        } finally {
            server.stop();
        }
    }

    private static String command(CommandManager diagnostics, String text, java.util.UUID player, boolean admin) {
        var messages = new ArrayList<String>();
        diagnostics.executeCommand(new CommandSender() {
            @Override public java.util.UUID playerId() { return player; }
            @Override public void sendMessage(String message) { messages.add(message); }
            @Override public boolean hasPermission(String permission) {
                return admin || permission.equals("steorra.command.ping");
            }
        }, text);
        return String.join(" ", messages);
    }

    private static void checkInputLimits(Server server, Client client) throws Exception {
        var chats = new java.util.concurrent.atomic.AtomicInteger();
        var commands = new java.util.concurrent.atomic.AtomicInteger();
        EventListener<com.jaiden.steorra.api.event.PlayerChatEvent> chat = event -> chats.incrementAndGet();
        EventListener<com.jaiden.steorra.api.event.PlayerCommandEvent> command = event -> {
            commands.incrementAndGet();
            event.setCancelled(true);
        };
        var bus = server.getEventBus();
        bus.register(com.jaiden.steorra.api.event.PlayerChatEvent.class, chat);
        bus.register(com.jaiden.steorra.api.event.PlayerCommandEvent.class, command);
        try {
            client.session.handleText(TextPacket.chat("Tester", "a".repeat(257), ""));
            assertEquals(0, chats.get());
            for (int i = 0; i < 16; i++) {
                client.session.handleText(TextPacket.chat("Tester", "a".repeat(256), ""));
                client.session.handleText(TextPacket.chat("Tester", "/ping", ""));
                client.session.handleCommand("ping", true);
            }
            server.getScheduler().submitSyncTask(() -> {}).get(5, TimeUnit.SECONDS);
            assertEquals(5, chats.get());
            assertEquals(5, commands.get());
        } finally {
            bus.unregister(com.jaiden.steorra.api.event.PlayerChatEvent.class, chat);
            bus.unregister(com.jaiden.steorra.api.event.PlayerCommandEvent.class, command);
        }
    }

    private static void checkCommands(Server server, CommandManager diagnostics, Client client) {
        var id = client.session.identity().identity();
        assertTrue(command(diagnostics, "ping", id, false).contains("Echo peak"));
        assertTrue(command(diagnostics, "network", id, false).contains("permission"));
        String report = command(diagnostics, "network", null, true);
        assertTrue(report.contains("Slots 1/1"), report);
        assertTrue(report.contains("Requested 2"), report);
        assertTrue(report.contains("Refused 1"), report);
        assertTrue(report.contains("Sent " + server.getNativeItemPack().size() + " B"), report);
        assertTrue(command(diagnostics, "network Tester", null, true).contains("KiB/s"));
        assertTrue(command(diagnostics, "network Missing", null, true).contains("offline"));
        assertTrue(client.session.traffic().receivedBytes() > 0);
        assertTrue(client.session.traffic().sentBytes() > 0);
    }

    private static void checkAdmission(Server server, LoginFixture fixture) throws Exception {
        assertEquals(2259, BedrockProtocol.PROTOCOL_VERSION);
        assertEquals("1.26.70", BedrockProtocol.MINECRAFT_VERSION);
        for (int version : new int[]{2258, 2260}) {
            var transport = new TransportAuthenticationTest.Transport(true);
            var session = new BedrockSession(transport, fixture.service);
            try {
                session.handleBatch(new byte[]{6, (byte) BedrockProtocol.REQUEST_NETWORK_SETTINGS_PACKET, 1,
                        0, 0, (byte) (version >>> 8), (byte) version});
                transport.tasks.remove().run();
                assertTrue(transport.closed);
                assertEquals("Unsupported Bedrock protocol " + version, transport.reason);
                assertFalse(transport.sent.isEmpty());
            } finally {
                session.close();
            }
        }
        var denied = new TransportAuthenticationTest.Transport(true);
        var session = new BedrockSession(denied, fixture.service);
        try {
            var login = fixture.online("RS256", Map.of("xid", "789", "xname", "Unlisted", "sub", "guest"));
            TransportAuthenticationTest.login(session, denied, login);
            while (!denied.closed && !denied.tasks.isEmpty()) denied.tasks.remove().run();
            assertTrue(denied.closed);
            assertEquals("You are not on the server whitelist.", denied.reason);
            assertEquals(0, server.getPlayerManager().onlineCount());
        } finally {
            session.close();
        }
    }

    private static void measureTerrain(Server server) throws Exception {
        var world = server.getDefaultWorld();
        TimingsProfiler.startSampling();
        for (boolean cached : new boolean[]{false, true}) {
            var work = new java.util.concurrent.atomic.AtomicLong();
            var sample = new java.util.concurrent.atomic.AtomicLong();
            for (int row = 0; row < 12; row++) {
                int z = 100 + row;
                server.getScheduler().submitSyncTask(() -> {
                    long start = System.nanoTime();
                    for (int x = 100; x < 112; x++) {
                        assertEquals(cached, world.loadedChunk(x, z).isPresent());
                        world.chunk(x, z);
                    }
                    work.addAndGet(System.nanoTime() - start);
                    sample.set(TimingsProfiler.getTickSamples());
                }).get(10, TimeUnit.SECONDS);
                // Scheduler completion precedes TickEngine.recordTick. Keep each row in its own sample.
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (TimingsProfiler.getTickSamples() <= sample.get()) {
                    assertTrue(System.nanoTime() < deadline, "Missing terrain tick");
                    Thread.sleep(1);
                }
            }
            double seconds = work.get() / 1e9;
            System.out.printf(Locale.ROOT, "Route cached=%s chunks/s=%.2f%n", cached, 144 / seconds);
            System.out.println(TimingsProfiler.buildPlainReport().lines()
                    .filter(line -> line.contains("p95")).findFirst().orElseThrow());
            TimingsProfiler.reset();
        }
    }

    private static void exercisePlayers(Server server, LoginFixture fixture, boolean baseline) throws Exception {
        int retained = server.getDefaultWorld().retainedChunkCount();
        var clients = new ArrayList<Client>();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int count : new int[]{10, 25, 50, 100}) {
                if (!clients.isEmpty()) TimeUnit.SECONDS.sleep(4);
                if (baseline) TimingsProfiler.reset();
                var spawns = new ArrayList<Long>();
                while (clients.size() < count) {
                    long joined = System.nanoTime();
                    int i = clients.size();
                    var client = new Client(fixture, Map.of("xid", Integer.toString(1000 + i),
                            "xname", "Load" + i, "sub", "load" + i));
                    clients.add(client);
                    client.join();
                    client.spawn();
                    spawns.add(System.nanoTime() - joined);
                }
                assertEquals(count, server.getPlayerManager().onlineCount());
                assertEquals(count, server.getBedrockPlayers().snapshot().size());
                assertEquals(count, server.networkPolicy().summary().active());
                assertEquals(0, server.networkPolicy().summary().queued());
                var samples = new ArrayList<Long>();
                var before = server.networkPolicy().traffic.snapshot(System.nanoTime());
                long start = System.nanoTime();
                for (int round = 0; round < 5; round++) {
                    int tick = count * 10 + round;
                    var jobs = clients.stream().map(client -> workers.submit(() -> {
                        long began = System.nanoTime();
                        client.exercise(tick);
                        return System.nanoTime() - began;
                    })).toList();
                    for (var job : jobs) samples.add(job.get(15, TimeUnit.SECONDS));
                }
                long elapsed = System.nanoTime() - start;
                var after = server.networkPolicy().traffic.snapshot(System.nanoTime());
                samples.sort(Long::compareTo);
                if (baseline) {
                    spawns.sort(Long::compare);
                    int disconnected = (int) clients.stream().filter(client -> client.transport.closed).count();
                    System.gc();
                    System.out.printf(Locale.ROOT, "Tier %d spawn-p95-ms=%.2f disconnected=%d%n",
                            count, spawns.get(Math.ceilDiv(spawns.size() * 95, 100) - 1) / 1e6, disconnected);
                    assertEquals(0, disconnected);
                    System.out.println(TimingsProfiler.buildPlainReport().lines()
                            .filter(line -> line.contains("p95")).findFirst().orElseThrow());
                    TimingsProfiler.reset();
                }
                long heap = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
                System.out.printf(Locale.ROOT,
                        "Load %d players, %d samples, %.1f actions/s, p50 %.2f ms, p95 %.2f ms, in %d B, out %d B, heap %d MiB%n",
                        count, samples.size(), samples.size() * 1e9 / elapsed,
                        samples.get((samples.size() - 1) / 2) / 1e6,
                        samples.get((int) Math.ceil(samples.size() * 0.95) - 1) / 1e6,
                        after.receivedBytes() - before.receivedBytes(), after.sentBytes() - before.sentBytes(), heap >> 20);
            }
        } finally {
            clients.forEach(Client::close);
        }
        assertReleased(server, retained);
        assertEquals(0, server.networkPolicy().summary().active());
        assertEquals(0, server.networkPolicy().summary().connections());
    }

    private static void assertReleased(Server server, int retained) {
        assertEquals(0, server.getPlayerManager().onlineCount());
        assertTrue(server.getBedrockPlayers().snapshot().isEmpty());
        assertEquals(retained, server.getDefaultWorld().retainedChunkCount());
    }

    private static final class Client implements AutoCloseable {
        final TransportAuthenticationTest.Transport transport = new TransportAuthenticationTest.Transport(true);
        final BedrockSession session;
        boolean disposed;

        Client(LoginFixture fixture, boolean second) throws Exception {
            this(fixture, second ? Map.of("xid", "456", "xname", "Second", "sub", "second") : Map.of());
        }

        Client(LoginFixture fixture, Map<String, Object> claims) throws Exception {
            var login = fixture.online("RS256", claims);
            session = new BedrockSession(transport, fixture.service);
            TransportAuthenticationTest.login(session, transport, login);
            assertEquals(BedrockSession.State.RESOURCE_PACKS, session.state(), transport.reason);
        }

        void send(int id, Consumer<ByteBuf> writer) {
            var packet = Unpooled.buffer();
            var batch = Unpooled.buffer();
            try {
                BedrockBinary.writeUnsignedVarInt(packet, id);
                writer.accept(packet);
                BedrockBinary.writeUnsignedVarInt(batch, packet.readableBytes());
                batch.writeBytes(packet);
                var compressed = BedrockCompression.compressZlib(ByteBufUtil.getBytes(batch));
                batch.clear().writeByte(BedrockProtocol.COMPRESSION_HEADER_ZLIB).writeBytes(compressed);
                session.handleBatch(ByteBufUtil.getBytes(batch));
            } finally {
                packet.release();
                batch.release();
            }
        }

        void respond(int status) {
            send(BedrockProtocol.RESOURCE_PACK_CLIENT_RESPONSE_PACKET, b -> b.writeByte(status).writeByte(0));
        }

        void request(NativeItemPack pack) {
            send(BedrockProtocol.RESOURCE_PACK_CLIENT_RESPONSE_PACKET, b -> {
                b.writeByte(1).writeByte(0).writeByte(1);
                BedrockBinary.writeString(b, pack.id() + "_" + pack.version());
            });
        }

        void requestChunk(NativeItemPack pack, int index) {
            send(0x54, b -> {
                BedrockBinary.writeString(b, pack.id().toString());
                b.writeIntLE(index);
            });
        }

        void download(NativeItemPack pack) {
            request(pack);
            for (int i = 0; i < pack.chunkCount(); i++) {
                requestChunk(pack, i);
                byte[] batch = transport.sent.getLast();
                byte[] bytes = Arrays.copyOfRange(batch, 1, batch.length);
                if (batch[0] == BedrockProtocol.COMPRESSION_HEADER_ZLIB) bytes = BedrockCompression.decompressZlib(bytes);
                var b = Unpooled.wrappedBuffer(bytes);
                try {
                    assertEquals(BedrockBinary.readUnsignedVarInt(b), b.readableBytes());
                    assertEquals(0x53, BedrockBinary.readUnsignedVarInt(b));
                    assertEquals(pack.id().toString(), BedrockBinary.readString(b, 128));
                    assertEquals(i, b.readIntLE());
                    assertEquals((long) i * NativeItemPack.CHUNK_SIZE, b.readLongLE());
                    assertEquals(BedrockBinary.readUnsignedVarInt(b), b.readableBytes());
                    assertArrayEquals(pack.chunk(i), ByteBufUtil.getBytes(b));
                } finally {
                    b.release();
                }
            }
        }

        void join() {
            respond(2);
            respond(3);
        }

        void startTerrain() throws Exception {
            await(BedrockSession.State.AWAITING_START_GAME);
            transport.writable = false;
            send(BedrockProtocol.REQUEST_CHUNK_RADIUS_PACKET, b -> b.writeByte(4).writeByte(2));
            assertEquals(BedrockSession.State.AWAITING_START_GAME, session.state());
            assertNotNull(session.currentWorld);
        }

        void spawn() throws Exception {
            startTerrain();
            transport.writable = true;
            await(BedrockSession.State.PLAY);
            send(BedrockProtocol.SET_LOCAL_PLAYER_AS_INITIALIZED_PACKET,
                    b -> BedrockBinary.writeUnsignedVarLong(b, session.player.entityRuntimeId()));
            assertTrue(session.player.initialized());
            exercise(1);
        }

        void exercise(int tick) throws Exception {
            var player = session.player;
            float x = player.x() + 0.1F;
            var input = new PlayerAuthInputPacket(0, 0, x, player.y(), player.z(), 0, 0, 0, List.of(),
                    1, 0, 0, 0, 0, tick, 0.1F, 0, 0, List.of(), null, null, 0, 0, 0, 0, 1, 0, 0, null, null);
            session.handleBatch(BedrockBatch.encode(input, true));
            assertEquals(x, player.x(), 0.001F);
            var chat = TextPacket.chat(player.username(), "session check " + tick, "");
            byte[] echo = BedrockBatch.encode(chat, true);
            transport.sent.clear();
            session.handleBatch(echo);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (transport.sent.stream().noneMatch(bytes -> Arrays.equals(bytes, echo))) {
                assertTrue(System.nanoTime() < deadline, "Missing chat echo");
                var task = transport.tasks.poll(100, TimeUnit.MILLISECONDS);
                if (task != null) task.run();
            }
        }

        void awaitClose() throws Exception {
            await(null);
            assertTrue(transport.closed);
        }

        void await(BedrockSession.State target) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (!transport.closed && session.state() != target && System.nanoTime() < deadline) {
                var task = transport.tasks.poll(100, TimeUnit.MILLISECONDS);
                if (task != null) task.run();
            }
            if (target != null) assertEquals(target, session.state(), transport.reason);
        }

        void disconnect() {
            if (disposed) return;
            disposed = true;
            transport.closed = true;
            session.close();
            assertNull(session.player);
            assertNull(session.currentWorld);
            assertTrue(session.chunks.preparingChunks.isEmpty());
            assertTrue(session.chunks.chunkView.positions().isEmpty());
        }

        @Override public void close() {
            disconnect();
        }
    }
}
