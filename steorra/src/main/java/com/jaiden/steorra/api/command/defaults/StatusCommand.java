package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.Server;

import java.lang.management.ManagementFactory;
import java.util.Locale;

public final class StatusCommand extends CommandNode {
    private static final long MIB = 1024 * 1024;

    public StatusCommand() {
        super("status", "Show TPS, tick times, memory, players, and loaded chunks", "steorra.command.status");
    }

    @Override public void execute(CommandContext context) {
        var sender = context.getSender();
        var server = Server.getInstance();
        if (server == null || server.getWorldManager() == null || server.getPlayerManager() == null) {
            sender.sendMessage("§7Server status is unavailable.");
            return;
        }
        var ticks = server.getTickMetrics();
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        var worlds = server.getWorldManager().worlds();
        long chunks = worlds.stream().mapToLong(World::loadedChunkCount).sum();
        sender.sendMessage("§6Steorra §f" + Server.VERSION + " §7| Uptime §f" + UptimeCommand.formatDuration(server.getUptimeMillis()));
        if (ticks.samples() < 2) {
            sender.sendMessage("§7Collecting tick samples...");
        } else {
            String color = ticks.tps() >= 19.5 ? "§a" : ticks.tps() >= 15 ? "§e" : "§c";
            sender.sendMessage(String.format(Locale.ROOT, "§7TPS %s%.2f §7| MSPT §f%.2f avg / %.2f min / %.2f max",
                    color, ticks.tps(), ticks.averageMspt(), ticks.minMspt(), ticks.maxMspt()));
        }
        String limit = heap.getMax() < 0 ? "" : " / " + heap.getMax() / MIB + " MiB";
        sender.sendMessage("§7JVM heap §f" + heap.getUsed() / MIB + " MiB" + limit);
        sender.sendMessage("§7Players online §f" + server.getPlayerManager().onlineCount()
                + " §7| Worlds §f" + worlds.size() + " §7| Loaded chunks §f" + chunks);
    }
}
