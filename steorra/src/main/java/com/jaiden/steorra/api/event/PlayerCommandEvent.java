package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.Objects;

public final class PlayerCommandEvent extends Event {
    private final SteorraPlayer player;
    private String command;

    public PlayerCommandEvent(SteorraPlayer player, String command) {
        this.player = Objects.requireNonNull(player, "player");
        setCommand(command);
    }

    public SteorraPlayer player() { return player; }
    public String command() { return command; }

    public void setCommand(String command) {
        String value = Objects.requireNonNull(command, "command").strip();
        if (value.isEmpty() || value.length() > 1000 || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid command");
        this.command = value;
    }
}
