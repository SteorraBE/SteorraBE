package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

public final class PlayerInteractEntityEvent extends Event {
    public enum Action { INTERACT, ITEM_INTERACT, NPC_OPEN }

    private final SteorraPlayer player;
    private final long targetRuntimeId;
    private final String entityType;
    private final Action action;
    private final int slot;
    private final int itemId;

    public PlayerInteractEntityEvent(SteorraPlayer player, long targetRuntimeId, String entityType,
                                     Action action, int slot, int itemId) {
        this.player = player;
        this.targetRuntimeId = targetRuntimeId;
        this.entityType = entityType;
        this.action = action;
        this.slot = slot;
        this.itemId = itemId;
    }

    public SteorraPlayer player() { return player; }
    public long targetRuntimeId() { return targetRuntimeId; }
    public String entityType() { return entityType; }
    public Action action() { return action; }
    public int slot() { return slot; }
    public int itemId() { return itemId; }
}
