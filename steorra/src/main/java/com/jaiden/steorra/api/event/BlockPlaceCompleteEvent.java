package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.world.World;
import java.util.List;
import java.util.Objects;

public final class BlockPlaceCompleteEvent extends Event {
    private final SteorraPlayer player;
    private final World world;
    private final List<PlayerBlockPlaceEvent.Edit> edits;
    private final String customId;

    public String customId() { return customId; }

    public BlockPlaceCompleteEvent(SteorraPlayer player, World world, List<PlayerBlockPlaceEvent.Edit> edits) {
        this(player, world, edits, "");
    }

    public BlockPlaceCompleteEvent(SteorraPlayer player, World world, List<PlayerBlockPlaceEvent.Edit> edits, String customId) {
        this.customId = Objects.requireNonNull(customId);
        this.player = Objects.requireNonNull(player, "player");
        this.world = Objects.requireNonNull(world, "world");
        this.edits = List.copyOf(Objects.requireNonNull(edits, "edits"));
    }

    public SteorraPlayer player() { return player; }
    public World world() { return world; }
    public List<PlayerBlockPlaceEvent.Edit> edits() { return edits; }
}
