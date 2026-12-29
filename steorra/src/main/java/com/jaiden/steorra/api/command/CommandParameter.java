package com.jaiden.steorra.api.command;

import java.util.Objects;

public record CommandParameter(String name, Type type, boolean optional) {
    public enum Type { INTEGER, FLOAT, PLAYER, STRING, POSITION, TEXT }

    public CommandParameter {
        if (name == null || !name.matches("[a-zA-Z][a-zA-Z0-9_]*"))
            throw new IllegalArgumentException("Invalid argument name");
        Objects.requireNonNull(type);
    }

    public static CommandParameter required(String name, Type type) {
        return new CommandParameter(name, type, false);
    }

    public static CommandParameter optional(String name, Type type) {
        return new CommandParameter(name, type, true);
    }

    public String usage() {
        return (optional ? "[" : "<") + name + (type == Type.POSITION ? ": x y z" : "") + (optional ? "]" : ">");
    }
}
