package com.jaiden.steorra.extension;

import java.util.List;

public final class Gameplay {
    private Gameplay() {}
    public record Location(String world, float x, float y, float z, float yaw, float pitch) {}
    public record Edit(Worlds.Position position, String before, String after) {}
    public record Inventory(List<Item> slots, Item cursor) {
        public Inventory { slots = List.copyOf(slots); }
    }
    public record DeathOutcome(boolean dropInventory, String disconnectMessage) {}
}
