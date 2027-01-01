package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.BlockPlaceCompleteEvent;
import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent;
import com.jaiden.steorra.api.event.PlayerWorldChangeEvent;
import com.jaiden.steorra.api.event.PlayerLocation;
import com.jaiden.steorra.api.event.PlayerTeleportEvent;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.network.bedrock.packet.ChangeDimensionPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayStatusPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActionPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActionType;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.world.PortalLink;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class SessionTravel {
    private static final long TIMEOUT = TimeUnit.SECONDS.toNanos(10);
    private final BedrockSession session;
    private volatile Trip active;
    private boolean closed;
    private int loadingScreenId;

    private static final class Trip {
        final SteorraPlayer actor;
        final World target;
        final BlockPosition spawn;
        final BlockPosition origin;
        final PlayerLocation exact;
        final boolean checkBlocks;
        final Consumer<Boolean> result;
        final long started = System.nanoTime();
        long epoch;
        World source;
        BlockPosition landing;

        Trip(SteorraPlayer actor, World target, BlockPosition origin, PlayerLocation exact, boolean checkBlocks, Consumer<Boolean> result) {
            this.actor = actor;
            this.target = target;
            this.origin = origin;
            this.result = result;
            this.exact = exact;
            this.checkBlocks = checkBlocks;
            spawn = exact == null ? target.spawn() : new BlockPosition((int) Math.floor(exact.x()),
                    (int) Math.floor(exact.y() - BedrockProtocol.PLAYER_POSITION_OFFSET), (int) Math.floor(exact.z()));
        }
    }

    SessionTravel(BedrockSession session) {
        this.session = session;
    }

    boolean busy() { return active != null; }

    private synchronized Trip reserve(SteorraPlayer actor, World target, BlockPosition origin, PlayerLocation exact, boolean checkBlocks, Consumer<Boolean> result) {
        if (closed || active != null || target == null || session.transport.isClosed()) return null;
        var trip = new Trip(actor, target, origin, exact, checkBlocks, result);
        try {
            retain(target, trip.spawn);
        } catch (IllegalStateException failure) {
            if (target.closed()) return null;
            throw failure;
        }
        return active = trip;
    }

    private static void retain(World world, BlockPosition p) {
        world.retainChunk(p.x() >> 4, p.z() >> 4);
    }

    private static void release(World world, BlockPosition p) {
        if (!world.closed()) world.releaseChunk(p.x() >> 4, p.z() >> 4);
    }

    void request(SteorraPlayer actor, World target, BlockPosition origin, PortalLink.ReturnTrip previous,
                 Consumer<Boolean> result) {
        start(reserve(actor, target, origin, null, false, result), target, previous, result);
    }

    void teleport(SteorraPlayer actor, PlayerLocation destination, boolean checkBlocks, Consumer<Boolean> result) {
        var target = destination.world();
        start(reserve(actor, target, null, destination, checkBlocks, result), target, null, result);
    }

    private void start(Trip trip, World target, PortalLink.ReturnTrip previous, Consumer<Boolean> result) {
        if (trip == null) {
            if (target != null) com.jaiden.steorra.core.TimingsProfiler.transferFailed(target.name());
            result.accept(false);
            return;
        }
        try {
            session.transport.execute(() -> begin(trip, previous));
        } catch (RuntimeException failure) {
            complete(trip, false);
        }
    }

    private boolean valid(Trip trip) {
        return active == trip && session.canTravel(trip.actor) && trip.source == session.currentWorld
                && trip.epoch == session.locationEpoch() && !trip.target.closed()
                && System.nanoTime() - trip.started < TIMEOUT;
    }

    private void begin(Trip trip, PortalLink.ReturnTrip previous) {
        if (active != trip) return;
        trip.source = session.currentWorld;
        trip.epoch = session.locationEpoch();
        int dimension = trip.target.settings().dimensionId();
        if (!valid(trip) || (trip.source == trip.target && trip.exact == null) || dimension < 0 || dimension > 2) {
            complete(trip, false);
            return;
        }
        try {
            if (trip.source != trip.target && session.events() != null) {
                var event = new PlayerWorldChangeEvent(trip.actor, trip.source, trip.target, trip.origin != null);
                session.events().call(event);
                if (event.isCancelled() || !valid(trip)) {
                    complete(trip, false);
                    return;
                }
            }
            var workers = session.chunks.chunkPreparation;
            Runnable prepare = () -> prepare(trip, previous);
            if (workers == null) prepare.run();
            else if (!workers.tryExecuteJoin(prepare)) complete(trip, false);
        } catch (RuntimeException failure) {
            fail(trip, failure);
        }
    }

    private void prepare(Trip trip, PortalLink.ReturnTrip previous) {
        var target = trip.target;
        synchronized (target) {
            if (active != trip || target.closed()) return;
            retain(target, trip.spawn);
        }
        PortalLink prepared = null;
        String label = "World " + target.name() + " transfer preparation";
        com.jaiden.steorra.core.TimingsProfiler.startSection(label);
        try {
            var link = trip.origin == null ? null : PortalLink.resolve(target, trip.origin, previous);
            var center = link == null ? trip.spawn : link.feet();
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (active != trip || System.nanoTime() - trip.started >= TIMEOUT) return;
                    target.chunk((center.x() >> 4) + x, (center.z() >> 4) + z);
                }
            }
            if (link == null) {
                var feet = trip.exact == null ? findLanding(target, center) : center;
                if (feet != null) prepared = new PortalLink(feet, java.util.List.of());
            } else prepared = link;
        } catch (RuntimeException failure) {
            System.err.println("[Travel] Cannot prepare " + target.name() + ": " + failure);
        } finally {
            com.jaiden.steorra.core.TimingsProfiler.endSection(label);
            release(target, trip.spawn);
        }
        var ready = prepared;
        try {
            session.transport.execute(() -> depart(trip, ready));
        } catch (RuntimeException failure) {
            complete(trip, false);
        }
    }

    private static BlockPosition findLanding(World target, BlockPosition spawn) {
        for (int offset = 0; offset < target.settings().height(); offset++) {
            var below = new BlockPosition(spawn.x(), spawn.y() - offset, spawn.z());
            if (target.safeLanding(below)) return below;
            if (offset == 0) continue;
            var above = new BlockPosition(spawn.x(), spawn.y() + offset, spawn.z());
            if (target.safeLanding(above)) return above;
        }
        return null;
    }

    private boolean atPortal(Trip trip) {
        var p = trip.origin;
        return p == null || Math.abs(trip.actor.x() - p.x() - 0.5) <= 1.5
                && Math.abs(trip.actor.z() - p.z() - 0.5) <= 1.5
                && Math.abs(trip.actor.y() - BedrockProtocol.PLAYER_POSITION_OFFSET - p.y()) <= 1.5
                && trip.source.blockState(p.x(), p.y(), p.z()).identifier().equals("minecraft:portal");
    }

    private boolean placeFrame(Trip trip, PortalLink link) {
        if (link.frame().isEmpty()) return true;
        var bus = session.events();
        if (bus != null) {
            var placement = new PlayerBlockPlaceEvent(trip.actor, trip.target, link.frame(), PlayerBlockPlaceEvent.Cause.ITEM);
            bus.call(placement);
            if (placement.isCancelled() || !valid(trip)) return false;
        }
        if (!link.create(trip.target)) return false;
        if (bus != null) bus.call(new BlockPlaceCompleteEvent(trip.actor, trip.target, link.frame()));
        return true;
    }

    private void depart(Trip trip, PortalLink link) {
        if (active != trip) return;
        try {
            if (link == null || !valid(trip) || !atPortal(trip) || !placeFrame(trip, link)
                    || !valid(trip) || (trip.exact == null && !trip.target.safeLanding(link.feet()))) {
                complete(trip, false);
                return;
            }
            retain(trip.target, link.feet());
            trip.landing = link.feet();
            session.prepareDeparture();
            if (trip.target.settings().dimensionId() != trip.source.settings().dimensionId())
                session.pendingWorldChange = trip.target;
            commit(trip);
        } catch (RuntimeException failure) {
            fail(trip, failure);
        }
    }

    private void sendDimensionChange(Trip trip) {
        var actor = trip.actor;
        session.sendPacket(new ChangeDimensionPacket(trip.target.settings().dimensionId(),
                actor.x(), actor.y(), actor.z(), false, ++loadingScreenId), true);
        session.sendPacket(new PlayStatusPacket(PlayStatusPacket.PLAYER_SPAWN), true);
        var zero = new BedrockBinary.BlockPosition(0, 0, 0);
        session.sendPacket(new PlayerActionPacket(actor.entityRuntimeId(),
                PlayerActionType.CHANGE_DIMENSION_ACK.wireValue(), zero, zero, 0), true);
    }

    private static PlayerLocation destination(Trip trip) {
        if (trip.exact != null) return trip.exact;
        var feet = trip.landing;
        return new PlayerLocation(trip.target, feet.x() + 0.5F, feet.y() + BedrockProtocol.PLAYER_POSITION_OFFSET,
                feet.z() + 0.5F, trip.actor.yaw(), trip.actor.pitch());
    }

    private boolean allowLanding(Trip trip) {
        var bus = session.events();
        if (bus == null) return true;
        var player = trip.actor;
        var from = new PlayerLocation(trip.source, player.x(), player.y(), player.z(), player.yaw(), player.pitch());
        var event = new PlayerTeleportEvent(player, from, destination(trip));
        bus.call(event);
        return !event.isCancelled() && valid(trip);
    }

    private void commit(Trip trip) {
        try {
            if (!valid(trip) || !allowLanding(trip)
                    || !(trip.exact == null
                        ? trip.actor.tryMoveToWorld(trip.target, trip.landing, session.movement.lastPlayerInputTick)
                        : trip.actor.tryTeleport(trip.exact, trip.checkBlocks))) {
                complete(trip, false);
                return;
            }
            try {
                if (session.pendingWorldChange != null) sendDimensionChange(trip);
                session.pendingWorldChange = null;
                if (trip.source == trip.target) session.finishCommandTeleport();
                else session.arrive(trip.target);
            } catch (RuntimeException failure) {
                System.err.println("[Travel] Committed move, client needs resync: " + failure);
                complete(trip, true);
                session.transport.close("Reconnect to refresh the destination world");
                return;
            }
            if (trip.origin != null) session.hazards.rememberPortal(new PortalLink.ReturnTrip(trip.source, trip.origin, trip.landing));
            complete(trip, true);
        } catch (RuntimeException failure) {
            fail(trip, failure);
        }
    }

    void tick() {
        var trip = active;
        if (trip != null && (System.nanoTime() - trip.started >= TIMEOUT || trip.source != null && !valid(trip))) complete(trip, false);
    }

    private void fail(Trip trip, RuntimeException failure) {
        System.err.println("[Travel] " + trip.target.name() + ": " + failure);
        complete(trip, false);
    }

    void close() {
        Trip trip;
        synchronized (this) {
            closed = true;
            trip = active;
        }
        if (trip != null) complete(trip, false);
    }

    private void complete(Trip trip, boolean success) {
        synchronized (this) {
            if (active != trip) return;
            session.pendingWorldChange = null;
            if (trip.landing != null) release(trip.target, trip.landing);
            release(trip.target, trip.spawn);
            active = null;
        }
        if (!success) com.jaiden.steorra.core.TimingsProfiler.transferFailed(trip.target.name());
        trip.result.accept(success);
    }
}
