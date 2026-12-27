package com.jaiden.steorra.api.command;

import java.util.UUID;

public interface CommandSender {
    void sendMessage(String message);

    default boolean hasPermission(String permission) {
        return permission.isEmpty();
    }

    default UUID playerId() { return null; }
}
