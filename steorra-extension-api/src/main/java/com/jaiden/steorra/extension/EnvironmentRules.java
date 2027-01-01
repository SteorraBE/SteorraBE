package com.jaiden.steorra.extension;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public interface EnvironmentRules {

    record BlockBurn(String world, Worlds.Position position, String previousState) {}
    void blockBurn(Predicate<BlockBurn> rule);

    record BlockExplode(String world, Worlds.Position origin, List<Worlds.Position> affected) {}
    void blockExplode(Predicate<BlockExplode> rule);

    record BlockGrow(String world, Worlds.Position position, String before, String after) {}
    void blockGrow(Predicate<BlockGrow> rule);

    record BlockPhysics(String world, Worlds.Position position, Worlds.Position destination, String state) {}
    void blockPhysics(Predicate<BlockPhysics> rule);

    record BlockSpread(String world, Worlds.Position source, Worlds.Position destination, String newState) {}
    void blockSpread(Predicate<BlockSpread> rule);

    record FluidFlow(String world, Worlds.Position position, String before, String after) {}
    void fluidFlow(Predicate<FluidFlow> rule);

    record HopperTransfer(String world, String action, Worlds.Position source, Worlds.Position destination, Item item) {}
    void hopperTransfer(Predicate<HopperTransfer> rule);

    record EntityDamage(UUID attackerId, String world, long runtimeId, String entityType, int damage) {}
    void entityDamage(Predicate<EntityDamage> rule);

    record EntityExplode(String world, long runtimeId, Worlds.Position position) {}
    void entityExplode(Predicate<EntityExplode> rule);

    record EntitySpawn(String world, long runtimeId, String entityType, float x, float feetY, float z) {}
    void entitySpawn(Predicate<EntitySpawn> rule);

    record EntityTarget(String world, long runtimeId, long targetRuntimeId) {}
    void entityTarget(Predicate<EntityTarget> rule);

    record ProjectileHit(String world, long projectileRuntimeId, Worlds.Position position, long targetRuntimeId) {}
    void projectileHit(Predicate<ProjectileHit> rule);

    record SpawnerSpawn(String world, Worlds.Position spawner, String entityType, float x, float y, float z) {}
    void spawnerSpawn(Predicate<SpawnerSpawn> rule);
}
