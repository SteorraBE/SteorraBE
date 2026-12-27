package com.jaiden.steorra.api.event;

import java.util.UUID;
import java.util.Objects;

public final class PlayerLoginEvent extends Event {
    private final UUID identity;
    private final String username;
    private final String xuid;
    private String denialMessage = "Login denied by plugin";

    public PlayerLoginEvent(UUID identity, String username, String xuid) {
        this.identity = Objects.requireNonNull(identity, "identity");
        this.username = Objects.requireNonNull(username, "username");
        this.xuid = Objects.requireNonNull(xuid, "xuid");
    }

    public void deny(String message) {
        denialMessage = Objects.requireNonNull(message, "message");
        setCancelled(true);
    }

    public String denialMessage() { return denialMessage; }
    public UUID identity() { return identity; }
    public String username() { return username; }
    public String xuid() { return xuid; }
}
