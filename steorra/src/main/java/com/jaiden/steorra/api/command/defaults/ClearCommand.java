package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.*;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.player.ItemRegistry;
import java.util.List;
import java.util.Locale;

import static com.jaiden.steorra.api.command.CommandParameter.optional;
import static com.jaiden.steorra.api.command.CommandParameter.Type.*;

final class ClearCommand extends CommandNode {
    ClearCommand() {
        super("clear", "Remove or count items in a player's inventory", "steorra.command.clear", "ckear");
    }

    @Override public List<CommandOverload> getOverloads() {
        return List.of(new CommandOverload(optional("player", PLAYER), optional("item", STRING),
                optional("data", INTEGER), optional("maxCount", INTEGER)));
    }

    static int material(String name) {
        if (name == null) return -1;
        String id = name.toLowerCase(Locale.ROOT);
        int index;
        try {
            index = ItemRegistry.materialIndex(Integer.parseInt(id));
        } catch (NumberFormatException ignored) {
            index = ItemRegistry.materialIndex(id.contains(":") ? id : "minecraft:" + id);
        }
        if (index < 0) throw new IllegalArgumentException("Unknown item: " + name);
        return index;
    }

    @Override public void execute(CommandContext context) {
        var sender = context.getSender();
        int data = context.integer("data", -1);
        int limit = context.integer("maxCount", -1);
        if (data < -1 || limit < -1) {
            sender.sendMessage("Data and maxCount must be -1 or greater.");
            return;
        }
        try {
            int item = material(context.argument("item"));
            for (var player : CommandTargets.online(sender).select(context.argument("player"))) {
                var name = player.username();
                Server.getInstance().getBedrockPlayers().findSession(player.uniqueId()).ifPresentOrElse(
                        session -> session.clearByCommand(player, item, data, limit, count ->
                                sender.sendMessage(count < 0 ? "Inventory change declined for " + name + "."
                                        : (limit == 0 ? "Found " : "Cleared ") + count + " item(s) for " + name + ".")),
                        () -> sender.sendMessage(name + " disconnected."));
            }
        } catch (IllegalArgumentException invalid) {
            sender.sendMessage(invalid.getMessage());
        }
    }
}
