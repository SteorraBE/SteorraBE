package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.util.Objects;

public final class InventoryMoveItemEvent extends Event {
    private final SteorraPlayer player;
    private final int fromSlot;
    private final int toSlot;
    private final BuildingInventory.Stack item;

    public InventoryMoveItemEvent(SteorraPlayer player, int fromSlot, int toSlot, BuildingInventory.Stack item) {
        this.player = Objects.requireNonNull(player, "player");
        this.fromSlot = fromSlot;
        this.toSlot = toSlot;
        this.item = Objects.requireNonNull(item, "item");
    }

    public SteorraPlayer player() { return player; }
    public int fromSlot() { return fromSlot; }
    public int toSlot() { return toSlot; }
    public BuildingInventory.Stack item() { return item; }
}
