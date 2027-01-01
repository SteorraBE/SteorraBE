package com.jaiden.steorra.extension;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

public interface PlayerRules {

    record PlayerBlockBreak(Players.Player player, String world, Worlds.Position position, String state, String cause) {}
    void playerBlockBreak(Predicate<PlayerBlockBreak> rule);

    record PlayerBlockInteract(Players.Player player, String world, Worlds.Position position, String state) {}
    void playerBlockInteract(Predicate<PlayerBlockInteract> rule);

    record PlayerBlockPlace(Players.Player player, String world, List<Gameplay.Edit> edits, String cause) {}
    void playerBlockPlace(Predicate<PlayerBlockPlace> rule);

    record PlayerGameModeChange(Players.Player player, int before, int after) {}
    void playerGameModeChange(Predicate<PlayerGameModeChange> rule);

    record PlayerHeal(Players.Player player, int amount, String cause) {}
    void playerHeal(Predicate<PlayerHeal> rule);

    record PlayerInteractEntity(Players.Player player, long targetRuntimeId, String entityType, String action, int slot, int itemId) {}
    void playerInteractEntity(Predicate<PlayerInteractEntity> rule);

    record PlayerMove(Players.Player player, Gameplay.Location from, Gameplay.Location to) {}
    void playerMove(Predicate<PlayerMove> rule);

    record PlayerPvPHit(boolean arrow, boolean projectile, Players.Player attacker, Players.Player victim) {}
    void playerPvPHit(Predicate<PlayerPvPHit> rule);

    record PlayerSignEdit(Players.Player player, String world, Worlds.Position position, String before, String after) {}
    void playerSignEdit(Predicate<PlayerSignEdit> rule);

    record PlayerTeleport(Players.Player player, Gameplay.Location from, Gameplay.Location to) {}
    void playerTeleport(Predicate<PlayerTeleport> rule);

    record PlayerThrow(Players.Player player, int itemId, boolean launched) {}
    void playerThrow(Predicate<PlayerThrow> rule);

    record PlayerWorldChange(boolean netherPortal, Players.Player player, String from, String to) {}
    void playerWorldChange(Predicate<PlayerWorldChange> rule);

    record PlayerLogin(String denialMessage, UUID identity, String username, String xuid) {}
    void playerLogin(Function<PlayerLogin, String> rule);

    record PlayerDeath(boolean shouldDropInventory, Players.Player player, String disconnectMessage, String reason) {}
    void playerDeath(Function<PlayerDeath, Gameplay.DeathOutcome> rule);

    interface OfflineDeath {
        boolean resolve(float x, float feetY, float z);
    }

    record PlayerQuit(boolean serverStopping, boolean shouldDropInventory, Players.Player player,
                      OfflineDeath afterDisconnect) {}
    void playerQuit(Function<PlayerQuit, Boolean> rule);

    record PlayerPvPDamage(boolean reflected, boolean projectile, Players.Player attacker, Players.Player victim, String world, String potion, int damage) {}
    void playerPvPDamage(Function<PlayerPvPDamage, Contributions.Verdict> rule);

    record PlayerCommand(Players.Player player, String command) {}
    void playerCommand(Function<PlayerCommand, String> rule);
}
