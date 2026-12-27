package com.jaiden.steorra.api.command;

public class CommandContext {
    private final CommandSender sender;
    private final String[] args;

    public CommandContext(CommandSender sender, String[] args) {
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
