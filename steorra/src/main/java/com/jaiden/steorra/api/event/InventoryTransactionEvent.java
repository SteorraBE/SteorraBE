package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.util.Objects;

public final class InventoryTransactionEvent extends Event {
    private final SteorraPlayer player;
    private final BuildingInventory before;
    private final BuildingInventory after;

    public InventoryTransactionEvent(SteorraPlayer player, BuildingInventory before, BuildingInventory after) {
        this.player = Objects.requireNonNull(player, "player");
        this.before = Objects.requireNonNull(before, "before");
        this.after = Objects.requireNonNull(after, "after");
    }

    public SteorraPlayer player() { return player; }
    public BuildingInventory before() { return before; }
    public BuildingInventory after() { return after; }
}
