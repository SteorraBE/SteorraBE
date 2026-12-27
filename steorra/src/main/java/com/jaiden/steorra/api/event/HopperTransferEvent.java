package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;

public final class HopperTransferEvent extends Event {
    public enum Action { PUSH, PULL, PICKUP }

    private final World world;
    private final Action action;
    private final BlockPosition source;
    private final BlockPosition destination;
    private final Stack item;

    public HopperTransferEvent(World world, Action action, BlockPosition source, BlockPosition destination, Stack item) {
        this.world = world;
        this.action = action;
        this.source = source;
        this.destination = destination;
        this.item = item;
    }

    public World world() { return world; }
    public Action action() { return action; }
    public BlockPosition source() { return source; }
    public BlockPosition destination() { return destination; }
    public Stack item() { return item; }
}
