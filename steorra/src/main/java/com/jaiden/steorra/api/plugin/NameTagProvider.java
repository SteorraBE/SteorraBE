package com.jaiden.steorra.api.plugin;

import java.util.UUID;

@FunctionalInterface
public interface NameTagProvider {
    NameTagProvider DEFAULT = (viewer, subject, username) -> username;
    String format(UUID viewer, UUID subject, String username);
}
