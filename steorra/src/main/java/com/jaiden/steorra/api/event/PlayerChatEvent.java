package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.Objects;

public final class PlayerChatEvent extends Event {
    private final SteorraPlayer player;
    private String message;

    public PlayerChatEvent(SteorraPlayer player, String message) {
        this.player = Objects.requireNonNull(player, "player");
        setMessage(message);
    }

    public SteorraPlayer player() { return player; }
    public String message() { return message; }

    public void setMessage(String message) {
        String value = Objects.requireNonNull(message, "message").strip();
        if (value.isEmpty() || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Chat message must contain visible text without control characters");
        this.message = value;
    }
}
