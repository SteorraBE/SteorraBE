package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.event.PlayerBlockBreakEvent;
import com.jaiden.steorra.api.event.PlayerBlockInteractEvent;
import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent;
import com.jaiden.steorra.api.event.PlayerCommandEvent;
import com.jaiden.steorra.api.event.PlayerDeathEvent;
import com.jaiden.steorra.api.event.PlayerGameModeChangeEvent;
import com.jaiden.steorra.api.event.PlayerHealEvent;
import com.jaiden.steorra.api.event.PlayerInteractEntityEvent;
import com.jaiden.steorra.api.event.PlayerLoginEvent;
import com.jaiden.steorra.api.event.PlayerMoveEvent;
import com.jaiden.steorra.api.event.PlayerPvPDamageEvent;
import com.jaiden.steorra.api.event.PlayerPvPHitEvent;
import com.jaiden.steorra.api.event.PlayerQuitEvent;
import com.jaiden.steorra.api.event.PlayerSignEditEvent;
import com.jaiden.steorra.api.event.PlayerTeleportEvent;
import com.jaiden.steorra.api.event.PlayerThrowEvent;
import com.jaiden.steorra.api.event.PlayerWorldChangeEvent;
import com.jaiden.steorra.extension.Contributions;
import com.jaiden.steorra.extension.Gameplay;
import com.jaiden.steorra.extension.PlayerRules;
import java.util.function.Function;
import java.util.function.Predicate;
import static com.jaiden.steorra.core.extension.ExtensionValues.edits;
import static com.jaiden.steorra.core.extension.ExtensionValues.location;
import static com.jaiden.steorra.core.extension.ExtensionValues.player;
import static com.jaiden.steorra.core.extension.ExtensionValues.position;

final class PlayerRulesAdapter implements PlayerRules {
    private final ExtensionPlan plan;

    PlayerRulesAdapter(ExtensionPlan plan) { this.plan = plan; }

    public void playerBlockBreak(Predicate<PlayerBlockBreak> rule) {
        plan.add(scope -> scope.listen(PlayerBlockBreakEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerBlockBreak(
                    player(event.player()),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.state().identifier(),
                    event.cause().name()))) event.setCancelled(true);
        }));
    }

    public void playerBlockInteract(Predicate<PlayerBlockInteract> rule) {
        plan.add(scope -> scope.listen(PlayerBlockInteractEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerBlockInteract(
                    player(event.player()),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.state().identifier()))) event.setCancelled(true);
        }));
    }

    public void playerBlockPlace(Predicate<PlayerBlockPlace> rule) {
        plan.add(scope -> scope.listen(PlayerBlockPlaceEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerBlockPlace(
                    player(event.player()),
                    event.world().name(),
                    edits(event.world().name(), event.edits()),
                    event.cause().name()))) event.setCancelled(true);
        }));
    }

    public void playerGameModeChange(Predicate<PlayerGameModeChange> rule) {
        plan.add(scope -> scope.listen(PlayerGameModeChangeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerGameModeChange(player(event.player()), event.before(), event.after()))) event.setCancelled(true);
        }));
    }

    public void playerHeal(Predicate<PlayerHeal> rule) {
        plan.add(scope -> scope.listen(PlayerHealEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerHeal(player(event.player()), event.amount(), event.cause()))) event.setCancelled(true);
        }));
    }

    public void playerInteractEntity(Predicate<PlayerInteractEntity> rule) {
        plan.add(scope -> scope.listen(PlayerInteractEntityEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerInteractEntity(
                    player(event.player()),
                    event.targetRuntimeId(),
                    event.entityType(),
                    event.action().name(),
                    event.slot(),
                    event.itemId()))) event.setCancelled(true);
        }));
    }

    public void playerMove(Predicate<PlayerMove> rule) {
        plan.add(scope -> scope.listen(PlayerMoveEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerMove(
                    player(event.player()),
                    location(event.from()),
                    location(event.to())))) event.setCancelled(true);
        }));
    }

    public void playerPvPHit(Predicate<PlayerPvPHit> rule) {
        plan.add(scope -> scope.listen(PlayerPvPHitEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerPvPHit(
                    event.arrow(),
                    event.projectile(),
                    player(event.attacker()),
                    player(event.victim())))) event.setCancelled(true);
        }));
    }

    public void playerSignEdit(Predicate<PlayerSignEdit> rule) {
        plan.add(scope -> scope.listen(PlayerSignEditEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerSignEdit(
                    player(event.player()),
                    event.world().name(),
                    position(event.world().name(), event.position()),
                    event.before(),
                    event.after()))) event.setCancelled(true);
        }));
    }

    public void playerTeleport(Predicate<PlayerTeleport> rule) {
        plan.add(scope -> scope.listen(PlayerTeleportEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerTeleport(
                    player(event.player()),
                    location(event.from()),
                    location(event.to())))) event.setCancelled(true);
        }));
    }

    public void playerThrow(Predicate<PlayerThrow> rule) {
        plan.add(scope -> scope.listen(PlayerThrowEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerThrow(player(event.player()), event.itemId(), event.launched()))) event.setCancelled(true);
        }));
    }

    public void playerWorldChange(Predicate<PlayerWorldChange> rule) {
        plan.add(scope -> scope.listen(PlayerWorldChangeEvent.class, event -> {
            if (event.isCancelled()) return;
            if (!rule.test(new PlayerWorldChange(
                    event.netherPortal(),
                    player(event.player()),
                    event.from().name(),
                    event.to().name()))) event.setCancelled(true);
        }));
    }

    public void playerLogin(Function<PlayerLogin, String> rule) {
        plan.add(scope -> scope.listen(PlayerLoginEvent.class, event -> {
            if (event.isCancelled()) return;
            var denial = rule.apply(new PlayerLogin(
                    event.denialMessage(),
                    event.identity(),
                    event.username(),
                    event.xuid()));
            if (denial != null) event.deny(denial);
        }));
    }

    public void playerDeath(Function<PlayerDeath, Gameplay.DeathOutcome> rule) {
        plan.add(scope -> scope.listen(PlayerDeathEvent.class, event -> {
            if (event.isCancelled()) return;
            var result = rule.apply(new PlayerDeath(
                    event.shouldDropInventory(),
                    player(event.player()),
                    event.disconnectMessage(),
                    event.reason()));
            if (result.dropInventory()) event.dropInventory();
            else event.keepInventory();
            if (result.disconnectMessage() != null) event.disconnect(result.disconnectMessage());
        }));
    }

    public void playerQuit(Function<PlayerQuit, Boolean> rule) {
        plan.add(scope -> scope.listen(PlayerQuitEvent.class, event -> {
            if (event.isCancelled()) return;
            if (rule.apply(new PlayerQuit(
                    event.serverStopping(),
                    event.shouldDropInventory(),
                    player(event.player()),
                    (x, feetY, z) -> scope.isOpen() && scope.server().players.resolveOfflineDeath(
                            event.player(), event.player().world(), x, feetY, z)))) event.dropInventory();
        }));
    }

    public void playerPvPDamage(Function<PlayerPvPDamage, Contributions.Verdict> rule) {
        plan.add(scope -> scope.listen(PlayerPvPDamageEvent.class, event -> {
            if (event.isCancelled()) return;
            switch (rule.apply(new PlayerPvPDamage(
                    event.reflected(),
                    event.projectile(),
                    player(event.attacker()),
                    player(event.victim()),
                    event.world().name(),
                    event.potion() == null ? null : event.potion().name(),
                    event.damage()))) {
                case Contributions.Verdict.Reject ignored -> event.setCancelled(true);
                case Contributions.Verdict.Change change -> event.setDamage(change.amount());
                case Contributions.Verdict.Accept ignored -> { }
            }
        }));
    }

    public void playerCommand(Function<PlayerCommand, String> rule) {
        plan.add(scope -> scope.listen(PlayerCommandEvent.class, event -> {
            if (event.isCancelled()) return;
            var command = rule.apply(new PlayerCommand(player(event.player()), event.command()));
            if (command == null) event.setCancelled(true);
            else event.setCommand(command);
        }));
    }
}
