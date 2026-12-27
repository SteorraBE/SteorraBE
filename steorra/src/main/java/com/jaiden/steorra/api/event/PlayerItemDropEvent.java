package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.util.Objects;

public final class PlayerItemDropEvent extends Event {
    private final SteorraPlayer player;
    private final BuildingInventory.Stack item;

    public PlayerItemDropEvent(SteorraPlayer player, BuildingInventory.Stack item) {
        this.player = Objects.requireNonNull(player, "player");
        this.item = Objects.requireNonNull(item, "item");
    }

    public SteorraPlayer player() { return player; }
    public BuildingInventory.Stack item() { return item; }
}
