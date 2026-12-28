package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.ChunkPos;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.plugin.PluginEntity;
import com.jaiden.steorra.core.world.generator.DimensionGenerator;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.EntitySpawnEvent;
import com.jaiden.steorra.api.event.EntityDamageEvent;
import com.jaiden.steorra.api.event.EntityDeathEvent;
import com.jaiden.steorra.api.event.EntityDespawnEvent;
import com.jaiden.steorra.api.event.EntityTargetEvent;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.gameplay.MobNavigation.Point;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Consumer;
import java.nio.file.Path;

public final class MobManager {
    public static final int UPDATE_INTERVAL = 2;
    public static final int NATURAL_SPAWN_INTERVAL = 20 * 5;
    private static final int MAX_ANIMALS = 32;
    private static final int MAX_MOBS_WITH_SPAWNERS = 128;
    private static final int NEARBY_ANIMAL_LIMIT = 4;
    private static final int NEARBY_ZOMBIE_LIMIT = 3;
    private static final float CHASE_STEP = 0.105F * UPDATE_INTERVAL;
    private static final int ZOMBIE_ATTACK_INTERVAL = 24;
    private static final int HERD_RADIUS = 32;
    private static final int MIN_SPAWN_DISTANCE = 8;
    private static final int MAX_SPAWN_DISTANCE = 20;
    private static final int SPAWN_HEIGHT_RANGE = 8;
    private static final int SPAWN_ATTEMPTS = 16;
    private static final int INACTIVE_TICKS = 20 * 60;
    private static final int DEATH_TICKS = 20;
    static final int LOVE_TICKS = 20 * 30;
    static final int BREED_COOLDOWN_TICKS = 20 * 60 * 5;
    static final int GROW_TICKS = 20 * 60 * 20;
    private static final int BREED_RANGE = 4;
    private static final float STEP = 0.05F * UPDATE_INTERVAL;
    private static final float FOLLOW_STEP = 0.08F * UPDATE_INTERVAL;
    private static final float FLEE_STEP = 0.12F * UPDATE_INTERVAL;
    private static final int FLEE_TICKS = 20 * 2;
    private static final float ROAM_RADIUS = 8;

    private long nextId = 1L << 41;
    private final List<MobState> animals = new ArrayList<>();
    private final SplittableRandom random = new SplittableRandom();
    private volatile List<Mob> snapshot = List.of();
    private World savedWorld;
    private Path saveFile;
    private EventBus eventBus;
    private int routeSearchesLeft;

    public void setEventBus(EventBus eventBus) { this.eventBus = eventBus; }

    public List<Mob> snapshot() {
        return snapshot;
    }

    public synchronized boolean startEndBattle(World world) {
        if (world.closed() || world.settings().dimensionId() != 2
                || !(world.generator() instanceof DimensionGenerator generator)
                || generator.battle().health() == 0) return false;
        for (var state : animals)
            if (state.mob.world() == world && state.mob.species() == MobSpecies.ENDER_DRAGON) return false;
        if (!addMob(MobSpecies.ENDER_DRAGON, world, 0.5F, 80, 0.5F, false)) return false;
        publish();
        return true;
    }

    public synchronized boolean spawnCow(World world, float x, float feetY, float z) {
        return spawn(MobSpecies.COW, world, x, feetY, z);
    }

    public synchronized boolean spawn(MobSpecies species, World world, float x, float feetY, float z) {
        if (species == MobSpecies.ENDER_DRAGON || animals.size() >= MAX_ANIMALS || !canStand(species, world, x, feetY, z, false)
                || !addMob(species, world, x, feetY, z, false)) return false;
        publish();
        return true;
    }

    public synchronized boolean canSpawnFromSpawner(MobSpecies species, World world,
                                                    float x, float feetY, float z) {
        if (species == null || species == MobSpecies.ENDER_DRAGON || animals.size() >= MAX_MOBS_WITH_SPAWNERS
                || !canStand(species, world, x, feetY, z, false)) return false;
        for (var existing : animals) {
            var mob = existing.mob;
            float radius = (mob.width() + species.width()) / 2;
            if (mob.health() > 0 && mob.world() == world
                    && mob.feetY() < feetY + species.height()
                    && feetY < mob.feetY() + mob.height()
                    && Math.abs(mob.x() - x) < radius && Math.abs(mob.z() - z) < radius) return false;
        }
        return true;
    }

    public synchronized boolean spawnFromSpawner(MobSpecies species, World world,
                                                 float x, float feetY, float z) {
        if (!canSpawnFromSpawner(species, world, x, feetY, z)
                || !addMob(species, world, x, feetY, z, false)) return false;
        publish();
        return true;
    }

    public synchronized boolean spawnNaturally(SpawnPoint anchor, List<SpawnPoint> players) {
        return spawnNaturally(anchor, players, false);
    }

    public synchronized boolean spawnNaturally(SpawnPoint anchor, List<SpawnPoint> players, boolean hostile) {
        if (animals.size() >= MAX_ANIMALS) return false;
        World world = anchor.world();
        if (herdIsFull(world, anchor.x(), anchor.z(), hostile)) return false;
        MobSpecies species = hostile ? MobSpecies.ZOMBIE
                : nearbyMobs(world, anchor.x(), anchor.z(), MobSpecies.COW)
                <= nearbyMobs(world, anchor.x(), anchor.z(), MobSpecies.CHICKEN) ? MobSpecies.COW : MobSpecies.CHICKEN;
        for (int attempt = 0; attempt < SPAWN_ATTEMPTS; attempt++) {
            int x = (int) Math.floor(anchor.x()) + random.nextInt(-MAX_SPAWN_DISTANCE, MAX_SPAWN_DISTANCE + 1);
            int z = (int) Math.floor(anchor.z()) + random.nextInt(-MAX_SPAWN_DISTANCE, MAX_SPAWN_DISTANCE + 1);
            float centerX = x + 0.5F;
            float centerZ = z + 0.5F;
            double distance = distanceSquared(centerX, centerZ, anchor.x(), anchor.z());
            if (distance < MIN_SPAWN_DISTANCE * MIN_SPAWN_DISTANCE
                    || distance > MAX_SPAWN_DISTANCE * MAX_SPAWN_DISTANCE
                    || !PlayerCollision.insideHorizontalBounds(centerX, centerZ)
                    || herdIsFull(world, centerX, centerZ, hostile)
                    || players.stream().anyMatch(player -> player.world() == world
                    && distanceSquared(centerX, centerZ, player.x(), player.z()) < MIN_SPAWN_DISTANCE * MIN_SPAWN_DISTANCE)) {
                continue;
            }
            var feetY = hostile ? darkSurface(anchor, x, z) : grassSurface(anchor, x, z);
            if (feetY != null && addMob(species, world, centerX, feetY, centerZ, false)) {
                publish();
                return true;
            }
        }
        return false;
    }

    private boolean herdIsFull(World world, float x, float z, boolean hostile) {
        if (hostile) return nearbyMobs(world, x, z, MobSpecies.ZOMBIE) >= NEARBY_ZOMBIE_LIMIT;
        return nearbyMobs(world, x, z, MobSpecies.COW) + nearbyMobs(world, x, z, MobSpecies.CHICKEN) >= NEARBY_ANIMAL_LIMIT;
    }

    private int nearbyMobs(World world, float x, float z, MobSpecies species) {
        int nearby = 0;
        for (var state : animals) {
            Mob mob = state.mob;
            if (mob.health() == 0 || mob.world() != world || species != null && mob.species() != species
                    || distanceSquared(mob.x(), mob.z(), x, z) > HERD_RADIUS * HERD_RADIUS) continue;
            nearby++;
        }
        return nearby;
    }

    private static Integer grassSurface(SpawnPoint anchor, int x, int z) {
        var world = anchor.world();
        var loaded = world.loadedChunk(chunkAt(x), chunkAt(z));
        if (loaded.isEmpty()) return null;
        var chunk = loaded.get();
        int localX = Math.floorMod(x, 16);
        int localZ = Math.floorMod(z, 16);
        int referenceY = (int) Math.floor(anchor.feetY());
        int top = Math.min(chunk.maxY() - 1, referenceY + SPAWN_HEIGHT_RANGE);
        int bottom = Math.max(chunk.minY() + 1, referenceY - SPAWN_HEIGHT_RANGE);
        int air = chunk.airStateId();
        var registry = world.blockStates();
        for (int y = top; y >= bottom; y--) {
            if (chunk.blockStateId(localX, y, localZ) == air && chunk.blockStateId(localX, y + 1, localZ) == air
                    && chunk.blockState(localX, y - 1, localZ, registry).identifier().equals("minecraft:grass_block")) {
                return y;
            }
        }
        return null;
    }

    private static Integer darkSurface(SpawnPoint anchor, int x, int z) {
        var world = anchor.world();
        var loaded = world.loadedChunk(chunkAt(x), chunkAt(z));
        if (loaded.isEmpty()) return null;
        var chunk = loaded.get();
        int lx = Math.floorMod(x, 16), lz = Math.floorMod(z, 16);
        int reference = (int) Math.floor(anchor.feetY());
        int air = chunk.airStateId();
        for (int y = Math.min(chunk.maxY() - 1, reference + SPAWN_HEIGHT_RANGE);
             y >= Math.max(chunk.minY() + 1, reference - SPAWN_HEIGHT_RANGE); y--) {
            if (chunk.blockStateId(lx, y, lz) != air || chunk.blockStateId(lx, y + 1, lz) != air
                    || chunk.blockStateId(lx, y - 1, lz) == air) continue;
            if (canStand(MobSpecies.ZOMBIE, world, x + 0.5F, y, z + 0.5F, false)
                    && WorldLight.isDark(world, x, y + 1, z)) return y;
        }
        return null;
    }

    private static boolean validCustomPosition(MobSpecies species, World world, float x, float y, float z) {
        return !world.closed() && Float.isFinite(y) && PlayerCollision.insideHorizontalBounds(x, z)
                && world.rules().containsPlayer(x, z) && y > world.settings().minY() && y < world.settings().maxY()
                && canStand(species, world, x, y, z, false);
    }

    public synchronized Optional<PluginEntity> spawnCustom(PluginEntity.Type type, World world,
            float x, float y, float z, Runnable refresh) {
        var species = MobSpecies.byName(type.appearance());
        if (animals.size() >= MAX_MOBS_WITH_SPAWNERS || !validCustomPosition(species, world, x, y, z)
                || !addMob(species, world, x, y, z, false, type)) return Optional.empty();
        var actor = animals.getLast();
        long id = actor.mob.runtimeId();
        publish();
        refresh.run();
        return Optional.of(new PluginEntity() {
            @Override public Type type() { return type; }
            @Override public World world() { return world; }
            @Override public long runtimeId() { return id; }
            @Override public Optional<State> state() {
                return snapshot().stream().filter(m -> m.runtimeId() == id)
                        .map(m -> new State(m.x(), m.feetY(), m.z(), m.yaw(), m.health())).findFirst();
            }
            @Override public boolean move(float nextX, float nextY, float nextZ, float yaw) {
                synchronized (MobManager.this) {
                    if (!animals.contains(actor) || actor.mob.health() <= 0 || !Float.isFinite(yaw)
                            || !validCustomPosition(species, world, nextX, nextY, nextZ)) return false;
                    actor.mob = new Mob(id, species, world, nextX, nextY, nextZ, yaw,
                            actor.mob.health(), false, false, type.identifier(), type.maxHealth());
                    publish();
                }
                refresh.run();
                return true;
            }
            @Override public void close() {
                synchronized (MobManager.this) {
                    if (!animals.remove(actor)) return;
                    publish();
                }
                if (eventBus != null) eventBus.call(new EntityDespawnEvent(world, id, type.identifier()));
                refresh.run();
            }
        });
    }

    private boolean addMob(MobSpecies species, World world, float x, float feetY, float z, boolean baby) {
        return addMob(species, world, x, feetY, z, baby, null);
    }

    private boolean addMob(MobSpecies species, World world, float x, float feetY, float z, boolean baby,
                           PluginEntity.Type type) {
        float width = baby ? species.width() * 0.5F : species.width();
        float height = baby ? species.height() * 0.5F : species.height();
        for (MobState existing : animals) {
            Mob mob = existing.mob;
            float radius = (mob.width() + width) / 2;
            if (mob.world() == world && mob.feetY() < feetY + height && feetY < mob.feetY() + mob.height()
                    && Math.abs(mob.x() - x) < radius && Math.abs(mob.z() - z) < radius) return false;
        }
        String identifier = type == null ? species.identifier() : type.identifier();
        long runtimeId = nextId++;
        if (eventBus != null) {
            var event = new EntitySpawnEvent(world, runtimeId, identifier, x, feetY, z);
            eventBus.call(event);
            if (event.isCancelled()) return false;
        }
        var state = new MobState(new Mob(runtimeId, species, world, x, feetY, z, random.nextInt(360),
                species == MobSpecies.ENDER_DRAGON ? ((DimensionGenerator) world.generator()).battle().health()
                        : type == null ? species.health() : type.maxHealth(), baby, false, identifier,
                type == null ? species.health() : type.maxHealth()));
        state.raised = baby;
        state.growTicks = baby ? GROW_TICKS : 0;
        animals.add(state);
        return true;
    }

    public synchronized boolean feedCow(World world, long runtimeId, Predicate<Mob> canFeed, BooleanSupplier useWheat) {
        return feed(world, runtimeId, WheatFarming.WHEAT_ITEM_ID, canFeed, useWheat);
    }

    public synchronized boolean feed(World world, long runtimeId, int itemId, Predicate<Mob> canFeed, BooleanSupplier useFood) {
        for (var state : animals) {
            Mob mob = state.mob;
            if (mob.world() != world || mob.runtimeId() != runtimeId) continue;
            if (mob.custom() || mob.species().hostile() || mob.species().foodId() != itemId || mob.health() == 0 || (mob.baby() && state.growTicks == 0)
                    || (!mob.baby() && (mob.inLove() || state.cooldownTicks > 0
                    || animals.size() >= MAX_ANIMALS)) || !canFeed.test(mob) || !useFood.getAsBoolean()) return false;
            state.raised = true;
            if (mob.baby()) {
                state.growTicks = Math.max(0, state.growTicks - Math.max(1, state.growTicks / 10));
                growIfReady(state);
            } else {
                state.loveTicks = LOVE_TICKS;
                state.mob = mob.withAge(false, true);
            }
            publish();
            return true;
        }
        return false;
    }

    public synchronized Optional<Mob> hurt(SpawnPoint attacker, long runtimeId, long now, Predicate<Mob> canHit) {
        return hurt(attacker, runtimeId, now, 1, canHit);
    }

    public synchronized Optional<Mob> hurt(SpawnPoint attacker, long runtimeId, long now, int damage, Predicate<Mob> canHit) {
        return hurt(attacker, runtimeId, now, damage, canHit, null);
    }

    public synchronized Optional<Mob> hurt(SpawnPoint attacker, long runtimeId, long now, int damage,
                                           Predicate<Mob> canHit, java.util.UUID attackerId) {
        if (damage < 1) throw new IllegalArgumentException("Damage must be positive");
        for (var state : animals) {
            Mob mob = state.mob;
            if (mob.world() != attacker.world() || mob.runtimeId() != runtimeId) continue;
            if (mob.health() == 0 || mob.health() < mob.maxHealth() && now - state.lastHitNanos < CombatSettings.current().hurtNanos()
                    || !canHit.test(mob)) return Optional.empty();
            if (eventBus != null) {
                var event = new EntityDamageEvent(mob.world(), mob.runtimeId(), mob.identifier(), damage, attackerId);
                eventBus.call(event);
                if (event.isCancelled()) return Optional.empty();
            }
            state.lastHitNanos = now;
            int health = Math.max(0, mob.health() - damage);
            if (mob.species() == MobSpecies.ENDER_DRAGON)
                ((DimensionGenerator) mob.world().generator()).battle().damageTo(health);
            state.mob = new Mob(mob.runtimeId(), mob.species(), mob.world(), mob.x(), mob.feetY(), mob.z(), mob.yaw(), health,
                    mob.baby(), health > 0 && mob.inLove(), mob.identifier(), mob.maxHealth());
            if (health == 0 && eventBus != null)
                eventBus.call(new EntityDeathEvent(mob.world(), mob.runtimeId(), mob.identifier()));
            if (state.mob.health() > 0 && !mob.species().hostile()) flee(state, attacker);
            publish();
            return Optional.of(state.mob);
        }
        return Optional.empty();
    }

    public synchronized boolean tick(Predicate<Mob> hasNearbyViewer) {
        return tick(hasNearbyViewer, List.of());
    }

    public synchronized boolean tick(Predicate<Mob> hasNearbyViewer, List<FollowTarget> targets) {
        return tick(hasNearbyViewer, targets, List.of(), strike -> {});
    }

    public synchronized boolean tick(Predicate<Mob> hasNearbyViewer, List<FollowTarget> targets,
                                     List<HostileTarget> hostileTargets, Consumer<Strike> strikes) {
        boolean changed = false;
        routeSearchesLeft = UPDATE_INTERVAL;
        for (var iterator = animals.iterator(); iterator.hasNext();) {
            var state = iterator.next();
            Mob mob = state.mob;
            if (mob.health() == 0) {
                state.deathTicks += UPDATE_INTERVAL;
                if (state.deathTicks >= DEATH_TICKS) {
                    iterator.remove();
                    if (eventBus != null) eventBus.call(new EntityDespawnEvent(mob.world(), mob.runtimeId(), mob.identifier()));
                    changed = true;
                }
                continue;
            }
            if (mob.custom()) {
                if (mob.world().closed()) {
                    iterator.remove();
                    changed = true;
                }
                continue;
            }
            if (mob.species() == MobSpecies.ENDER_DRAGON) {
                if (mob.world().closed()) {
                    iterator.remove();
                    changed = true;
                } else if (hasNearbyViewer.test(mob)) {
                    fly(state, hostileTargets, strikes);
                    changed = true;
                }
                continue;
            }
            if (!hasNearbyViewer.test(mob)) {
                if (!state.raised && (state.inactiveTicks += UPDATE_INTERVAL) >= INACTIVE_TICKS) {
                    iterator.remove();
                    if (eventBus != null) eventBus.call(new EntityDespawnEvent(mob.world(), mob.runtimeId(), mob.identifier()));
                    changed = true;
                }
                continue;
            }
            state.inactiveTicks = 0;
            if (!canStand(mob.species(), mob.world(), mob.x(), mob.feetY(), mob.z(), mob.baby())) {
                if (!state.raised) {
                    iterator.remove();
                    if (eventBus != null) eventBus.call(new EntityDespawnEvent(mob.world(), mob.runtimeId(), mob.identifier()));
                    changed = true;
                }
                continue;
            }
            state.replanTicks = Math.max(0, state.replanTicks - UPDATE_INTERVAL);
            changed |= tickAge(state);
            changed |= state.mob.species().hostile()
                    ? chase(state, hostileTargets, strikes) : move(state, targets);
        }
        changed |= breedNearbyCows(hasNearbyViewer);
        if (changed) publish();
        return changed;
    }

    private void fly(MobState state, List<HostileTarget> targets, Consumer<Strike> strikes) {
        Mob mob = state.mob;
        int phase = state.flightTicks = (state.flightTicks + UPDATE_INTERVAL) % 400;
        int border = mob.world().rules().borderRadius();
        int radius = border == 0 ? 26 : Math.min(26, border - 5);
        HostileTarget nearest = null;
        double best = Double.MAX_VALUE;
        for (var candidate : targets) {
            var p = candidate.position();
            if (p.world() != mob.world() || Math.hypot(p.x(), p.z()) > radius + 3
                    || p.feetY() < 60 || p.feetY() > 95) continue;
            double distance = distanceSquared(mob.x(), mob.z(), p.x(), p.z());
            if (distance < best) {
                best = distance;
                nearest = candidate;
            }
        }
        if (nearest != null && eventBus != null && state.targetId != nearest.runtimeId()) {
            var event = new EntityTargetEvent(mob.world(), mob.runtimeId(), nearest.runtimeId());
            eventBus.call(event);
            if (event.isCancelled()) nearest = null;
        }
        state.targetId = nearest == null ? 0 : nearest.runtimeId();
        double angle = phase * Math.PI / 120;
        double x = 0.5 + radius * Math.cos(angle), z = 0.5 + radius * Math.sin(angle);
        double y = 80 + Math.sin(angle * 2) * 4;
        if (phase >= 240) {
            var target = phase < 340 && nearest != null ? nearest.position() : null;
            x = target == null ? 0.5 : Math.clamp(target.x(), -radius, radius);
            z = target == null ? 0.5 : Math.clamp(target.z(), -radius, radius);
            y = target == null ? 65 : Math.max(65, target.feetY());
        }
        double dx = x - mob.x(), dy = y - mob.feetY(), dz = z - mob.z();
        double speed = 0.8 * UPDATE_INTERVAL;
        double step = speed / Math.max(speed, Math.sqrt(dx * dx + dy * dy + dz * dz));
        float yaw = dx == 0 && dz == 0 ? mob.yaw() : (float) Math.toDegrees(Math.atan2(-dx, dz));
        state.mob = new Mob(mob.runtimeId(), mob.species(), mob.world(), (float) (mob.x() + dx * step),
                (float) (mob.feetY() + dy * step), (float) (mob.z() + dz * step), yaw, mob.health(), false, false);
        state.attackTicks = Math.max(0, state.attackTicks - UPDATE_INTERVAL);
        if (nearest != null && state.attackTicks == 0 && canStrike(state.mob, nearest)) {
            strikes.accept(new Strike(mob.runtimeId(), nearest.runtimeId()));
            state.attackTicks = 24;
        }
    }

    private boolean chase(MobState state, List<HostileTarget> targets, Consumer<Strike> strikes) {
        Mob mob = state.mob;
        state.attackTicks = Math.max(0, state.attackTicks - UPDATE_INTERVAL);
        HostileTarget nearest = null;
        double range = 16 * 16;
        for (var target : targets) {
            var position = target.position();
            if (position.world() != mob.world() || Math.abs(position.feetY() - mob.feetY()) > 4) continue;
            double distance = distanceSquared(mob.x(), mob.z(), position.x(), position.z());
            if (distance <= range) {
                range = distance;
                nearest = target;
            }
        }
        if (nearest == null) {
            state.targetId = 0;
            return move(state, List.of());
        }
        if (eventBus != null && state.targetId != nearest.runtimeId()) {
            var event = new EntityTargetEvent(mob.world(), mob.runtimeId(), nearest.runtimeId());
            eventBus.call(event);
            if (event.isCancelled()) return move(state, List.of());
        }
        state.targetId = nearest.runtimeId();
        if (canStrike(mob, nearest)) {
            state.route.clear();
            if (state.attackTicks == 0) {
                state.attackTicks = ZOMBIE_ATTACK_INTERVAL;
                strikes.accept(new Strike(mob.runtimeId(), nearest.runtimeId()));
            }
            return false;
        }
        Point from = new Point(mob.x(), mob.feetY(), mob.z());
        var target = nearest.position();
        Point goal = new Point(target.x(), target.feetY(), target.z());
        Point next = moveToward(state, from, goal, CHASE_STEP);
        return next != null && updatePosition(state, from, next);
    }

    public static boolean canStrike(Mob mob, HostileTarget target) {
        var position = target.position();
        boolean dragon = mob.species() == MobSpecies.ENDER_DRAGON;
        return mob.species().hostile() && mob.health() > 0 && mob.world() == position.world()
                && Math.abs(mob.feetY() - position.feetY()) <= (dragon ? 3 : 1.25)
                && distanceSquared(mob.x(), mob.z(), position.x(), position.z()) <= (dragon ? 16 : 1.8 * 1.8)
                && PlayerCollision.unobstructed(mob.world(), mob.x(), mob.feetY() + 1.45, mob.z(),
                        position.x(), target.eyeY(), position.z());
    }

    private static void flee(MobState state, SpawnPoint attacker) {
        Mob mob = state.mob;
        double dx = mob.x() - attacker.x();
        double dz = mob.z() - attacker.z();
        double length = Math.hypot(dx, dz);
        if (length < 0.01) {
            dx = -Math.sin(Math.toRadians(mob.yaw()));
            dz = Math.cos(Math.toRadians(mob.yaw()));
            length = 1;
        }
        state.fleeGoal = new Point(mob.x() + (float) (dx * 8 / length), mob.feetY(), mob.z() + (float) (dz * 8 / length));
        state.fleeTicks = FLEE_TICKS;
        state.route.clear();
        state.replanTicks = 0;
    }

    private boolean move(MobState state, List<FollowTarget> targets) {
        Mob mob = state.mob;
        Point from = new Point(mob.x(), mob.feetY(), mob.z());
        Point goal;
        float speed;
        if (state.fleeTicks > 0) {
            state.fleeTicks -= UPDATE_INTERVAL;
            goal = state.fleeGoal;
            speed = FLEE_STEP;
        } else {
            goal = followGoal(mob, targets);
            speed = FOLLOW_STEP;
        }
        if (goal != null) {
            if (speed == FOLLOW_STEP && distanceSquared(from.x(), from.z(), goal.x(), goal.z()) < 2.25
                    && Math.abs(from.y() - goal.y()) <= 1
                    && MobNavigation.clearPath(mob.world(), from, goal, mob.width(), mob.height())) {
                state.route.clear();
                return false;
            }
            var next = moveToward(state, from, goal, speed);
            if (next == null) return false;
            state.originX = next.x();
            state.originZ = next.z();
            return updatePosition(state, from, next);
        }
        state.route.clear();
        float yaw = mob.yaw();
        if (state.roamTicks <= 0) {
            yaw = random.nextInt(360);
            state.roamTicks = random.nextInt(6, 17) * 4;
        }
        state.roamTicks -= UPDATE_INTERVAL;
        double angle = Math.toRadians(yaw);
        var ahead = new Point(from.x() - (float) Math.sin(angle), from.y(), from.z() + (float) Math.cos(angle));
        var next = MobNavigation.step(mob.world(), from, ahead, STEP, mob.width(), mob.height());
        if (next == null || distanceSquared(next.x(), next.z(), state.originX, state.originZ) > ROAM_RADIUS * ROAM_RADIUS) {
            state.roamTicks = 0;
            return false;
        }
        return updatePosition(state, from, next);
    }

    private static Point followGoal(Mob mob, List<FollowTarget> targets) {
        Point closest = null;
        double bestDistance = 8 * 8;
        for (FollowTarget target : targets) {
            if (target.itemId() != mob.species().foodId() || mob.world() != target.position().world()
                    || Math.abs(mob.feetY() - target.position().feetY()) > 4) continue;
            var pos = target.position();
            double distance = distanceSquared(mob.x(), mob.z(), pos.x(), pos.z());
            if (distance > bestDistance) continue;
            bestDistance = distance;
            closest = new Point(pos.x(), pos.feetY(), pos.z());
        }
        return closest;
    }

    private Point moveToward(MobState state, Point from, Point goal, float speed) {
        Mob mob = state.mob;
        if (state.routeGoal != null && distanceSquared(state.routeGoal.x(), state.routeGoal.z(), goal.x(), goal.z()) > 4) {
            state.route.clear();
        }
        while (!state.route.isEmpty() && distanceSquared(from.x(), from.z(), state.route.peekFirst().x(),
                state.route.peekFirst().z()) < 0.0064) state.route.removeFirst();

        if (!state.route.isEmpty()) {
            var next = MobNavigation.step(mob.world(), from, state.route.peekFirst(), speed, mob.width(), mob.height());
            if (next != null) return next;
            state.route.clear();
        }
        var direct = MobNavigation.step(mob.world(), from, goal, speed, mob.width(), mob.height());
        if (direct != null || state.replanTicks > 0 || routeSearchesLeft == 0) return direct;

        routeSearchesLeft--;
        state.replanTicks = 20;
        state.routeGoal = goal;
        state.route = MobNavigation.findRoute(mob.world(), from, goal, mob.width(), mob.height());
        if (state.route.isEmpty()) return null;
        while (!state.route.isEmpty() && distanceSquared(from.x(), from.z(), state.route.peekFirst().x(),
                state.route.peekFirst().z()) < 0.0064) state.route.removeFirst();
        return state.route.isEmpty() ? null
                : MobNavigation.step(mob.world(), from, state.route.peekFirst(), speed, mob.width(), mob.height());
    }

    private static boolean updatePosition(MobState state, Point from, Point next) {
        Mob mob = state.mob;
        float yaw = (float) Math.toDegrees(Math.atan2(from.x() - next.x(), next.z() - from.z()));
        state.mob = new Mob(mob.runtimeId(), mob.species(), mob.world(), next.x(), next.y(), next.z(),
                yaw, mob.health(), mob.baby(), mob.inLove());
        return true;
    }

    public synchronized void loadRaisedCows(World world, Path file) {
        for (var saved : RaisedAnimalStore.read(file, MAX_ANIMALS - animals.size())) {
            if (saved.species().hostile() || !PlayerCollision.insideHorizontalBounds(saved.x(), saved.z()) || !Float.isFinite(saved.feetY())
                    || saved.feetY() <= world.settings().minY() || saved.feetY() > world.settings().maxY()
                    || !Float.isFinite(saved.yaw()) || saved.health() < 1 || saved.health() > saved.species().health()) continue;
            var state = new MobState(new Mob(nextId++, saved.species(), world, saved.x(), saved.feetY(), saved.z(), saved.yaw(),
                    saved.health(), saved.baby(), !saved.baby() && saved.loveTicks() > 0));
            state.raised = true;
            state.growTicks = saved.baby() ? Math.clamp(saved.growTicks(), 0, GROW_TICKS) : 0;
            state.loveTicks = saved.baby() ? 0 : Math.clamp(saved.loveTicks(), 0, LOVE_TICKS);
            state.cooldownTicks = Math.clamp(saved.cooldownTicks(), 0, BREED_COOLDOWN_TICKS);
            animals.add(state);
        }
        savedWorld = world;
        saveFile = file;
        publish();
    }

    public synchronized void saveRaisedCows() {
        if (saveFile == null) return;
        var raised = animals.stream().filter(state -> state.raised && state.mob.world() == savedWorld
                && state.mob.health() > 0).map(state -> new RaisedAnimalStore.SavedAnimal(state.mob.species(), state.mob.x(), state.mob.feetY(),
                state.mob.z(), state.mob.yaw(), state.mob.health(), state.mob.baby(), state.growTicks, state.loveTicks,
                state.cooldownTicks)).toList();
        RaisedAnimalStore.write(saveFile, raised);
    }

    private static boolean tickAge(MobState state) {
        state.cooldownTicks = Math.max(0, state.cooldownTicks - UPDATE_INTERVAL);
        state.growTicks = Math.max(0, state.growTicks - UPDATE_INTERVAL);
        if (growIfReady(state)) return true;
        state.loveTicks = Math.max(0, state.loveTicks - UPDATE_INTERVAL);
        if (state.loveTicks != 0 || !state.mob.inLove()) return false;
        state.mob = state.mob.withAge(false, false);
        return true;
    }

    private static boolean growIfReady(MobState state) {
        Mob mob = state.mob;
        if (!mob.baby() || state.growTicks > 0
                || !canStand(mob.species(), mob.world(), mob.x(), mob.feetY(), mob.z(), false)) return false;
        state.mob = mob.withAge(false, false);
        return true;
    }

    private boolean breedNearbyCows(Predicate<Mob> hasNearbyViewer) {
        if (animals.size() >= MAX_ANIMALS) return false;
        for (int i = 0; i < animals.size(); i++) {
            var first = animals.get(i);
            Mob parent = first.mob;
            if (!parent.inLove() || !hasNearbyViewer.test(parent)) continue;
            for (int j = i + 1; j < animals.size(); j++) {
                var second = animals.get(j);
                Mob mate = second.mob;
                if (!mate.inLove() || mate.species() != parent.species() || mate.world() != parent.world()
                        || Math.abs(mate.feetY() - parent.feetY()) > 1
                        || distanceSquared(parent.x(), parent.z(), mate.x(), mate.z()) > BREED_RANGE * BREED_RANGE
                        || !spawnCalf(parent, mate)) continue;
                for (MobState state : List.of(first, second)) {
                    state.mob = state.mob.withAge(false, false);
                    state.loveTicks = 0;
                    state.cooldownTicks = BREED_COOLDOWN_TICKS;
                }
                return true;
            }
        }
        return false;
    }

    private boolean spawnCalf(Mob parent, Mob mate) {
        float x = (parent.x() + mate.x()) / 2;
        float z = (parent.z() + mate.z()) / 2;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (canStand(parent.species(), parent.world(), x + dx, parent.feetY(), z + dz, true)
                        && addMob(parent.species(), parent.world(), x + dx, parent.feetY(), z + dz, true)) return true;
            }
        }
        return false;
    }

    private void publish() {
        snapshot = animals.stream().map(state -> state.mob).toList();
    }

    private static boolean canStand(MobSpecies species, World world, float x, float feetY, float z, boolean baby) {
        float width = baby ? species.width() * 0.5F : species.width();
        float height = baby ? species.height() * 0.5F : species.height();
        return MobNavigation.canStand(world, new Point(x, feetY, z), width, height);
    }

    private static int chunkAt(double coordinate) {
        return Math.floorDiv((int) Math.floor(coordinate), 16);
    }

    private static double distanceSquared(float x, float z, float otherX, float otherZ) {
        double dx = (double) x - otherX;
        double dz = (double) z - otherZ;
        return dx * dx + dz * dz;
    }

    public record SpawnPoint(World world, float x, float feetY, float z) {}
    public record FollowTarget(SpawnPoint position, int itemId) {}
    public record HostileTarget(long runtimeId, SpawnPoint position, float eyeY) {}
    public record Strike(long mobRuntimeId, long targetRuntimeId) {}

    public record Mob(long runtimeId, MobSpecies species, World world, float x, float feetY, float z, float yaw, int health,
                      boolean baby, boolean inLove, String identifier, int maxHealth) {
        public Mob(long runtimeId, MobSpecies species, World world, float x, float feetY, float z, float yaw,
                   int health, boolean baby, boolean inLove) {
            this(runtimeId, species, world, x, feetY, z, yaw, health, baby, inLove, species.identifier(), species.health());
        }

        public boolean custom() { return !identifier.equals(species.identifier()); }
        public ChunkPos chunk() { return new ChunkPos(chunkAt(x), chunkAt(z)); }
        public float scale() { return baby ? 0.5F : 1.0F; }
        public float width() { return species.width() * scale(); }
        public float height() { return species.height() * scale(); }

        private Mob withAge(boolean baby, boolean inLove) {
            return new Mob(runtimeId, species, world, x, feetY, z, yaw, health, baby, inLove);
        }
    }

    private static final class MobState {
        private Mob mob;
        private float originX;
        private float originZ;
        private Point fleeGoal;
        private int fleeTicks;
        private int replanTicks;
        private Point routeGoal;
        private ArrayDeque<Point> route = new ArrayDeque<>();
        private int roamTicks;
        private int inactiveTicks;
        private int deathTicks;
        private int attackTicks;
        private int flightTicks;
        private long targetId;
        private long lastHitNanos;
        private boolean raised;
        private int loveTicks;
        private int growTicks;
        private int cooldownTicks;

        private MobState(Mob mob) {
            this.mob = mob;
            originX = mob.x();
            originZ = mob.z();
        }
    }
}
