package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.core.Server;

public class UptimeCommand extends CommandNode {
    public UptimeCommand() {
        super("uptime", "Show how long the server has been running", "steorra.command.uptime");
    }

    @Override
    public void execute(CommandContext context) {
        long millis = Server.getInstance().getUptimeMillis();
        context.getSender().sendMessage("§eServer uptime: §f" + formatDuration(millis));
    }

    static String formatDuration(long millis) {
        long totalSeconds = millis / 1000;
        long days = totalSeconds / 86400;
        long hours = (totalSeconds % 86400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0 || days > 0) sb.append(hours).append("h ");
        if (minutes > 0 || hours > 0 || days > 0) sb.append(minutes).append("m ");
        sb.append(seconds).append("s");
        return sb.toString();
    }
}
