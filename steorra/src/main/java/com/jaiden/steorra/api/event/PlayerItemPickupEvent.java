package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.util.Objects;

public final class PlayerItemPickupEvent extends Event {
    private final SteorraPlayer player;
    private final long dropId;
    private final BuildingInventory.Stack item;

    public PlayerItemPickupEvent(SteorraPlayer player, long dropId, BuildingInventory.Stack item) {
        this.player = Objects.requireNonNull(player, "player");
        this.dropId = dropId;
        this.item = Objects.requireNonNull(item, "item");
    }

    public SteorraPlayer player() { return player; }
    public long dropId() { return dropId; }
    public BuildingInventory.Stack item() { return item; }
}
