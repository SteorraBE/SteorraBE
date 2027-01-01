package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.event.BlockBurnEvent;
import com.jaiden.steorra.api.event.BlockExplodeEvent;
import com.jaiden.steorra.api.event.BlockGrowEvent;
import com.jaiden.steorra.api.event.BlockPhysicsEvent;
import com.jaiden.steorra.api.event.BlockSpreadEvent;
import com.jaiden.steorra.api.event.EntityDamageEvent;
import com.jaiden.steorra.api.event.EntityExplodeEvent;
import com.jaiden.steorra.api.event.EntitySpawnEvent;
import com.jaiden.steorra.api.event.EntityTargetEvent;
import com.jaiden.steorra.api.event.FluidFlowEvent;
import com.jaiden.steorra.api.event.HopperTransferEvent;
import com.jaiden.steorra.api.event.ProjectileHitEvent;
import com.jaiden.steorra.api.event.SpawnerSpawnEvent;
import com.jaiden.steorra.extension.EnvironmentRules;
import java.util.function.Predicate;
import static com.jaiden.steorra.core.extension.ExtensionValues.item;
import static com.jaiden.steorra.core.extension.ExtensionValues.position;

final class EnvironmentRulesAdapter implements EnvironmentRules {
    private final ExtensionPlan plan;

    EnvironmentRulesAdapter(ExtensionPlan plan) { this.plan = plan; }

    public void blockBurn(Predicate<BlockBurn> rule) {
        plan.add(scope -> scope.listen(BlockBurnEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new BlockBurn(
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.previousState().identifier()))) event.setCancelled(true);
        }));
    }

    public void blockExplode(Predicate<BlockExplode> rule) {
        plan.add(scope -> scope.listen(BlockExplodeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new BlockExplode(
                    event.world().name(),
                    position(event.world().name(), event.origin()),
                    event.affected().stream().map(p -> position(event.world().name(), p)).toList()))) event.setCancelled(true);
        }));
    }

    public void blockGrow(Predicate<BlockGrow> rule) {
        plan.add(scope -> scope.listen(BlockGrowEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new BlockGrow(
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.before().identifier(),
                    event.after().identifier()))) event.setCancelled(true);
        }));
    }

    public void blockPhysics(Predicate<BlockPhysics> rule) {
        plan.add(scope -> scope.listen(BlockPhysicsEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new BlockPhysics(
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    position(event.world().name(), event.destination()),
                    event.state().identifier()))) event.setCancelled(true);
        }));
    }

    public void blockSpread(Predicate<BlockSpread> rule) {
        plan.add(scope -> scope.listen(BlockSpreadEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new BlockSpread(
                    event.world().name(),
                    position(event.world().name(), event.source()),
                    position(event.world().name(), event.destination()),
                    event.newState().identifier()))) event.setCancelled(true);
        }));
    }

    public void fluidFlow(Predicate<FluidFlow> rule) {
        plan.add(scope -> scope.listen(FluidFlowEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new FluidFlow(
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.before().identifier(),
                    event.after().identifier()))) event.setCancelled(true);
        }));
    }

    public void hopperTransfer(Predicate<HopperTransfer> rule) {
        plan.add(scope -> scope.listen(HopperTransferEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new HopperTransfer(
                    event.world().name(),
                    event.action().name(),
                    position(event.world().name(), event.source()),
                    position(event.world().name(), event.destination()),
                    item(event.item())))) event.setCancelled(true);
        }));
    }

    public void entityDamage(Predicate<EntityDamage> rule) {
        plan.add(scope -> scope.listen(EntityDamageEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new EntityDamage(
                    event.attackerId(),
                    event.world().name(),
                    event.runtimeId(),
                    event.entityType(),
                    event.damage()))) event.setCancelled(true);
        }));
    }

    public void entityExplode(Predicate<EntityExplode> rule) {
        plan.add(scope -> scope.listen(EntityExplodeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new EntityExplode(
                    event.world().name(),
                    event.runtimeId(),
                    position(event.world().name(), event.position())))) event.setCancelled(true);
        }));
    }

    public void entitySpawn(Predicate<EntitySpawn> rule) {
        plan.add(scope -> scope.listen(EntitySpawnEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new EntitySpawn(
                    event.world().name(),
                    event.runtimeId(),
                    event.entityType(),
                    event.x(),
                    event.feetY(),
                    event.z()))) event.setCancelled(true);
        }));
    }

    public void entityTarget(Predicate<EntityTarget> rule) {
        plan.add(scope -> scope.listen(EntityTargetEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new EntityTarget(
                    event.world().name(),
                    event.runtimeId(),
                    event.targetRuntimeId()))) event.setCancelled(true);
        }));
    }

    public void projectileHit(Predicate<ProjectileHit> rule) {
        plan.add(scope -> scope.listen(ProjectileHitEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new ProjectileHit(
                    event.world().name(),
                    event.projectileRuntimeId(),
                    position(event.world().name(), event.position()),
                    event.targetRuntimeId()))) event.setCancelled(true);
        }));
    }

    public void spawnerSpawn(Predicate<SpawnerSpawn> rule) {
        plan.add(scope -> scope.listen(SpawnerSpawnEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new SpawnerSpawn(
                    event.world().name(),
                    position(event.world().name(), event.spawner()),
                    event.entityType(),
                    event.x(),
                    event.y(),
                    event.z()))) event.setCancelled(true);
        }));
    }
}
