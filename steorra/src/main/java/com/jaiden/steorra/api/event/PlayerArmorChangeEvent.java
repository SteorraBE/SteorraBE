package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.util.Objects;

public final class PlayerArmorChangeEvent extends Event {
    private final SteorraPlayer player;
    private final int slot;
    private final BuildingInventory.Stack before;
    private final BuildingInventory.Stack after;

    public PlayerArmorChangeEvent(SteorraPlayer player, int slot, BuildingInventory.Stack before, BuildingInventory.Stack after) {
        this.player = Objects.requireNonNull(player, "player");
        this.slot = slot;
        this.before = Objects.requireNonNull(before, "before");
        this.after = Objects.requireNonNull(after, "after");
    }

    public SteorraPlayer player() { return player; }
    public int slot() { return slot; }
    public BuildingInventory.Stack before() { return before; }
    public BuildingInventory.Stack after() { return after; }
}
