package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockBreakProgress;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.ChunkPos;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.TimingsProfiler;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.network.bedrock.packet.ChunkRadiusUpdatedPacket;
import com.jaiden.steorra.core.network.bedrock.packet.LevelEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.NetworkChunkPublisherUpdatePacket;
import com.jaiden.steorra.core.network.bedrock.packet.RequestChunkRadiusPacket;
import com.jaiden.steorra.core.network.bedrock.packet.SetTimePacket;
import com.jaiden.steorra.core.network.bedrock.packet.UpdateBlockPacket;
import com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation.PreparedChunk;
import com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation;
import com.jaiden.steorra.core.player.ChunkView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class SessionChunks {
    private final BedrockSession session;

    static final int SPAWN_CHUNK_RADIUS = 2;
    private static final int STREAM_CHUNKS_PER_TICK = 16;
    private static final int CHUNK_LOOKAHEAD = 32;
    private static final long STREAM_BATCH_NANOS = TimeUnit.MILLISECONDS.toNanos(8);
    final ChunkView chunkView = new ChunkView();
    final Map<ChunkPos, CompletableFuture<PreparedChunk>> preparingChunks = new HashMap<>();
    private final AtomicBoolean chunkStreamQueued = new AtomicBoolean();
    int sentDuringJoin, largestJoinBatch;
    private int acceptedChunkRadius = 1;
    BedrockChunkPreparation chunkPreparation;
    private World.Weather sentWeather = World.Weather.CLEAR;

    SessionChunks(BedrockSession session) {
        this.session = session;
    }

    void syncWeather() {
        if (session.currentWorld == null || session.currentWorld.weather() == sentWeather) return;
        var next = session.currentWorld.weather();
        if (sentWeather == World.Weather.THUNDER)
            session.sendPacket(new LevelEventPacket(LevelEventPacket.STOP_THUNDER, 0, 0, 0, 0), true);
        if (next == World.Weather.CLEAR)
            session.sendPacket(new LevelEventPacket(LevelEventPacket.STOP_RAIN, 0, 0, 0, 0), true);
        else {
            session.sendPacket(new LevelEventPacket(LevelEventPacket.START_RAIN, 0, 0, 0, 50000), true);
            if (next == World.Weather.THUNDER)
                session.sendPacket(new LevelEventPacket(LevelEventPacket.START_THUNDER, 0, 0, 0, 50000), true);
        }
        sentWeather = next;
    }

    void syncWorldTime() {
        session.transport.execute(() -> {
            if (!session.transport.isClosed() && session.state() == BedrockSession.State.PLAY && session.currentWorld != null) {
                session.sendPacket(new SetTimePacket(session.currentWorld.dayTime()), true);
                syncWeather();
            }
        });
    }

    void handleRequestChunkRadius(RequestChunkRadiusPacket packet) {
        if (session.state() != BedrockSession.State.AWAITING_START_GAME && session.state() != BedrockSession.State.PLAY) {
            throw new IllegalArgumentException("RequestChunkRadius received in state " + session.state());
        }

        Server server = Server.getInstance();
        World world = session.player == null ? server.getDefaultWorld() : session.player.world();
        applyChunkRadius(packet, world, server.getMaxChunkRadius(), session.state() == BedrockSession.State.AWAITING_START_GAME);
    }

    void applyChunkRadius(RequestChunkRadiusPacket packet, World world, int serverMax, boolean joining) {
        int radius = Math.max(1, Math.min(serverMax, Math.min(packet.maxRadius(), packet.radius())));
        if (!joining && session.currentWorld == world && radius == acceptedChunkRadius) return;

        session.sendPacket(new ChunkRadiusUpdatedPacket(radius), true);
        acceptedChunkRadius = radius;
        session.attachWorld(world);
        updateChunkView(joining ? SPAWN_CHUNK_RADIUS : 0);
        if (joining) finishSpawnWhenReady();
    }

    void updateChunkView(int immediateRadius) {
        if (session.player == null) return;
        double yaw = Math.toRadians(session.player.yaw());
        updateChunkView(-Math.sin(yaw), Math.cos(yaw), immediateRadius);
    }

    void updateChunkView(double forwardX, double forwardZ, int immediateRadius) {
        World world = session.currentWorld;
        if (world == null || world.closed() || session.player == null || session.transport.isClosed()) return;

        int publisherRadius = (int) Math.ceil((acceptedChunkRadius + 1) * Math.sqrt(2.0)) * 16;
        session.sendPacket(new NetworkChunkPublisherUpdatePacket(
                (int) Math.floor(session.player.x()),
                (int) Math.floor(session.player.y()),
                (int) Math.floor(session.player.z()),
                publisherRadius
        ), true);
        if (session.transport.isClosed()) return;
        var removed = chunkView.update(session.player.chunkX(), session.player.chunkZ(), acceptedChunkRadius, forwardX, forwardZ);
        for (ChunkPos position : removed) world.releaseChunk(position.x(), position.z());

        preparingChunks.clear();
        int radius = Math.min(acceptedChunkRadius, immediateRadius > 0 ? immediateRadius : acceptedChunkRadius);
        if (immediateRadius > 0) sendPendingChunks(radius, false);
        else preparePendingChunks(radius);
        trackChunkStream(chunkView.next() != null && !session.transport.isClosed());
        if (session.player != null && session.player.initialized()) {
            session.publishPlayerState();
            refreshSentChunkViews();
        }
    }

    void scheduleChunkStream() {
        if (!chunkStreamQueued.compareAndSet(false, true)) return;
        try {
            session.transport.execute(() -> {
                try {
                    if (session.transport.isClosed()) return;
                    if (session.state() == BedrockSession.State.PREPARING_START_GAME) {
                        session.completePendingJoin();
                    } else if (session.currentWorld != null && !session.currentWorld.closed() && session.state() == BedrockSession.State.AWAITING_START_GAME) {
                        sendPendingChunks(Math.min(acceptedChunkRadius, SPAWN_CHUNK_RADIUS), false);
                        finishSpawnWhenReady();
                    } else if (session.currentWorld != null && !session.currentWorld.closed() && session.state() == BedrockSession.State.PLAY) {
                        if (sendPendingChunks(acceptedChunkRadius, true) > 0) refreshSentChunkViews();
                    }
                } catch (RuntimeException exception) {
                    session.transport.close("Could not stream terrain: " + exception.getMessage());
                } finally {
                    trackChunkStream(!session.transport.isClosed() && (session.joinPending()
                            || chunkView.next() != null && session.currentWorld != null && !session.currentWorld.closed()));
                    chunkStreamQueued.set(false);
                }
            });
        } catch (RejectedExecutionException exception) {
            chunkStreamQueued.set(false);
            trackChunkStream(false);
        }
    }

    void trackChunkStream(boolean pending) {
        if (session.playerTracker != null) session.playerTracker.trackChunkStream(session, pending);
    }

    private void finishSpawnWhenReady() {
        if (session.transport.isClosed() || isInChunkRadius(chunkView.next(), SPAWN_CHUNK_RADIUS)) return;
        session.enterPlay();
        System.out.println("[Bedrock] Spawn bootstrap complete for " + session.identity().displayName()
                + "; acceptedRadius=" + acceptedChunkRadius);
        preparePendingChunks(acceptedChunkRadius);
    }

    private boolean isInChunkRadius(ChunkPos position, int radius) {
        return position != null && Math.abs(position.x() - session.player.chunkX()) <= radius
                && Math.abs(position.z() - session.player.chunkZ()) <= radius;
    }

    private void preparePendingChunks(int radius) {
        if (chunkPreparation == null || session.transport.isClosed() || !session.transport.canSendChunks()) return;
        chunkView.visitPending(CHUNK_LOOKAHEAD, position -> {
            if (!isInChunkRadius(position, radius)) return false;
            return preparingChunks.computeIfAbsent(position, key -> chunkPreparation.tryPrepare(session.currentWorld, key)) != null;
        });
    }

    private void refreshSentChunkViews() {
        if (session.player == null || !session.player.initialized()) return;
        session.tracking.schedulePlayerViewRefresh();
        session.tracking.refreshMobView();
        session.tracking.refreshStorage();
    }

    private int sendPendingChunks(int radius, boolean paced) {
        if (!isInChunkRadius(chunkView.next(), radius) || session.transport.isClosed() || !session.transport.canSendChunks()) return 0;
        preparePendingChunks(radius);
        World world = session.currentWorld;
        int maxColumns = paced ? STREAM_CHUNKS_PER_TICK : CHUNK_LOOKAHEAD;
        long started = System.nanoTime();
        Map<ChunkPos, List<BlockPosition>> entities = null;
        int sent = 0;
        int bytesLeft = paced ? session.transport.chunkStreamByteBudget() : Integer.MAX_VALUE;
        if (bytesLeft <= 0) return 0;
        while (sent < maxColumns && !session.transport.isClosed() && session.transport.canSendChunks()) {
            ChunkPos position = chunkView.next();
            if (!isInChunkRadius(position, radius)) break;
            if (paced && sent > 0 && System.nanoTime() - started >= STREAM_BATCH_NANOS) break;
            var ready = preparingChunks.get(position);
            if (ready == null || !ready.isDone()) break;
            PreparedChunk prepared = ready.join();
            if (paced && sent > 0 && prepared.batchLength() > bytesLeft) break;
            bytesLeft -= prepared.batchLength();
            preparingChunks.remove(position);
            if (entities == null) {
                entities = session.storage == null ? Map.of() : session.storage.blockEntities().stream().collect(
                        java.util.stream.Collectors.groupingBy(pos -> new ChunkPos(pos.x() >> 4, pos.z() >> 4)));
            }
            if (!sendWorldChunk(world, position, prepared, entities.getOrDefault(position, List.of()))) break;
            sent++;
        }
        preparePendingChunks(radius);
        return sent;
    }

    private boolean sendWorldChunk(World world, ChunkPos position, PreparedChunk prepared, List<BlockPosition> entities) {
        world.retainChunk(position.x(), position.z());
        boolean sent = false;
        try {
            if (!prepared.isCurrent(world)) return false;
            if (!session.compressionEnabled()) throw new IllegalStateException("Chunk before NetworkSettings");
            TimingsProfiler.startSection("Send chunks");
            try {
                var batch = prepared.batch();
                session.sendBatch(batch);
                if (session.player != null && !session.player.initialized()) {
                    sentDuringJoin++;
                    largestJoinBatch = Math.max(largestJoinBatch, batch.length);
                }
                for (var pos : entities) {
                    if (session.transport.isClosed()) break;
                    if (session.storage.sign(pos) != null) session.forms.sendSign(pos);
                    else session.inventory.sendChestData(pos);
                }
            } finally {
                TimingsProfiler.endSection("Send chunks");
            }
            if (session.transport.isClosed()) return false;
            chunkView.markSent(position);
            sent = true;
            return true;
        } finally {
            if (!sent && !world.closed()) world.releaseChunk(position.x(), position.z());
        }
    }

    void sendBlockChangeIfVisible(BlockChange change) {
        if ((session.state() != BedrockSession.State.PLAY && session.state() != BedrockSession.State.AWAITING_START_GAME)
                || session.currentWorld != change.world() || !isWatching(change.position())) {
            return;
        }

        BlockPosition position = change.position();
        int currentState = session.currentWorld.blockStateId(position.x(), position.y(), position.z());
        sendAuthoritativeBlock(position, currentState, isFire(change.oldState().identifier()));
        if (currentState == change.newStateId()) {
            String id = change.newState().identifier();
            if (id.equals(BlockAttachments.CHEST) || id.equals(BlockAttachments.ENDER_CHEST)) session.inventory.sendChestData(position);
            if (id.equals(BlockAttachments.CHEST) || change.oldState().identifier().equals(BlockAttachments.CHEST)) {
                for (var offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    var neighbor = new BlockPosition(position.x() + offset[0], position.y(), position.z() + offset[1]);
                    if (isWatching(neighbor)) session.inventory.sendChestData(neighbor);
                }
            }
            session.inventory.closeInvalidContainer();
        }
        if (currentState == change.newStateId() && change.newState().identifier().equals("minecraft:air")
                && !isFire(change.oldState().identifier())) {
            int oldRuntimeId = session.blockRuntimeIds.runtimeId(change.oldState());
            session.sendPacket(new LevelEventPacket(LevelEventPacket.PARTICLE_DESTROY_BLOCK,
                    position.x(), position.y(), position.z(), oldRuntimeId), true);
        }
    }

    void sendBlockBreakProgressIfVisible(BlockBreakProgress progress) {
        if (session.state() != BedrockSession.State.PLAY || session.currentWorld != progress.world() || !isWatching(progress.position())) return;

        BlockPosition position = progress.position();
        if (progress.phase() != BlockBreakProgress.Phase.STOP
                && session.currentWorld.blockState(position.x(), position.y(), position.z()).identifier().equals("minecraft:air")) {
            return;
        }
        int eventId = switch (progress.phase()) {
            case START -> LevelEventPacket.BLOCK_START_BREAK;
            case SPEED -> LevelEventPacket.BLOCK_BREAK_SPEED;
            case STOP -> LevelEventPacket.BLOCK_STOP_BREAK;
        };
        int data = progress.phase() == BlockBreakProgress.Phase.STOP
                ? 0
                : breakSpeedData(progress.ticksToBreak());
        session.sendPacket(new LevelEventPacket(eventId, position.x(), position.y(), position.z(), data), true);
    }

    void sendAuthoritativeBlock(BlockPosition position) {
        if (session.currentWorld == null || session.state() != BedrockSession.State.PLAY) return;
        sendAuthoritativeBlock(position, session.currentWorld.blockStateId(position.x(), position.y(), position.z()));
    }

    void sendAuthoritativeBlock(BlockPosition position, int stateId) {
        sendAuthoritativeBlock(position, stateId, false);
    }

    private static boolean isFire(String id) {
        return id.equals("minecraft:fire") || id.equals("minecraft:soul_fire");
    }

    private void sendAuthoritativeBlock(BlockPosition position, int stateId, boolean wasFire) {
        var state = session.currentWorld.blockStates().state(stateId);
        int runtimeId = session.blockRuntimeIds.runtimeId(state);
        int flags = UpdateBlockPacket.FLAG_NETWORK;
        if (wasFire || isFire(state.identifier())) flags |= UpdateBlockPacket.FLAG_NEIGHBORS | UpdateBlockPacket.FLAG_PRIORITY;
        session.sendPacket(new UpdateBlockPacket(
                new BedrockBinary.BlockPosition(position.x(), position.y(), position.z()),
                runtimeId, flags,
                UpdateBlockPacket.DATA_LAYER_NORMAL
        ), true);
    }

    private static int breakSpeedData(int ticksToBreak) {
        if (ticksToBreak <= 0) return 0;
        return Math.max(1, Math.min(65_535, (int) Math.round(65_535.0D / ticksToBreak)));
    }

    boolean isWatching(BlockPosition position) {
        return chunkView.contains(new ChunkPos(Math.floorDiv(position.x(), 16), Math.floorDiv(position.z(), 16)));
    }
}
