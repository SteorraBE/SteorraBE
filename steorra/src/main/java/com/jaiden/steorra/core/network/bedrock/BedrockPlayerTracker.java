package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.plugin.PluginServer;
import com.jaiden.steorra.api.plugin.NameTagProvider;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.api.plugin.Sidebar;
import com.jaiden.steorra.api.world.ChunkPos;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.ProjectileHitEvent;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.gameplay.MobManager;
import com.jaiden.steorra.core.gameplay.MobManager.FollowTarget;
import com.jaiden.steorra.core.gameplay.MobManager.HostileTarget;
import com.jaiden.steorra.core.gameplay.MobSpecies;
import com.jaiden.steorra.core.gameplay.MobManager.SpawnPoint;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.gameplay.WorldLight;
import com.jaiden.steorra.core.network.bedrock.packet.ActorEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.AddPlayerPacket;
import com.jaiden.steorra.core.network.bedrock.packet.AnimatePacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.MovePlayerPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActorDataPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerListPacket;
import com.jaiden.steorra.core.network.bedrock.packet.LevelSoundEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerSkinPacket;
import com.jaiden.steorra.core.network.bedrock.packet.TextPacket;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.event.PlayerLocation;
import com.jaiden.steorra.api.event.PlayerTeleportEvent;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.nio.file.Path;

public final class BedrockPlayerTracker implements BuildingStorage.SpawnerHandler, PluginServer.PlayerActions {
    private static final int MAX_ACTIVE_PROJECTILES = 256;
    private final ConcurrentMap<BedrockSession, Snapshot> players = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, BedrockSession> sessions = new ConcurrentHashMap<>();
    private final Set<BedrockSession> chunkStreams = ConcurrentHashMap.newKeySet();
    private final MobManager mobs = new MobManager();
    private final Map<Long, Projectile> projectiles = new LinkedHashMap<>();
    private final Map<BedrockSession, FishingHook> hooks = new LinkedHashMap<>();
    private long nextProjectileId = 1L << 43;
    private EventBus eventBus;
    private volatile NameTagProvider nameTags = NameTagProvider.DEFAULT;

    public void setNameTags(NameTagProvider provider) {
        nameTags = Objects.requireNonNull(provider);
        refreshViews();
    }

    NameTagProvider nameTags() { return nameTags; }
    private int spawnCursor;
    private int hostileSpawnCursor;

    public void setEventBus(EventBus eventBus) {
        this.eventBus = eventBus;
        mobs.setEventBus(eventBus);
    }

    synchronized long shootArrow(World world, long ownerId, float x, float y, float z,
                                 float velocityX, float velocityY, float velocityZ, int damage) {
        return shootArrow(world, ownerId, x, y, z, velocityX, velocityY, velocityZ, damage, 0, false);
    }

    synchronized long shootArrow(World world, long ownerId, float x, float y, float z,
                                 float velocityX, float velocityY, float velocityZ, int damage, int punch, boolean flame) {
        if (world == null || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                || !Float.isFinite(velocityX) || !Float.isFinite(velocityY) || !Float.isFinite(velocityZ)
                || damage < 1) throw new IllegalArgumentException("Invalid shot");
        if (projectiles.size() >= MAX_ACTIVE_PROJECTILES) return 0;
        long id = nextProjectileId++;
        projectiles.put(id, new Projectile(id, world, ownerId, x, y, z, velocityX, velocityY, velocityZ, damage, 0, null, 0, punch, flame));
        refreshMobViews();
        return id;
    }

    synchronized boolean launch(World world, SteorraPlayer owner, SplashPotion potion, long epoch,
                                float yaw, float pitch, java.util.function.BooleanSupplier consume) {
        if (projectiles.size() >= MAX_ACTIVE_PROJECTILES || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return false;
        double heading = Math.toRadians(yaw);
        double elevation = Math.toRadians(pitch - (potion == null ? 0 : 20));
        double speed = potion == null ? 1.5 : 0.5;
        float horizontal = (float) (speed * Math.cos(elevation));
        if (!consume.getAsBoolean()) return false;
        long id = nextProjectileId++;
        projectiles.put(id, new Projectile(id, world, owner.entityRuntimeId(), owner.x(), owner.y() - 0.1F, owner.z(),
                (float) -Math.sin(heading) * horizontal, (float) (-Math.sin(elevation) * speed),
                (float) Math.cos(heading) * horizontal, 0, 0, potion, epoch, 0, false));
        refreshMobViews();
        return true;
    }

    public synchronized boolean launchProjectile(SteorraPlayer owner, String model, float speed,
                                                 java.util.function.LongPredicate commit) {
        if (!Set.of("minecraft:egg", "minecraft:snowball", "minecraft:fishing_hook").contains(model)
                || !Float.isFinite(speed) || speed <= 0 || speed > 4 || projectiles.size() >= MAX_ACTIVE_PROJECTILES
                || !owner.initialized() || owner.closed() || !owner.alive()) return false;
        double heading = Math.toRadians(owner.yaw()), elevation = Math.toRadians(owner.pitch());
        float horizontal = (float) (speed * Math.cos(elevation));
        long id = nextProjectileId++;
        var shot = new Projectile(id, owner.world(), owner.entityRuntimeId(), owner.x(), owner.y() - 0.1F, owner.z(),
                (float) -Math.sin(heading) * horizontal, (float) (-Math.sin(elevation) * speed),
                (float) Math.cos(heading) * horizontal, 0, 0, null, 0, 0, false, model);
        if (!commit.test(id)) return false;
        projectiles.put(id, shot);
        refreshMobViews();
        return true;
    }

    synchronized List<Projectile> projectiles() { return List.copyOf(projectiles.values()); }

    synchronized List<FishingHook> hooks() { return List.copyOf(hooks.values()); }

    synchronized FishingHook useRod(BedrockSession session, float yaw, float pitch) {
        var owner = players.get(session);
        var hook = hooks.remove(session);
        if (hook == null && owner != null && Float.isFinite(yaw) && Float.isFinite(pitch)) {
            var cast = FishingHook.cast(nextProjectileId++, owner, yaw, pitch);
            if (cast.valid(owner)) hooks.put(session, cast);
        }
        refreshMobViews();
        return hook != null && hook.valid(owner) && hook.biteTicks() > 0 && hook.inWater() ? hook : null;
    }

    synchronized void clearHook(BedrockSession session) {
        if (hooks.remove(session) != null) refreshMobViews();
    }

    private boolean tickHooks() {
        boolean changed = false;
        var iterator = hooks.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var previous = entry.getValue();
            var next = previous.valid(players.get(entry.getKey())) ? previous.tick() : null;
            if (next == null) iterator.remove();
            else entry.setValue(next);
            if (next == null || next.body() != previous.body() || next.displayY() != previous.displayY()) changed = true;
        }
        return changed;
    }

    public void tickExperience(BuildingStorage storage, List<SteorraPlayer> online) {
        for (var collector : storage.tickExperience(online)) {
            var session = shooter(storage.world(), collector.entityRuntimeId());
            if (session != null) session.scheduleExperienceSync(collector);
        }
    }

    public synchronized void tickProjectiles() {
        boolean hooksChanged = tickHooks();
        if (projectiles.isEmpty()) {
            if (hooksChanged) refreshMobViews();
            return;
        }
        var viewers = snapshot();
        var livingMobs = mobs.snapshot();
        var updated = new LinkedHashMap<Long, Projectile>();
        for (var shot : projectiles.values()) {
            if (shot.world().closed() || !PlayerCollision.insideHorizontalBounds(shot.x(), shot.z())
                    || shot.y() < shot.world().settings().minY() || shot.y() >= shot.world().settings().maxY() + 1
                    || Math.abs(shot.velocityX()) > 16 || Math.abs(shot.velocityY()) > 16 || Math.abs(shot.velocityZ()) > 16
                    || shot.age() >= (shot.arrow() ? 1200 : 200)) continue;
            var trace = new ProjectileTrace(shot);
            for (var mob : livingMobs) {
                if (mob.world() == shot.world() && mob.runtimeId() != shot.ownerId() && mob.health() > 0)
                    trace.target(mob.runtimeId(), true, mob.x(), mob.feetY(), mob.z(), mob.width(), mob.height());
            }
            for (var viewer : viewers) {
                if (viewer.world() != shot.world() || viewer.runtimeId() == shot.ownerId() || !viewer.canBeTargeted()) continue;
                var pos = viewer.position();
                trace.target(viewer.runtimeId(), false, pos.x(), pos.y() - BedrockProtocol.PLAYER_POSITION_OFFSET,
                        pos.z(), PlayerCollision.WIDTH, viewer.metadata().height());
            }
            if (resolveImpact(shot, trace) || trace.outside(1)) continue;
            boolean wet = trace.wet(1);
            float drag = wet ? (shot.arrow() ? 0.6F : 0.8F) : 0.99F;
            float gravity = shot.pearl() ? 0.03F : 0.05F;
            updated.put(shot.id(), new Projectile(shot.id(), shot.world(), shot.ownerId(), trace.x(1), trace.y(1), trace.z(1),
                    shot.velocityX() * drag, shot.velocityY() * drag - gravity, shot.velocityZ() * drag,
                    shot.damage(), shot.age() + 1, shot.potion(), shot.epoch(), shot.punch(), shot.flame() && !wet, shot.model()));
        }
        projectiles.clear();
        projectiles.putAll(updated);
        refreshMobViews();
    }

    private boolean resolveImpact(Projectile shot, ProjectileTrace trace) {
        for (var hit : trace.orderedHits()) {
            if (trace.outside(hit.time())) break;
            if (!allowProjectileHit(shot, hit.position(), hit.target())) {
                if (shot.model() != null) return true;
                continue;
            }
            if (shot.model() != null) return true;
            if (!shot.arrow()) {
                double t = hit.target() == 0 ? Math.max(0, hit.time() - 0.001) : hit.time();
                impact(shot, trace.x(t), trace.y(t), trace.z(t), hit.target());
            } else if (hit.mob()) {
                var owner = shooter(shot.world(), shot.ownerId());
                var archer = owner == null ? null : owner.player;
                var hitMob = mobs.hurt(new SpawnPoint(shot.world(), shot.x(), shot.y(), shot.z()),
                        hit.target(), System.nanoTime(), shot.damage(), ignored -> true, archer == null ? null : archer.uniqueId());
                if (hitMob.isPresent() && hitMob.get().health() == 0) {
                    if (owner != null) owner.scheduleMobExperience(hitMob.get());
                }
            } else if (hit.target() != 0) {
                var victim = shooter(shot.world(), hit.target());
                if (victim != null) victim.receiveProjectileHit(shot.world(), shot.ownerId(), shot.damage(),
                        shot.velocityX(), shot.velocityZ(), shot.punch(), shot.flame() && !trace.wet(hit.time()));
            }
            return true;
        }
        return false;
    }

    private void impact(Projectile shot, float x, float y, float z, long direct) {
        players.forEach((session, snapshot) -> {
            if (snapshot.world() != shot.world() || !snapshot.alive()) return;
            if (shot.pearl()) {
                if (snapshot.runtimeId() == shot.ownerId()) session.landPearl(shot, x, y, z);
            } else {
                var pos = snapshot.position();
                if (Math.abs(pos.x() - x) <= 64 && Math.abs(pos.z() - z) <= 64)
                    session.splash(shot, x, y, z, direct == snapshot.runtimeId());
            }
        });
    }

    private boolean allowProjectileHit(Projectile shot, BlockPosition position, long targetId) {
        if (eventBus == null) return true;
        var event = new ProjectileHitEvent(shot.world(), shot.id(), position, targetId);
        eventBus.call(event);
        return !event.isCancelled();
    }

    record Projectile(long id, World world, long ownerId, float x, float y, float z,
                 float velocityX, float velocityY, float velocityZ, int damage, int age, SplashPotion potion, long epoch, int punch, boolean flame, String model) {
        Projectile(long id, World world, long ownerId, float x, float y, float z,
                   float vx, float vy, float vz, int damage, int age, SplashPotion potion, long epoch, int punch, boolean flame) {
            this(id, world, ownerId, x, y, z, vx, vy, vz, damage, age, potion, epoch, punch, flame, null);
        }
        boolean arrow() { return damage > 0; }
        boolean pearl() { return model == null && !arrow() && potion == null; }
        String actor() {
            if (model != null) return model;
            return arrow() ? "minecraft:arrow" : pearl() ? "minecraft:ender_pearl" : "minecraft:splash_potion";
        }
    }

    private final java.util.concurrent.atomic.AtomicLong effectId = new java.util.concurrent.atomic.AtomicLong(1L << 48);

    public void showLightning(World world, BlockPosition pos) {
        long id = effectId.getAndIncrement();
        var bolt = new com.jaiden.steorra.core.network.bedrock.packet.AddActorPacket(id, "minecraft:lightning_bolt",
                pos.x() + 0.5f, pos.y(), pos.z() + 0.5f, 0, 0, 0, 1, 1, false, false);
        players.forEach((session, viewer) -> {
            if (viewer.world() != world || Math.abs(viewer.position().x() - pos.x()) > 96
                    || Math.abs(viewer.position().z() - pos.z()) > 96) return;
            session.transport.execute(() -> {
                if (session.transport.isClosed() || session.currentWorld != world || !session.chunks.isWatching(pos)) return;
                session.sendPacket(bolt, true);
                CompletableFuture.delayedExecutor(600, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> {
                    if (!session.transport.isClosed()) session.transport.execute(() -> {
                        if (!session.transport.isClosed() && session.currentWorld == world)
                            session.sendPacket(new com.jaiden.steorra.core.network.bedrock.packet.RemoveActorPacket(id), true);
                    });
                });
            });
        });
    }

    public void playItemBreakSound(SteorraPlayer player) {
        findSession(player.uniqueId()).ifPresent(session -> session.transport.execute(() -> {
            if (!session.canTravel(player)) return;
            var pos = new LevelSoundEventPacket.Position(player.x(), player.y(), player.z());
            var sound = new LevelSoundEventPacket("break", pos, -1, "minecraft:player", false, false,
                    player.entityUniqueId(), null);
            session.sendPacket(sound, true);
            relayVisible(session, sound);
        }));
    }

    public void applyMotion(SteorraPlayer player, float x, float y, float z) {
        if (!Float.isFinite(x + y + z) || x*x + y*y + z*z > 16) throw new IllegalArgumentException("Invalid motion");
        var world = player.world();
        findSession(player.uniqueId()).ifPresent(session -> session.transport.execute(() -> {
            if (!session.canTravel(player) || session.currentWorld != world || session.movement.awaitingTeleport) return;
            session.movement.sendMotion(x, y, z);
        }));
    }

    public boolean exchangePositions(SteorraPlayer a, SteorraPlayer b) {
        if (a == b || a.world() != b.world()) return false;
        var first = sessions.get(a.uniqueId());
        var second = sessions.get(b.uniqueId());
        if (first == null || second == null || !first.canTravel(a) || !second.canTravel(b)
                || first.movement.awaitingTeleport || second.movement.awaitingTeleport) return false;
        World world = first.currentWorld;
        var from = location(a);
        var to = location(b);
        if (!from.isInWorld(world) || !to.isInWorld(world) || !safe(world, from) || !safe(world, to)) return false;
        var left = new PlayerLocation(world, to.x(), to.y(), to.z(), from.yaw(), from.pitch());
        var right = new PlayerLocation(world, from.x(), from.y(), from.z(), to.yaw(), to.pitch());
        if (eventBus != null) {
            var one = new PlayerTeleportEvent(a, from, left);
            var two = new PlayerTeleportEvent(b, to, right);
            eventBus.call(one);
            if (one.isCancelled()) return false;
            eventBus.call(two);
            if (two.isCancelled()) return false;
        }
        boolean order = a.entityRuntimeId() < b.entityRuntimeId();
        synchronized (order ? a : b) {
            synchronized (order ? b : a) {
                if (!first.canTravel(a) || !second.canTravel(b) || !location(a).equals(from)
                        || !location(b).equals(to) || !safe(world, left) || !safe(world, right)) return false;
                a.updateInput(left.x(), left.y(), left.z(), left.pitch(), left.yaw(), left.yaw(), true, a.inputTick());
                b.updateInput(right.x(), right.y(), right.z(), right.pitch(), right.yaw(), right.yaw(), true, b.inputTick());
            }
        }
        first.finishExchange(a, left);
        second.finishExchange(b, right);
        return true;
    }

    private static PlayerLocation location(SteorraPlayer player) {
        return new PlayerLocation(player.world(), player.x(), player.y(), player.z(), player.yaw(), player.pitch());
    }

    private static boolean safe(World world, PlayerLocation pos) {
        return world.rules().containsPlayer(pos.x(), pos.z()) && PlayerCollision.safeStanding(
                world, pos.x(), pos.y() - BedrockProtocol.PLAYER_POSITION_OFFSET, pos.z());
    }

    public void rotate(SteorraPlayer player, float degrees) {
        if (!Float.isFinite(degrees)) throw new IllegalArgumentException("Invalid rotation");
        var world = player.world();
        findSession(player.uniqueId()).ifPresent(session -> session.transport.execute(() -> {
            if (!session.canTravel(player) || session.currentWorld != world) return;
            float yaw = (player.yaw() + degrees) % 360;
            player.updateInput(player.x(), player.y(), player.z(), player.pitch(), yaw, yaw, player.onGround(), player.inputTick());
            session.movement.sendTeleport(player.inputTick());
            session.publishPlayerState();
        }));
    }

    public void refreshInventory(SteorraPlayer player) {
        findSession(player.uniqueId()).ifPresent(session -> session.transport.execute(() -> {
            if (!session.canTravel(player) || !session.buildingReady()) return;
            session.inventory.sendBuildingInventory(false);
            session.inventory.sendArmorInventory();
            session.sendPacket(session.inventory.armorEquipment(), true);
            session.publishPlayerState();
        }));
    }

    public void previewBlocks(SteorraPlayer player, World world, List<BlockPosition> positions, int stateId, int millis) {
        if (positions.size() > 64 || millis < 1 || millis > 5000) throw new IllegalArgumentException("Invalid block preview");
        var blocks = List.copyOf(positions);
        world.blockStates().state(stateId);
        findSession(player.uniqueId()).ifPresent(session -> session.transport.execute(() -> {
            if (!session.canTravel(player) || session.currentWorld != world) return;
            var shown = new java.util.ArrayList<BlockPosition>();
            for (var pos : blocks) {
                if (pos.y() < world.settings().minY() || pos.y() > world.settings().maxY()
                        || !session.chunks.isWatching(pos) || world.loadedChunk(pos.x() >> 4, pos.z() >> 4).isEmpty()
                        || !"minecraft:air".equals(world.blockState(pos.x(), pos.y(), pos.z()).identifier())) continue;
                session.chunks.sendAuthoritativeBlock(pos, stateId);
                shown.add(pos);
            }
            if (shown.isEmpty()) return;
            CompletableFuture.delayedExecutor(millis, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> {
                if (session.transport.isClosed()) return;
                session.transport.execute(() -> {
                    if (session.transport.isClosed() || session.currentWorld != world || world.closed()) return;
                    for (var pos : shown) if (session.chunks.isWatching(pos)) session.chunks.sendAuthoritativeBlock(pos);
                });
            });
        }));
    }

    public void signChanged(World world, BlockPosition pos) {
        players.forEach((session, viewer) -> {
            if (viewer.world() == world) session.scheduleSignUpdate(world, pos);
        });
    }

    void join(BedrockSession session, Snapshot snapshot) {
        players.put(session, snapshot);
        sessions.put(snapshot.entry().uuid(), session);
        refreshViews();
        announce(snapshot, "multiplayer.player.joined");
    }

    void update(BedrockSession session, Snapshot snapshot) {
        Snapshot previous = players.replace(session, snapshot);
        if (previous == null || previous.equals(snapshot)) return;
        if (!snapshot.sameAppearanceAndChunk(previous)) {
            refreshViews();
            return;
        }
        if (snapshot.position().equals(previous.position())) return;
        session.tracking.broadcastMovement(this, System.nanoTime());
    }

    void notifyMovement(BedrockSession session) {
        var snapshot = players.get(session);
        if (snapshot == null || !snapshot.alive() || snapshot.gameMode() == 6) return;
        players.forEach((viewer, state) -> {
            if (viewer != session && state.world() == snapshot.world()) viewer.tracking.scheduleMovement(session);
        });
    }

    void leave(BedrockSession session) {
        Snapshot leaving = players.remove(session);
        clearHook(session);
        if (leaving != null) {
            sessions.remove(leaving.entry().uuid(), session);
            refreshViews();
            announce(leaving, "multiplayer.player.left");
        }
    }

    List<Snapshot> snapshot() {
        return List.copyOf(players.values());
    }

    public CompletableFuture<Boolean> teleport(SteorraPlayer player, World world, BlockPosition feet,
                                               java.util.function.BooleanSupplier guard) {
        var result = new CompletableFuture<Boolean>();
        findSession(player.uniqueId()).ifPresentOrElse(
                session -> session.teleport(player, world, feet, guard, result),
                () -> result.complete(false));
        return result;
    }

    @Override public CompletableFuture<Boolean> logout(SteorraPlayer player, java.util.function.BooleanSupplier guard) {
        var result = new CompletableFuture<Boolean>();
        findSession(player.uniqueId()).ifPresentOrElse(
                session -> session.logout(player, guard, result), () -> result.complete(false));
        return result;
    }

    @Override public CompletableFuture<java.util.OptionalInt> show(SteorraPlayer player,
            com.jaiden.steorra.api.plugin.PluginScreen screen) {
        var result = new CompletableFuture<java.util.OptionalInt>();
        findSession(player.uniqueId()).ifPresentOrElse(session -> session.show(player, screen, result),
                () -> result.complete(java.util.OptionalInt.empty()));
        return result;
    }

    @Override public boolean hasPermission(SteorraPlayer player, String node) {
        return findSession(player.uniqueId()).map(session -> session.hasPermission(player, node)).orElse(false);
    }

    @Override public void applyEffect(SteorraPlayer player, SplashPotion effect, int ticks) {
        findSession(player.uniqueId()).ifPresent(session -> session.applyEffect(player, effect, ticks));
    }

    public CompletableFuture<Boolean> transferPlayer(SteorraPlayer player, World target) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(target, "target");
        var result = new CompletableFuture<Boolean>();
        for (var entry : players.entrySet()) {
            if (entry.getValue().runtimeId() == player.entityRuntimeId()) {
                entry.getKey().transferToWorld(player, target, result::complete);
                return result;
            }
        }
        result.complete(false);
        return result;
    }

    public CompletableFuture<Stack> giveItem(SteorraPlayer player, Stack stack) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(stack, "stack");
        var result = new CompletableFuture<Stack>();
        for (var entry : players.entrySet()) {
            if (entry.getValue().runtimeId() == player.entityRuntimeId()) {
                entry.getKey().giveItem(player, stack, result::complete);
                return result;
            }
        }
        result.complete(stack);
        return result;
    }

    public void tickHazards() {
        players.keySet().forEach(BedrockSession::scheduleHazardTick);
    }

    public void applyExplosion(World world, float x, float y, float z, float power) {
        players.keySet().forEach(session -> session.receiveExplosion(world, x, y, z, power));
        var source = new SpawnPoint(world, x, y, z);
        boolean changed = false;
        for (var mob : mobs.snapshot()) {
            if (mob.world() != world || mob.health() == 0) continue;
            double distance = Math.sqrt(Math.pow(mob.x() - x, 2) + Math.pow(mob.feetY() - y, 2)
                    + Math.pow(mob.z() - z, 2));
            if (distance >= power * 2 || !PlayerCollision.unobstructed(world, x, y, z,
                    mob.x(), mob.feetY() + mob.height() * 0.5F, mob.z())) continue;
            int damage = Math.max(1, (int) Math.ceil((1 - distance / (power * 2)) * power * 5));
            var result = mobs.hurt(source, mob.runtimeId(), System.nanoTime(), damage, ignored -> true);
            changed |= result.isPresent();
        }
        if (changed) refreshMobViews();
    }

    @Override
    public boolean active(World world, BlockPosition position) {
        return snapshot().stream().filter(player -> player.world() == world && player.alive()
                && player.gameMode() != 6).anyMatch(player -> {
            var feet = player.spawnPoint();
            double dx = feet.x() - (position.x() + 0.5), dy = feet.feetY() - (position.y() + 0.5);
            double dz = feet.z() - (position.z() + 0.5);
            return dx * dx + dy * dy + dz * dz <= 16 * 16;
        });
    }

    @Override
    public int nearby(World world, BlockPosition position, MobSpecies species) {
        int count = 0;
        for (var mob : mobs.snapshot()) {
            if (mob.world() == world && mob.health() > 0 && mob.species() == species
                    && Math.abs(mob.x() - (position.x() + 0.5F)) <= 4
                    && Math.abs(mob.feetY() - position.y()) <= 4
                    && Math.abs(mob.z() - (position.z() + 0.5F)) <= 4) count++;
        }
        return count;
    }

    @Override
    public boolean canSpawn(World world, BlockPosition position, MobSpecies species, float x, float y, float z) {
        int blockX = (int) Math.floor(x), blockY = (int) Math.floor(y), blockZ = (int) Math.floor(z);
        if (!PlayerCollision.insideHorizontalBounds(x, z)
                || blockY < world.settings().minY() + 1 || blockY + 2 > world.settings().maxY()
                || world.loadedChunk(Math.floorDiv(blockX, 16), Math.floorDiv(blockZ, 16)).isEmpty()
                || species.hostile() && WorldLight.sample(world, blockX, blockY + 1, blockZ).brightness() > 7)
            return false;
        return mobs.canSpawnFromSpawner(species, world, x, y, z);
    }

    @Override
    public boolean spawn(World world, BlockPosition position, MobSpecies species, float x, float y, float z) {
        if (!mobs.spawnFromSpawner(species, world, x, y, z)) return false;
        refreshMobViews();
        return true;
    }

    void trackChunkStream(BedrockSession session, boolean pending) {
        if (pending) chunkStreams.add(session);
        else chunkStreams.remove(session);
    }

    public void streamChunks() {
        chunkStreams.forEach(BedrockSession::scheduleChunkStream);
    }

    public void syncWorldTime() {
        players.keySet().forEach(BedrockSession::syncWorldTime);
    }

    List<MobManager.Mob> mobs() {
        return mobs.snapshot();
    }

    public void loadRaisedCows(World world, Path file) {
        mobs.loadRaisedCows(world, file);
    }

    public void saveRaisedCows() {
        mobs.saveRaisedCows();
    }

    public void tickMobs(long tick, boolean naturalSpawns) {
        tickMobs(tick, naturalSpawns, false);
    }

    public void tickMobs(long tick, boolean naturalSpawns, boolean hostileSpawns) {
        if (tick % MobManager.UPDATE_INTERVAL != 0) return;
        boolean spawnDue = (naturalSpawns || hostileSpawns) && tick % MobManager.NATURAL_SPAWN_INTERVAL == 0;
        if (tick % 20 == 0) {
            for (var viewer : snapshot())
                if (viewer.alive() && viewer.world().settings().dimensionId() == 2)
                    mobs.startEndBattle(viewer.world());
        }
        boolean hasMobs = !mobs.snapshot().isEmpty();
        if (!hasMobs && !spawnDue) return;
        var viewers = snapshot();
        var targets = hasMobs ? viewers.stream().filter(viewer -> viewer.alive() && viewer.gameMode() != 6)
                .filter(viewer -> MobSpecies.isFeedItem(viewer.equipment().item().itemId()))
                .map(viewer -> new FollowTarget(viewer.spawnPoint(), viewer.equipment().item().itemId())).toList()
                : List.<FollowTarget>of();
        var hostileTargets = mobs.snapshot().stream().anyMatch(mob -> mob.species().hostile())
                ? viewers.stream().filter(Snapshot::canBeTargeted).map(Snapshot::hostileTarget).toList()
                : List.<HostileTarget>of();
        var strikes = new java.util.ArrayList<MobManager.Strike>();
        boolean changed = hasMobs && mobs.tick(cow -> viewers.stream().anyMatch(viewer -> {
            if (viewer.world() != cow.world() || !viewer.alive()) return false;
            double dx = viewer.position().x() - cow.x();
            double dy = viewer.position().y() - cow.feetY();
            double dz = viewer.position().z() - cow.z();
            return dx * dx + dy * dy + dz * dz <= 64 * 64;
        }), targets, hostileTargets, strikes::add);
        if (spawnDue) {
            if (naturalSpawns) changed |= tryNaturalSpawn(viewers, false);
            if (hostileSpawns) changed |= tryNaturalSpawn(viewers, true);
        }
        if (changed) refreshMobViews();
        for (var strike : strikes) {
            players.forEach((session, viewer) -> {
                if (viewer.runtimeId() == strike.targetRuntimeId()) session.receiveMobStrike(strike.mobRuntimeId());
            });
        }
    }

    private boolean tryNaturalSpawn(List<Snapshot> viewers, boolean hostile) {
        var eligible = viewers.stream().filter(viewer -> viewer.alive() && SteorraPlayer.isSurvivalOrAdventure(viewer.gameMode()))
                .toList();
        if (eligible.isEmpty()) return false;
        var anchor = eligible.get(Math.floorMod(hostile ? hostileSpawnCursor++ : spawnCursor++, eligible.size()));
        var players = viewers.stream().filter(viewer -> viewer.alive() && viewer.world() == anchor.world())
                .map(Snapshot::spawnPoint).toList();
        return mobs.spawnNaturally(anchor.spawnPoint(), players, hostile);
    }

    @Override public Optional<com.jaiden.steorra.api.plugin.PluginEntity> spawn(
            com.jaiden.steorra.api.plugin.PluginEntity.Type type, World world, float x, float y, float z) {
        return mobs.spawnCustom(type, world, x, y, z, this::refreshMobViews);
    }

    public boolean summonCow(World world, float x, float feetY, float z) {
        return summon(MobSpecies.COW, world, x, feetY, z);
    }

    public boolean summon(MobSpecies species, World world, float x, float feetY, float z) {
        if (!mobs.spawn(species, world, x, feetY, z)) return false;
        refreshMobViews();
        return true;
    }

    Optional<MobManager.Mob> attackMob(Snapshot attacker, long runtimeId, long now, BuildingStorage storage) {
        return attackMob(attacker, runtimeId, now, storage, Stack.EMPTY);
    }

    Optional<MobManager.Mob> attackMob(Snapshot attacker, long runtimeId, long now,
                                       BuildingStorage storage, Stack weapon) {
        int damage = ItemRegistry.meleeDamage(attacker.equipment().item().itemId());
        damage = BedrockMelee.baseDamage(attacker, damage, now);
        var target = mobs.snapshot().stream().filter(mob -> mob.runtimeId() == runtimeId).findFirst().orElse(null);
        if (target != null && weapon.count() > 0)
            damage = EnchantmentRegistry.global().attackDamage(weapon, target.species().identifier(), damage);
        if (damage <= 0) return Optional.empty();
        return damageMob(attacker, runtimeId, now, storage, weapon, damage, mob -> BedrockMelee.canHit(attacker, mob));
    }

    void reflectThorns(Snapshot defender, long runtimeId, int damage, BuildingStorage storage) {
        damageMob(defender, runtimeId, System.nanoTime(), storage, Stack.EMPTY, damage, mob -> mob.species().hostile());
    }

    private Optional<MobManager.Mob> damageMob(Snapshot attacker, long runtimeId, long now, BuildingStorage storage,
                                                Stack weapon, int damage, java.util.function.Predicate<MobManager.Mob> canHit) {
        var damaged = mobs.hurt(attacker.spawnPoint(), runtimeId, now, damage, canHit, attacker.entry().uuid());
        if (damaged.isEmpty()) return damaged;
        var cow = damaged.get();
        if (!cow.custom() && cow.health() == 0 && !cow.baby() && storage != null && storage.world() == cow.world()) {
            if (attacker.canBeTargeted()) storage.dropMobExperience(cow);
            storage.dropAnimalLoot(cow.species(), cow.x(), cow.feetY() + 0.25F, cow.z(),
                    weapon.count() == 0 ? 0 : EnchantmentRegistry.level(weapon, "looting"));
        }
        refreshMobViews();
        return damaged;
    }

    boolean feedMob(Snapshot player, long runtimeId, int itemId, BooleanSupplier useFood) {
        if (!mobs.feed(player.world(), runtimeId, itemId, cow -> BedrockMelee.canReachMob(player, cow), useFood)) return false;
        refreshMobViews();
        return true;
    }

    private void refreshMobViews() {
        players.keySet().forEach(BedrockSession::scheduleMobViewRefresh);
    }

    public boolean summonNear(MobSpecies species, UUID playerId) {
        var viewer = players.values().stream().filter(player -> player.entry().uuid().equals(playerId)
                && player.alive()).findFirst().orElse(null);
        if (viewer == null) return false;
        float x = (float) Math.floor(viewer.position().x()) + 0.5F;
        float y = (float) Math.floor(viewer.position().y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.01F);
        float z = (float) Math.floor(viewer.position().z()) + 0.5F;
        for (int dy = 0; dy >= -2; dy--) {
            if (summon(species, viewer.world(), x + 2, y + dy, z) || summon(species, viewer.world(), x - 2, y + dy, z)
                    || summon(species, viewer.world(), x, y + dy, z + 2) || summon(species, viewer.world(), x, y + dy, z - 2)) {
                return true;
            }
        }
        return false;
    }

    BedrockSession shooter(World world, long runtimeId) {
        for (var entry : players.entrySet()) {
            var snapshot = entry.getValue();
            if (snapshot.world() == world && snapshot.runtimeId() == runtimeId) return entry.getKey();
        }
        return null;
    }

    Snapshot snapshotOf(BedrockSession session) {
        return players.get(session);
    }

    void attack(BedrockSession source, World world, long targetRuntimeId) {
        for (var entry : players.entrySet()) {
            Snapshot target = entry.getValue();
            if (target.world() == world && target.runtimeId() == targetRuntimeId) {
                entry.getKey().receiveMelee(source, world);
                return;
            }
        }
    }

    public Optional<BedrockSession> findSession(UUID playerId) {
        return Optional.ofNullable(sessions.get(playerId));
    }

    public void setSidebar(UUID playerId, Sidebar sidebar) {
        var session = sessions.get(playerId);
        if (session != null) session.setSidebar(sidebar);
    }

    public void refreshOperatorPermissions(String xuid) {
        players.forEach((session, snapshot) -> {
            if (snapshot.entry().xuid().equals(xuid)) session.refreshOperatorPermissions();
        });
    }

    public void sendMessage(UUID playerId, String message) {
        findSession(playerId).ifPresent(session -> {
            var snapshot = players.get(session);
            if (snapshot != null) session.relayText(snapshot.world(), TextPacket.raw(message));
        });
    }

    public void broadcast(String message) {
        players.forEach((session, snapshot) -> session.relayText(snapshot.world(), TextPacket.raw(message)));
    }

    public void refreshCommands() {
        players.keySet().forEach(BedrockSession::refreshAvailableCommands);
    }

    void relayVisible(BedrockSession source, BedrockPacket packet) {
        Snapshot sender = players.get(source);
        if (sender == null || !sender.alive() || sender.gameMode() == 6) return;
        players.forEach((viewer, player) -> {
            if (viewer == source || player.world() != sender.world()) return;
            viewer.transport.execute(() -> {
                if (!viewer.transport.isClosed() && viewer.currentWorld == sender.world()
                        && viewer.pendingWorldChange == null && viewer.tracking.playerView.sees(sender.runtimeId()))
                    viewer.sendPacket(packet, true);
            });
        });
    }

    void sendEquippedEmotes(BedrockSession viewer, AddPlayerPacket added) {
        var source = sessions.get(added.uuid());
        var equipped = source == null ? null : source.client.equipped;
        if (equipped != null && equipped.runtimeId() == added.runtimeId()) viewer.sendPacket(equipped, true);
    }

    void swing(BedrockSession source, AnimatePacket animation) {
        Snapshot sender = players.get(source);
        if (sender == null) return;
        players.forEach((viewer, player) -> {
            if (viewer != source && sender.world() == player.world()) viewer.relaySwing(sender.world(), animation);
        });
    }

    void relayVitalEvent(World world, BedrockSession source, ActorEventPacket event) {
        players.forEach((viewer, snapshot) -> {
            if (viewer != source && world == snapshot.world()) viewer.relayVitalEvent(world, event);
        });
    }

    void chat(BedrockSession source, String message) {
        Snapshot sender = players.get(source);
        if (sender == null) return;
        TextPacket chat = TextPacket.chat(sender.entry().username(), message, sender.entry().xuid());
        TextPacket echo = TextPacket.chat(sender.entry().username(), message, "");
        players.forEach((viewer, player) -> {
            if (sender.world() == player.world()) viewer.relayText(sender.world(), viewer == source ? echo : chat);
        });
    }

    private void announce(Snapshot source, String translation) {
        TextPacket text = TextPacket.announcement(translation, source.entry().username());
        players.forEach((viewer, player) -> {
            if (source.world() == player.world()) viewer.relayText(source.world(), text);
        });
    }

    private void refreshViews() {
        players.keySet().forEach(BedrockSession::schedulePlayerViewRefresh);
    }

    record Snapshot(World world, PlayerListPacket.Entry entry, long runtimeId, int gameMode, boolean alive,
                    Position position, PlayerActorDataPacket metadata, BedrockInventory.Equipment equipment,
                    BedrockInventory.ArmorEquipment armor, long descendingSince, int strength, int weakness) {
        boolean sameAppearanceAndChunk(Snapshot other) {
            return world == other.world && runtimeId == other.runtimeId && gameMode == other.gameMode
                    && alive == other.alive && position.chunk().equals(other.position.chunk())
                    && entry.equals(other.entry) && metadata.equals(other.metadata)
                    && equipment.equals(other.equipment) && armor.equals(other.armor);
        }

        boolean canBeTargeted() {
            return alive && SteorraPlayer.isSurvivalOrAdventure(gameMode);
        }

        HostileTarget hostileTarget() {
            var feet = spawnPoint();
            float eyeY = feet.feetY() + (metadata.swimming() ? 0.4F : metadata.crouching() ? 1.27F : 1.62F);
            return new HostileTarget(runtimeId, feet, eyeY);
        }

        SpawnPoint spawnPoint() {
            return new SpawnPoint(world, position.x(), position.y() - BedrockProtocol.PLAYER_POSITION_OFFSET, position.z());
        }

        static Snapshot capture(SteorraPlayer player, PlayerActorDataPacket data) {
            return capture(player, data, BedrockInventory.ItemStack.EMPTY, 0);
        }

        static Snapshot capture(SteorraPlayer player, PlayerActorDataPacket data,
                                BedrockInventory.ItemStack heldItem, int slot) {
            return capture(player, data, heldItem, slot, new BedrockInventory.ArmorEquipment(player.entityRuntimeId(),
                    java.util.Collections.nCopies(4, BedrockInventory.ItemStack.EMPTY)), 0, 0, 0, null);
        }

        static Snapshot capture(SteorraPlayer player, PlayerActorDataPacket data,
                                BedrockInventory.ItemStack heldItem, int slot, BedrockInventory.ArmorEquipment armor, long descendingSince, int strength, int weakness,
                                PlayerSkinPacket.Skin skin) {
            Objects.requireNonNull(data, "metadata");
            var metadata = new PlayerActorDataPacket(player.entityRuntimeId(), data.breathing(), data.air(),
                    player.gameMode() == 6, data.sprinting(), data.crouching(), data.swimming(), data.height(), 0, true,
                    data.usingItem(), data.burning(), data.hideArmor());
            var position = new Position(player.x(), player.y(), player.z(), player.pitch(), player.yaw(),
                    player.headYaw(), player.onGround(), new ChunkPos(player.chunkX(), player.chunkZ()));
            return new Snapshot(player.world(), new PlayerListPacket.Entry(player.uniqueId(), player.entityUniqueId(),
                    player.username(), player.xuid(), skin), player.entityRuntimeId(), player.gameMode(), player.alive(), position, metadata,
                    new BedrockInventory.Equipment(player.entityRuntimeId(), heldItem, slot, slot,
                            BedrockInventory.PLAYER_INVENTORY), armor, descendingSince, strength, weakness);
        }

        AddPlayerPacket addPlayer() {
            return new AddPlayerPacket(entry.uuid(), entry.username(), runtimeId, entry.uniqueId(),
                    position.x(), position.y(), position.z(), position.pitch(), position.yaw(), position.headYaw(),
                    gameMode, metadata, equipment.item());
        }

        MovePlayerPacket movePlayer(long tick) {
            return new MovePlayerPacket(runtimeId, position.x(), position.y(), position.z(), position.pitch(),
                    position.yaw(), position.headYaw(), MovePlayerPacket.PositionMode.NORMAL,
                    position.onGround(), 0, null, tick);
        }
    }

    record Position(float x, float y, float z, float pitch, float yaw, float headYaw,
                    boolean onGround, ChunkPos chunk) {}
}
