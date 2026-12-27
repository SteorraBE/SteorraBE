package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.List;
import java.util.Objects;

public final class PlayerBlockPlaceEvent extends Event {
    public enum Cause { ITEM, SEED, BUCKET }

    public record Edit(BlockPosition position, BlockState previousState, BlockState newState) {
        public Edit {
            Objects.requireNonNull(position, "position");
            Objects.requireNonNull(previousState, "previousState");
            Objects.requireNonNull(newState, "newState");
        }
    }

    private final SteorraPlayer player;
    private final World world;
    private final List<Edit> edits;
    private final Cause cause;

    public PlayerBlockPlaceEvent(SteorraPlayer player, World world, List<Edit> edits, Cause cause) {
        this.player = Objects.requireNonNull(player, "player");
        this.world = Objects.requireNonNull(world, "world");
        this.edits = List.copyOf(Objects.requireNonNull(edits, "edits"));
        if (this.edits.isEmpty()) throw new IllegalArgumentException("edits must not be empty");
        this.cause = Objects.requireNonNull(cause, "cause");
    }

    public SteorraPlayer player() { return player; }
    public World world() { return world; }
    public List<Edit> edits() { return edits; }
    public Cause cause() { return cause; }
}
