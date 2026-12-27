package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.world.BlockPosition;
import java.util.Objects;

public final class PlayerItemUseEvent extends Event {
    private final SteorraPlayer player;
    private final int itemId;
    private final int slot;
    private final String action;
    private final BlockPosition clickedPosition;

    public PlayerItemUseEvent(SteorraPlayer player, int itemId, int slot, String action, BlockPosition clickedPosition) {
        this.player = Objects.requireNonNull(player, "player");
        this.itemId = itemId;
        this.slot = slot;
        this.action = Objects.requireNonNull(action, "action");
        this.clickedPosition = clickedPosition;
    }

    public SteorraPlayer player() { return player; }
    public int itemId() { return itemId; }
    public int slot() { return slot; }
    public String action() { return action; }
    public BlockPosition clickedPosition() { return clickedPosition; }
}
