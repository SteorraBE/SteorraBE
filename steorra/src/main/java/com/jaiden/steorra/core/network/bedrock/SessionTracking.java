package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.gameplay.ExperienceOrb;
import com.jaiden.steorra.core.gameplay.MobManager;
import com.jaiden.steorra.core.network.bedrock.packet.ActorEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.AddActorPacket;
import com.jaiden.steorra.core.network.bedrock.packet.AnimatePacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.MoveActorAbsolutePacket;
import com.jaiden.steorra.core.network.bedrock.packet.RemoveActorPacket;
import com.jaiden.steorra.core.network.bedrock.packet.TextPacket;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;

import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

final class SessionTracking {
    private static final float DROP_SIZE = 0.25F;
    private static final float PICKUP_REACH = 1.0F + (PlayerCollision.WIDTH + DROP_SIZE) / 2;
    private static final float PICKUP_VERTICAL_MARGIN = 0.5F;

    private final BedrockSession session;

    final BedrockPlayerView playerView = new BedrockPlayerView();
    private final java.util.Set<BedrockSession> moving = new java.util.HashSet<>();
    private boolean refreshAll;
    private boolean playerViewRefreshQueued;
    private static final long MIN_MOVE_INTERVAL = 40_000_000L;
    private long lastBroadcast;
    private boolean broadcastPending;
    final BedrockMobView mobView = new BedrockMobView();
    private final AtomicBoolean mobViewRefreshQueued = new AtomicBoolean();
    private final Map<Long, FishingHook> visibleHooks = new HashMap<>();
    final Runnable storageListener = this::scheduleStorageRefresh;
    private final AtomicBoolean storageRefreshQueued = new AtomicBoolean();
    private final Map<Long, ExperienceOrb> visibleOrbs = new HashMap<>();
    private final Map<Long, BuildingStorage.Drop> visibleDrops = new HashMap<>();
    private final Map<Long, BuildingStorage.PrimedTnt> visibleTnt = new HashMap<>();
    private final Map<Long, BedrockPlayerTracker.Projectile> visibleProjectiles = new HashMap<>();

    SessionTracking(BedrockSession session) {
        this.session = session;
    }

    private void scheduleStorageRefresh() {
        if (!storageRefreshQueued.compareAndSet(false, true)) return;
        session.transport.execute(() -> {
            storageRefreshQueued.set(false);
            refreshStorage();
        });
    }

    void refreshStorage() {
        if (session.storage == null || !session.buildingReady()) return;
        if (session.inventory.openContainer != null) {
            if (!session.inventory.canUseBlockInventory(session.inventory.openContainer)) session.inventory.closeBlockInventory(true);
            else if (!session.inventory.equipmentOpen() && session.inventory.containerKind != SessionInventory.ContainerKind.TABLE) {
                var contents = session.inventory.blockInventoryContents();
                if (!contents.equals(session.inventory.sentBlockContents)) {
                    session.sendPacket(new BedrockInventory.Content(session.inventory.containerId, BedrockInventory.LEVEL_ENTITY_CONTAINER,
                            contents.stream().map(stack -> BedrockBuilding.stack(session.currentWorld, stack, session.blockRuntimeIds))
                                    .toList()), true);
                    session.inventory.sentBlockContents = contents;
                }
                if (session.inventory.containerKind == SessionInventory.ContainerKind.FURNACE) {
                    var current = session.storage.furnace(session.inventory.openContainer);
                    if (session.inventory.sentFurnace == null || session.inventory.sentFurnace.progress() != current.progress())
                        session.sendPacket(new BedrockInventory.FurnaceProperty(session.inventory.containerId, 0, current.progress()), true);
                    if (session.inventory.sentFurnace == null || session.inventory.sentFurnace.fuelLeft() != current.fuelLeft())
                        session.sendPacket(new BedrockInventory.FurnaceProperty(session.inventory.containerId, 1, current.fuelLeft()), true);
                    if (session.inventory.sentFurnace == null || session.inventory.sentFurnace.fuelDuration() != current.fuelDuration())
                        session.sendPacket(new BedrockInventory.FurnaceProperty(session.inventory.containerId, 2, current.fuelDuration()), true);
                    session.inventory.sentFurnace = current;
                }
            }
        }
        refreshOrbs();
        var next = new HashMap<Long, BuildingStorage.Drop>();
        for (var drop : session.storage.drops()) {
            if (session.chunks.isWatching(new BlockPosition((int) Math.floor(drop.x()), (int) Math.floor(drop.y()),
                    (int) Math.floor(drop.z())))) next.put(drop.id(), drop);
        }
        for (var entry : visibleDrops.entrySet()) {
            var current = next.get(entry.getKey());
            if (current == null || !current.stack().equals(entry.getValue().stack()))
                session.sendPacket(new RemoveActorPacket(entry.getKey()), true);
        }
        for (var drop : next.values()) {
            var previous = visibleDrops.get(drop.id());
            if (previous == null || !previous.stack().equals(drop.stack())) {
                session.sendPacket(new BedrockInventory.AddItem(drop.id(), BedrockBuilding.stack(session.currentWorld, drop.stack(),
                        session.blockRuntimeIds), drop.x(), drop.y(), drop.z(),
                        drop.velocityX(), drop.velocityY(), drop.velocityZ()), true);
            } else if (!drop.equals(previous)) {
                session.sendPacket(new MoveActorAbsolutePacket(drop.id(), drop.x(), drop.y(), drop.z(), 0,
                        !drop.moving()), true);
            }
        }
        visibleDrops.clear();
        visibleDrops.putAll(next);
        var nextTnt = new HashMap<Long, BuildingStorage.PrimedTnt>();
        for (var tnt : session.storage.primedTnt()) {
            if (session.chunks.isWatching(new BlockPosition((int) Math.floor(tnt.x()), (int) Math.floor(tnt.y()),
                    (int) Math.floor(tnt.z())))) nextTnt.put(tnt.id(), tnt);
        }
        for (long id : visibleTnt.keySet()) {
            if (!nextTnt.containsKey(id)) session.sendPacket(new RemoveActorPacket(id), true);
        }
        for (var tnt : nextTnt.values()) {
            if (!visibleTnt.containsKey(tnt.id())) session.sendPacket(new AddActorPacket(tnt.id(), "minecraft:tnt",
                    tnt.x(), tnt.y(), tnt.z(), 0, 0.98F, 0.98F, 1, 1, false, false), true);
        }
        visibleTnt.clear();
        visibleTnt.putAll(nextTnt);
    }

    private void refreshOrbs() {
        if (visibleOrbs.isEmpty() && !session.storage.hasExperience()) return;
        var next = new HashMap<Long, ExperienceOrb>();
        for (var orb : session.storage.experienceOrbs()) {
            if (!session.chunks.isWatching(new BlockPosition((int) Math.floor(orb.x()), (int) Math.floor(orb.y()),
                    (int) Math.floor(orb.z())))) continue;
            next.put(orb.id(), orb);
            var old = visibleOrbs.get(orb.id());
            if (old == null) {
                session.sendPacket(new AddActorPacket(orb.id(), "minecraft:xp_orb", orb.x(), orb.y(), orb.z(),
                        0, 0.25F, 0.25F, 1, 1, false, false), true);
            } else if (old.x() != orb.x() || old.y() != orb.y() || old.z() != orb.z()) {
                session.sendPacket(new MoveActorAbsolutePacket(orb.id(), orb.x(), orb.y(), orb.z(), 0, false), true);
            }
        }
        for (long id : visibleOrbs.keySet()) {
            if (!next.containsKey(id)) session.sendPacket(new RemoveActorPacket(id), true);
        }
        visibleOrbs.clear();
        visibleOrbs.putAll(next);
    }

    void dropExperienceAtPlayer(int points) {
        session.storage.dropExperience(points, session.player.x(), session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.4F, session.player.z());
    }

    void scheduleMobExperience(com.jaiden.steorra.core.gameplay.MobManager.Mob mob) {
        session.transport.execute(() -> {
            if (session.storage != null && session.currentWorld == mob.world() && session.player != null && session.player.takesSurvivalDamage())
                session.storage.dropMobExperience(mob);
        });
    }

    void scheduleExperienceSync(SteorraPlayer collector) {
        session.transport.execute(() -> {
            if (!session.transport.isClosed() && session.player == collector && session.state() == BedrockSession.State.PLAY) {
                session.survival.sendExperience(session.player.inputTick());
                if (collector.takeMendingUpdate()) {
                    session.inventory.sendBuildingInventory(false);
                    session.inventory.sendArmorInventory();
                    session.sendPacket(session.inventory.armorEquipment(), true);
                    session.publishPlayerState();
                }
            }
        });
    }

    void collectNearbyDrops() {
        if (!session.canUseInventory()) return;
        boolean pickedUp = false;
        var transaction = new SessionTransaction(session);
        var source = transaction.storage;
        var collector = transaction.player;
        if (source == null || collector == null) return;
        long now = System.currentTimeMillis();
        for (var drop : source.drops()) {
            if (session.storage != source || session.player != collector) break;
            if (now < drop.pickupAt() || now >= drop.expiresAt()) continue;
            float x = drop.x() - collector.x();
            float y = drop.y() - (collector.y() - BedrockProtocol.PLAYER_POSITION_OFFSET);
            float z = drop.z() - collector.z();
            if (Math.abs(x) >= PICKUP_REACH || Math.abs(z) >= PICKUP_REACH
                    || y + DROP_SIZE <= -PICKUP_VERTICAL_MARGIN
                    || y >= session.movement.posture.height() + PICKUP_VERTICAL_MARGIN) continue;
            var insertion = transaction.collect(drop);
            if (insertion == null) continue;
            if (insertion.remainder().count() == 0 && visibleDrops.containsKey(drop.id())) {
                session.sendPacket(new BedrockInventory.TakeItem(drop.id(), collector.entityRuntimeId()), true);
            }
            pickedUp = true;
        }
        if (pickedUp) session.inventory.sendBuildingInventory(false);
    }

    void scheduleMobViewRefresh() {
        if (!mobViewRefreshQueued.compareAndSet(false, true)) return;
        session.transport.execute(() -> {
            mobViewRefreshQueued.set(false);
            refreshMobView();
        });
    }

    void refreshMobView() {
        if (session.player == null || !session.player.initialized() || session.currentWorld == null || session.playerTracker == null
                || session.transport.isClosed()) return;
        mobView.refresh(session.playerTracker.mobs(), session.currentWorld, session.chunks.chunkView, packet -> session.sendPacket(packet, true));
        var nextProjectiles = new HashMap<Long, BedrockPlayerTracker.Projectile>();
        for (var shot : session.playerTracker.projectiles()) {
            if (shot.world() != session.currentWorld || !session.chunks.isWatching(new BlockPosition((int) Math.floor(shot.x()),
                    (int) Math.floor(shot.y()), (int) Math.floor(shot.z())))) continue;
            nextProjectiles.put(shot.id(), shot);
            float yaw = (float) Math.toDegrees(Math.atan2(-shot.velocityX(), shot.velocityZ()));
            var previous = visibleProjectiles.get(shot.id());
            if (previous == null) session.sendPacket(new AddActorPacket(shot.id(), shot.actor(),
                    shot.x(), shot.y(), shot.z(), yaw, 0.25F, 0.25F, 1, 1, false, false,
                    "minecraft:fishing_hook".equals(shot.model()) ? shot.ownerId() : 0), true);
            else if (previous.x() != shot.x() || previous.y() != shot.y() || previous.z() != shot.z())
                session.sendPacket(new MoveActorAbsolutePacket(shot.id(), shot.x(), shot.y(), shot.z(), yaw, false), true);
        }
        for (long id : visibleProjectiles.keySet()) {
            if (!nextProjectiles.containsKey(id)) session.sendPacket(new RemoveActorPacket(id), true);
        }
        visibleProjectiles.clear();
        visibleProjectiles.putAll(nextProjectiles);
        var hooks = session.playerTracker.hooks();
        if (hooks.isEmpty() && visibleHooks.isEmpty()) return;
        var nextHooks = new HashMap<Long, FishingHook>();
        for (var hook : hooks) {
            var body = hook.body();
            if (body.world() != session.currentWorld || !session.chunks.isWatching(new BlockPosition((int) Math.floor(body.x()),
                    (int) Math.floor(body.y()), (int) Math.floor(body.z())))) continue;
            nextHooks.put(body.id(), hook);
            var previous = visibleHooks.get(body.id());
            if (previous == null) session.sendPacket(new AddActorPacket(body.id(), "minecraft:fishing_hook",
                    body.x(), hook.displayY(), body.z(), 0, 0.25F, 0.25F, 1, 1, false, false, body.ownerId()), true);
            else if (previous.body() != body || previous.displayY() != hook.displayY())
                session.sendPacket(new MoveActorAbsolutePacket(body.id(), body.x(), hook.displayY(), body.z(), 0, false), true);
            if (body.ownerId() == session.player.entityRuntimeId() && hook.biteTicks() > 0
                    && (previous == null || previous.biteTicks() == 0))
                session.sendPacket(TextPacket.raw("Fish on! Reel in now."), true);
        }
        for (long id : visibleHooks.keySet()) {
            if (!nextHooks.containsKey(id)) session.sendPacket(new RemoveActorPacket(id), true);
        }
        visibleHooks.clear();
        visibleHooks.putAll(nextHooks);
    }

    void broadcastMovement(BedrockPlayerTracker tracker, long now) {
        if (broadcastPending) return;
        long delay = MIN_MOVE_INTERVAL - (now - lastBroadcast);
        if (lastBroadcast != 0 && delay > 0) {
            broadcastPending = true;
            if (session.transport.scheduleNanos(() -> {
                broadcastPending = false;
                if (session.transport.isClosed() || session.playerTracker != tracker) return;
                lastBroadcast = System.nanoTime();
                tracker.notifyMovement(session);
            }, delay)) return;
            broadcastPending = false;
        }
        lastBroadcast = now;
        tracker.notifyMovement(session);
    }

    void schedulePlayerViewRefresh() {
        scheduleMovement(null);
    }

    void scheduleMovement(BedrockSession mover) {
        synchronized (moving) {
            if (mover == null) refreshAll = true;
            else if (!refreshAll) moving.add(mover);
            if (playerViewRefreshQueued) return;
            playerViewRefreshQueued = true;
        }
        session.transport.execute(() -> {
            BedrockSession[] changed;
            synchronized (moving) {
                changed = refreshAll ? null : moving.toArray(BedrockSession[]::new);
                moving.clear();
                refreshAll = false;
                playerViewRefreshQueued = false;
            }
            if (session.player == null || session.currentWorld == null || !session.player.initialized() || session.playerTracker == null) return;
            Server server = Server.getInstance();
            long tick = server == null ? 0 : server.getTickCount();
            if (changed != null) {
                var moves = new ArrayList<BedrockPacket>(Math.min(BedrockBatch.GROUP_LIMIT, changed.length));
                for (var peer : changed) {
                    var snapshot = session.playerTracker.snapshotOf(peer);
                    if (snapshot != null && snapshot.world() == session.currentWorld)
                        playerView.move(snapshot, tick, moves::add);
                    if (moves.size() == BedrockBatch.GROUP_LIMIT) {
                        session.sendBatch(BedrockBatch.encodeGroup(moves));
                        moves.clear();
                    }
                }
                if (!moves.isEmpty()) session.sendBatch(BedrockBatch.encodeGroup(moves));
                return;
            }
            playerView.refresh(session.playerTracker.snapshot(), session.player.entityRuntimeId(), session.currentWorld, session.chunks.chunkView,
                    session.player.uniqueId(), session.playerTracker.nameTags(),
                    tick, packet -> {
                        session.sendPacket(packet, true);
                        if (packet instanceof com.jaiden.steorra.core.network.bedrock.packet.AddPlayerPacket added)
                            session.playerTracker.sendEquippedEmotes(session, added);
                    });
        });
    }

    void relaySwing(World world, AnimatePacket animation) {
        session.transport.execute(() -> {
            if (session.player != null && session.currentWorld == world && playerView.sees(animation.actorRuntimeId())) {
                session.sendPacket(animation, true);
            }
        });
    }

    void relayVitalEvent(World world, ActorEventPacket event) {
        session.transport.execute(() -> {
            if (session.player != null && session.currentWorld == world && playerView.sees(event.runtimeId())) session.sendPacket(event, true);
        });
    }

    void removeWorldActors() {
        for (var actors : java.util.List.of(visibleDrops, visibleOrbs, visibleTnt, visibleProjectiles, visibleHooks)) {
            for (long id : actors.keySet()) session.sendPacket(new RemoveActorPacket(id), true);
        }
        mobView.despawn(packet -> session.sendPacket(packet, true));
        playerView.despawn(packet -> session.sendPacket(packet, true));
    }

    void clearEntities() {
        visibleDrops.clear();
        visibleOrbs.clear();
        visibleTnt.clear();
        visibleProjectiles.clear();
        visibleHooks.clear();
    }
}
