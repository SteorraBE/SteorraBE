package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.util.Objects;

public final class ItemCraftEvent extends Event {
    private final SteorraPlayer player;
    private final String recipe;
    private final BuildingInventory.Stack result;

    public ItemCraftEvent(SteorraPlayer player, String recipe, BuildingInventory.Stack result) {
        this.player = Objects.requireNonNull(player, "player");
        this.recipe = Objects.requireNonNull(recipe, "recipe");
        this.result = Objects.requireNonNull(result, "result");
    }

    public SteorraPlayer player() { return player; }
    public String recipe() { return recipe; }
    public BuildingInventory.Stack result() { return result; }
}
