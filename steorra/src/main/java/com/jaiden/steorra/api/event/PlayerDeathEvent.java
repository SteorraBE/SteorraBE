package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.Objects;

public final class PlayerDeathEvent extends Event {
    private final SteorraPlayer player;
    private boolean dropInventory;
    private final String reason;
    private String disconnectMessage;

    public PlayerDeathEvent(SteorraPlayer player, String reason) {
        this(player, reason, true);
    }

    public PlayerDeathEvent(SteorraPlayer player, String reason, boolean keepInventory) {
        this.dropInventory = !keepInventory;
        this.player = Objects.requireNonNull(player, "player");
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public void dropInventory() { dropInventory = true; }
    public void keepInventory() { dropInventory = false; }
    public boolean shouldDropInventory() { return dropInventory; }

    public SteorraPlayer player() { return player; }

    public void disconnect(String message) {
        disconnectMessage = Objects.requireNonNull(message, "message");
    }

    public String disconnectMessage() { return disconnectMessage; }
    public String reason() { return reason; }
}
