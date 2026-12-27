package com.jaiden.steorra.api.command;

public interface Command {
    String getName();
    void execute(CommandContext context);
}
