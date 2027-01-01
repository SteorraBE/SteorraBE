package com.jaiden.steorra.extension;

import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

public interface Messages {
    void send(UUID player, String message);
    void broadcast(String message);
    void sidebar(UUID player, String title, List<String> lines);
    void clear(UUID player);
    CompletionStage<OptionalInt> form(UUID player, String title, String text, List<String> buttons);
    CompletionStage<Selection> chest(UUID player, Worlds.Position anchor, List<Item> slots, boolean readOnly);
    record Selection(OptionalInt slot, List<Item> contents) {}
}
