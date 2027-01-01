package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.command.CommandSender;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import io.netty.buffer.Unpooled;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public class WorldBaseline implements CommandSender, BedrockTransport {
    final Server server;
    final UUID id;
    private final String username;

    WorldBaseline() {
        this(new Server(), UUID.fromString("11111111-1111-4111-8111-111111111111"), "Benchmark");
    }

    WorldBaseline(Server server, UUID id, String username) {
        this.server = server;
        this.id = id;
        this.username = username;
    }
    private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    BedrockSession session;
    private volatile CompletableFuture<String> response;
    private boolean closed;

    public static void main(String[] args) throws Exception {
        if (!Files.isRegularFile(Path.of(".isolated-benchmark")) || Files.exists(Path.of("worlds")))
            throw new IllegalStateException("Use the isolated benchmark runner");
        new WorldBaseline().run();
    }

    private void run() throws Exception {
        server.start(new String[0]);
        try {
            session = new BedrockSession(this);
            tick(this::connect);
            for (int i=0; i<45; i++) {
                String name = "bench" + i;
                int round = i;
                measure(round, "create", "mw create "+name+" flat "+(100+round), "Created ");
                tick(() -> {
                    var world = server.getWorldManager().world(name);
                    for (int x=0; x<4; x++)
                        world.setBlockState(x*16+4, 69, 4, world.blockState(0, 50, 0));
                });
                measure(round, "save", "mw save "+name, "Saved ");
                travel(round, name, "travel-first");
                travel(round, "world", "travel-return");
                travel(round, name, "travel-repeat");
                travel(round, "world", "travel-return");
            }
        } finally {
            try { tick(session::close); }
            finally { server.stop(); }
        }
    }

    void connect() {
        var packet = Unpooled.buffer();
        try {
            BedrockBinary.writeUnsignedVarInt(packet, BedrockProtocol.REQUEST_NETWORK_SETTINGS_PACKET);
            packet.writeInt(BedrockProtocol.PROTOCOL_VERSION);
            byte[] batch = new byte[packet.readableBytes()+1];
            batch[0] = (byte)packet.readableBytes();
            packet.readBytes(batch,1,batch.length-1);
            session.handleBatch(batch);
        } finally { packet.release(); }
        var identity = new BedrockIdentity(username, id, "", "", null, Map.of(), false);
        session.player = server.getPlayerManager().register(identity, remoteAddress(), server.getDefaultWorld());
        session.playerTracker = server.getBedrockPlayers();
        session.blockRuntimeIds = server.getBedrockBlockRuntimeRegistry();
        session.attachWorld(session.player.world());
        session.player.markInitialized();
        session.enterPlay();
        session.movement.updatePlayerActorData(false, true);
        session.playerTracker.join(session, session.playerSnapshot());
    }

    void tick(Runnable task) throws Exception {
        server.getScheduler().submitSyncTask(() -> {
            drain();
            task.run();
        }).get(20,TimeUnit.SECONDS);
    }

    void dispatchNext() { tasks.remove().run(); }

    void drain() {
        Runnable task;
        while ((task=tasks.poll()) != null) task.run();
    }

    private void travel(int round,String name,String label) throws Exception {
        measure(round,label,"mw tp "+name,"Travelling to ");
        if (!session.player.world().name().equals(name)) throw new IllegalStateException("Transfer failed");
    }

    private void measure(int round,String label,String cmd,String expected) throws Exception {
        var message = new CompletableFuture<String>();
        var duration = new CompletableFuture<Long>();
        tick(() -> {
            response = message;
            long start = System.nanoTime();
            server.getCommandManager().executeCommand(this,cmd);
            drain();
            message.thenRun(() -> duration.complete(System.nanoTime()-start));
        });
        String reply = message.get(15,TimeUnit.SECONDS);
        if (!reply.startsWith(expected)) throw new IllegalStateException(cmd+" failed: "+reply);
        System.out.println("SAMPLE,"+round+","+label+","+duration.get(15,TimeUnit.SECONDS));
    }

    public UUID playerId() { return id; }
    public boolean hasPermission(String permission) { return true; }
    public void sendMessage(String message) { response.complete(message); }
    public InetSocketAddress remoteAddress() { return new InetSocketAddress("127.0.0.1",38001); }
    public void execute(Runnable task) { tasks.add(task); }
    public boolean isClosed() { return closed; }
    public void close(String reason) { closed=true; }
    public void sendBatch(byte[] data) {}
    public boolean canSendChunks() { return false; }
}
