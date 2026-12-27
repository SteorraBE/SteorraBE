package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.core.Server;

import java.util.Locale;

public class TpsCommand extends CommandNode {
    public TpsCommand() {
        super("tps", "Show current server TPS and tick duration", "steorra.command.tps");
    }

    @Override
    public void execute(CommandContext context) {
        Server server = Server.getInstance();
        var metrics = server.getTickMetrics();
        double tps = metrics.tps();
        double mspt = metrics.averageMspt();

        String color = tps >= 19.5 ? "§a" : tps >= 15.0 ? "§e" : "§c";
        context.getSender().sendMessage(String.format(Locale.ROOT,
                "§7TPS: %s%.2f §7| §7MSPT: §f%.2f ms", color, tps, mspt));
    }
}
