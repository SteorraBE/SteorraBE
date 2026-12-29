package com.jaiden.steorra.api.command;

public class CommandContext {
    private final CommandSender sender;
    private final String[] args;
    private final java.util.Map<String, String> arguments;
    private final String label;

    public String label() { return label; }
    public java.util.Map<String, String> arguments() { return arguments; }
    public String argument(String name) { return arguments.get(name); }
    public int integer(String name, int fallback) {
        return arguments.containsKey(name) ? Integer.parseInt(argument(name)) : fallback;
    }
    public float decimal(String name, float fallback) {
        return arguments.containsKey(name) ? Float.parseFloat(argument(name)) : fallback;
    }

    public CommandPosition position(String name, CommandPosition origin, float yaw, float pitch) {
        return arguments.containsKey(name) ? origin.resolve(argument(name), yaw, pitch) : origin;
    }

    public CommandContext(CommandSender sender, String[] args) {
        this(sender, args, "", java.util.Map.of());
    }

    CommandContext(CommandSender sender, String[] args, String label, java.util.Map<String, String> arguments) {
        this.label = label;
        this.arguments = arguments;
        this.sender = sender;
        this.args = args.clone();
    }

    public CommandSender getSender() {
        return sender;
    }

    public String[] getArgs() {
        return args.clone();
    }
}
