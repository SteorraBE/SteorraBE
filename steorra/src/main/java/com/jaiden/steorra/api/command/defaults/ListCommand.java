package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.player.SteorraPlayer;

public final class ListCommand extends CommandNode {
    public ListCommand() {
        super("list", "Show online players", "steorra.command.list");
    }

    @Override public void execute(CommandContext context) {
        var names = Server.getInstance().getPlayerManager().onlinePlayers().stream()
                .filter(SteorraPlayer::initialized)
                .map(SteorraPlayer::username)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        context.getSender().sendMessage(names.isEmpty() ? "No players online."
                : names.size() + " online: " + String.join(", ", names));
    }
}
