package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.command.CommandNode;

import java.util.Comparator;
import java.util.List;

public class HelpCommand extends CommandNode {
    private final CommandManager commandManager;

    public HelpCommand(CommandManager commandManager) {
        super("help", "List all available commands", "steorra.command.help", "?");
        this.commandManager = commandManager;
    }

    @Override public String getUsage() { return "/help [command]"; }

    @Override
    public void execute(CommandContext context) {
        String[] args = context.getArgs();
        if (args.length > 0) {
            String label = args[0].startsWith("/") ? args[0].substring(1) : args[0];
            var command = commandManager.findCommand(context.getSender(), label);
            if (command == null) context.getSender().sendMessage("No available command named " + label + ".");
            else context.getSender().sendMessage(command.getUsage() + " - " + command.getDescription());
            return;
        }
        List<CommandNode> commands = commandManager.getCommands(context.getSender()).stream()
                .sorted(Comparator.comparing(CommandNode::getName)).toList();

        context.getSender().sendMessage("§6§l=== Steorra Commands (" + commands.size() + ") ===§r");
        for (CommandNode cmd : commands) {
            StringBuilder line = new StringBuilder();
            line.append("§f").append(cmd.getUsage()).append(" §7- ").append(cmd.getDescription());
            if (!cmd.getAliases().isEmpty()) {
                line.append(" §8(aliases: ").append(String.join(", ", cmd.getAliases())).append(")");
            }
            context.getSender().sendMessage(line.toString());
        }
    }
}
