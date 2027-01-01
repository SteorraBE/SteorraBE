package com.jaiden.steorra.extension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;

public interface Players {
    record Player(UUID id, String name, String xuid, String world, float x, float y, float z,
                  int health, int gameMode, Item held) {}

    List<Player> online();
    Optional<Player> find(UUID id);
    boolean permitted(UUID id, String permission);
    CompletionStage<Item> give(UUID id, Item item);
    CompletionStage<Boolean> transfer(UUID id, String world);
    CompletionStage<Boolean> teleport(UUID id, Worlds.Position feet, BooleanSupplier guard);
    CompletionStage<Boolean> logout(UUID id, BooleanSupplier guard);
    void effect(UUID id, String kind, int ticks);
}
