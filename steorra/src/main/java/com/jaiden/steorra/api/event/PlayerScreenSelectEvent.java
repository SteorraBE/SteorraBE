package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.extension.PluginScreen;
import com.jaiden.steorra.core.player.SteorraPlayer;

public final class PlayerScreenSelectEvent extends Event {
    private final SteorraPlayer player;
    private final PluginScreen screen;
    private final int index;

    public PlayerScreenSelectEvent(SteorraPlayer player, PluginScreen screen, int index) {
        this.player = player;
        this.screen = screen;
        this.index = index;
    }

    public SteorraPlayer player() { return player; }
    public PluginScreen screen() { return screen; }
    public int index() { return index; }
}
