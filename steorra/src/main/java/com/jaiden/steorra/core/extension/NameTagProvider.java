package com.jaiden.steorra.core.extension;

import java.util.UUID;

@FunctionalInterface
public interface NameTagProvider {
    NameTagProvider DEFAULT = (viewer, subject, username) -> username;
    String format(UUID viewer, UUID subject, String username);
}
