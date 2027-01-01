package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.extension.Item;
import com.jaiden.steorra.extension.Players;
import com.jaiden.steorra.extension.Worlds;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;

final class ExtensionPlayers implements Players {
    private final ExtensionScope scope;
    ExtensionPlayers(ExtensionScope scope) { this.scope = scope; }

    private SteorraPlayer require(UUID id) { return scope.server().players.find(id).orElseThrow(); }

    public List<Player> online() {
        return scope.server().players.onlinePlayers().stream().map(ExtensionValues::player).toList();
    }
    public Optional<Player> find(UUID id) { return scope.server().players.find(id).map(ExtensionValues::player); }
    public boolean permitted(UUID id, String node) { return scope.server().sessions.hasPermission(require(id), node); }
    public CompletionStage<Item> give(UUID id, Item item) {
        return scope.server().sessions.giveItem(require(id), ExtensionValues.stack(item)).thenApply(ExtensionValues::item);
    }
    public CompletionStage<Boolean> transfer(UUID id, String world) {
        return scope.server().sessions.transferPlayer(require(id), scope.server().worlds.find(world).orElseThrow());
    }
    public CompletionStage<Boolean> teleport(UUID id, Worlds.Position feet, BooleanSupplier guard) {
        return scope.server().sessions.teleport(require(id), scope.server().worlds.find(feet.world()).orElseThrow(),
                ExtensionValues.block(feet), () -> scope.isOpen() && guard.getAsBoolean());
    }
    public CompletionStage<Boolean> logout(UUID id, BooleanSupplier guard) {
        return scope.server().sessions.logout(require(id), () -> scope.isOpen() && guard.getAsBoolean());
    }
    public void effect(UUID id, String kind, int ticks) {
        scope.server().sessions.applyEffect(require(id), SplashPotion.valueOf(kind.toUpperCase(Locale.ROOT)), ticks);
    }
}
