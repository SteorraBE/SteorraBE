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

    public static CommandNode of(String name, String description, String permission,
                                 List<CommandOverload> signatures,
                                 java.util.function.Consumer<CommandContext> action, String... aliases) {
        var overloads = List.copyOf(signatures);
        Objects.requireNonNull(action);
        return new CommandNode(name, description, permission, aliases) {
            @Override public List<CommandOverload> getOverloads() { return overloads; }
            @Override public void execute(CommandContext context) { action.accept(context); }
        };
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

    public List<CommandOverload> getOverloads() { return List.of(); }

    public String getUsage() {
        if (getOverloads().isEmpty()) return "/" + name;
        return getOverloads().stream().map(o -> ("/" + name + " " + o.usage()).stripTrailing())
                .collect(java.util.stream.Collectors.joining(" | "));
    }

    public java.util.Optional<CommandContext> parse(CommandSender sender, String label, String... args) {
        var overloads = getOverloads();
        if (overloads.isEmpty()) return java.util.Optional.of(new CommandContext(sender, args, label, java.util.Map.of()));
        for (var signature : overloads) {
            var parsed = signature.match(args);
            if (parsed != null) return java.util.Optional.of(new CommandContext(sender, args, label, parsed));
        }
        return java.util.Optional.empty();
    }

    @Override
    public abstract void execute(CommandContext context);

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
