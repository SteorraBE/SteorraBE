package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.event.BlockBreakCompleteEvent;
import com.jaiden.steorra.api.event.BlockPlaceCompleteEvent;
import com.jaiden.steorra.api.event.CustomBlockEvent;
import com.jaiden.steorra.api.event.EntityDeathEvent;
import com.jaiden.steorra.api.event.EntityDespawnEvent;
import com.jaiden.steorra.api.event.InventoryCloseEvent;
import com.jaiden.steorra.api.event.ItemConsumedEvent;
import com.jaiden.steorra.api.event.PlayerRespawnEvent;
import com.jaiden.steorra.api.event.PluginLifecycleEvent;
import com.jaiden.steorra.api.event.TickEvent;
import com.jaiden.steorra.api.event.WorldLifecycleEvent;
import com.jaiden.steorra.extension.Signals;
import com.jaiden.steorra.core.CallbackFailure;
import java.util.function.Consumer;
import static com.jaiden.steorra.core.extension.ExtensionValues.edits;
import static com.jaiden.steorra.core.extension.ExtensionValues.item;
import static com.jaiden.steorra.core.extension.ExtensionValues.location;
import static com.jaiden.steorra.core.extension.ExtensionValues.player;
import static com.jaiden.steorra.core.extension.ExtensionValues.position;

final class SignalsAdapter implements Signals {
    private final ExtensionPlan plan;

    SignalsAdapter(ExtensionPlan plan) { this.plan = plan; }

    public void blockBreakComplete(Consumer<BlockBreakComplete> observer) {
        plan.add(scope -> scope.listen(BlockBreakCompleteEvent.class, event -> {
            try { observer.accept(new BlockBreakComplete(
                    player(event.player()),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.before().identifier())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void blockPlaceComplete(Consumer<BlockPlaceComplete> observer) {
        plan.add(scope -> scope.listen(BlockPlaceCompleteEvent.class, event -> {
            try { observer.accept(new BlockPlaceComplete(
                    event.customId(),
                    player(event.player()),
                    event.world().name(),
                    edits(event.world().name(), event.edits()))); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void customBlock(Consumer<CustomBlock> observer) {
        plan.add(scope -> scope.listen(CustomBlockEvent.class, event -> {
            try { observer.accept(new CustomBlock(
                    event.block().identifier(),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.placed())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void entityDeath(Consumer<EntityDeath> observer) {
        plan.add(scope -> scope.listen(EntityDeathEvent.class, event -> {
            try { observer.accept(new EntityDeath(event.world().name(), event.runtimeId(), event.entityType())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void entityDespawn(Consumer<EntityDespawn> observer) {
        plan.add(scope -> scope.listen(EntityDespawnEvent.class, event -> {
            try { observer.accept(new EntityDespawn(event.world().name(), event.runtimeId(), event.entityType())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void inventoryClose(Consumer<InventoryClose> observer) {
        plan.add(scope -> scope.listen(InventoryCloseEvent.class, event -> {
            try { observer.accept(new InventoryClose(
                    player(event.player()),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.kind())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void itemConsumed(Consumer<ItemConsumed> observer) {
        plan.add(scope -> scope.listen(ItemConsumedEvent.class, event -> {
            try { observer.accept(new ItemConsumed(player(event.player()), item(event.item()))); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void playerRespawn(Consumer<PlayerRespawn> observer) {
        plan.add(scope -> scope.listen(PlayerRespawnEvent.class, event -> {
            try { observer.accept(new PlayerRespawn(player(event.player()), location(event.location()))); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void pluginLifecycle(Consumer<PluginLifecycle> observer) {
        plan.add(scope -> scope.listen(PluginLifecycleEvent.class, event -> {
            try { observer.accept(new PluginLifecycle(event.name(), event.stage().name())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void worldLifecycle(Consumer<WorldLifecycle> observer) {
        plan.add(scope -> scope.listen(WorldLifecycleEvent.class, event -> {
            try { observer.accept(new WorldLifecycle(event.world().name(), event.action().name())); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }

    public void tick(Consumer<Tick> observer) {
        plan.add(scope -> scope.listen(TickEvent.class, event -> {
            try { observer.accept(new Tick()); }
            catch (Throwable error) { CallbackFailure.report("Signal observer failed", error); }
        }));
    }
}
