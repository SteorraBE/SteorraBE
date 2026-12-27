package com.jaiden.steorra.api.command;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public abstract class CommandNode implements Command {
    private final String name;
    private final String description;
    private final String permission;
    private final List<String> aliases;

    public CommandNode(String name, String description, String permission) {
        this(name, description, permission, new String[0]);
    }

    public CommandNode(String name, String description, String permission, String... aliases) {
        this.name = requireText(name, "name");
        this.description = Objects.requireNonNullElse(description, "");
        this.permission = Objects.requireNonNullElse(permission, "");
        Objects.requireNonNull(aliases, "aliases");
        this.aliases = aliases.length == 0
                ? Collections.emptyList()
                : List.copyOf(Arrays.asList(aliases.clone()));
    }

    @Override
    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getPermission() {
        return permission;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public String getUsage() {
        return "/" + name;
    }

    @Override
    public abstract void execute(CommandContext context);

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
