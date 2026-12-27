package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.BuildInfo;

public class VersionCommand extends CommandNode {
    public VersionCommand() {
        super("version", "Show server version and uptime", "steorra.command.version", "ver", "about");
    }

    @Override
    public void execute(CommandContext context) {
        Server server = Server.getInstance();
        context.getSender().sendMessage("§e" + BuildInfo.summary());
        if (server != null) {
            context.getSender().sendMessage("§7Uptime: §f" + formatDuration(server.getUptimeMillis())
                    + " §7| Tick: §f#" + server.getTickCount());
        }
    }

    private static String formatDuration(long millis) {
        long totalSeconds = millis / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }
}
