package com.jaiden.steorra.core.network;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.command.CommandOverload;
import com.jaiden.steorra.api.command.CommandParameter;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;
import com.jaiden.steorra.core.network.bedrock.BedrockSession;

import java.util.List;

public final class NetworkCommands {
    private NetworkCommands() {}

    public static void register(Server server, CommandManager commands) {
        commands.register(CommandNode.of("ping", "Show your connection latency", "steorra.command.ping",
                List.of(new CommandOverload()), context -> {
                    var sender = context.getSender();
                    var id = sender.playerId();
                    var session = id == null ? null : server.getBedrockPlayers().findSession(id).orElse(null);
                    if (session == null) sender.sendMessage("Use /network <player> from the console.");
                    else latency(context, session);
                }));
        commands.register(CommandNode.of("network", "Show session and traffic statistics", "steorra.command.network",
                List.of(new CommandOverload(CommandParameter.optional("player", CommandParameter.Type.PLAYER))),
                context -> report(server, context)));
    }

    private static void latency(CommandContext context, BedrockSession session) {
        context.getSender().sendMessage(session.connectionMetrics());
        context.getSender().sendMessage(session.clientLatencySummary());
    }

    private static void report(Server server, CommandContext context) {
        var sender = context.getSender();
        var policy = server.networkPolicy();
        String name = context.argument("player");
        if (name != null) {
            var player = server.getPlayerManager().findByUsername(name);
            var session = player.flatMap(p -> server.getBedrockPlayers().findSession(p.uniqueId()));
            if (session.isPresent()) {
                sender.sendMessage("Connection for " + name);
                latency(context, session.get());
                sender.sendMessage(session.get().traffic().summary());
            } else {
                policy.queued(name, System.nanoTime()).ifPresentOrElse(entry -> sender.sendMessage(name
                        + " | Queue #" + entry.position() + " | Waited " + entry.waitedSeconds()
                        + " s | Expires in " + entry.remainingSeconds() + " s"),
                        () -> sender.sendMessage(player.isPresent() ? "Player is loading." : "Player is offline."));
            }
            return;
        }
        var summary = policy.summary();
        sender.sendMessage("Protocol " + BedrockProtocol.PROTOCOL_VERSION + " | Connections " + summary.connections()
                + " | Slots " + summary.active() + "/" + summary.capacity()
                + " | Queue " + summary.queued() + "/" + summary.queueLimit()
                + (summary.draining() ? " | Stopping" : ""));
        sender.sendMessage(policy.traffic.snapshot(System.nanoTime()).summary());
        var pack = server.getNativeItemPack();
        if (pack != null) {
            sender.sendMessage("Pack " + pack.id() + " v" + pack.version() + " | " + pack.size() + " B"
                    + " | Requested " + summary.downloads() + " | Refused " + summary.refusals()
                    + " | Negotiated " + summary.completedPacks() + " | Sent " + summary.chunkBytes() + " B");
        }
    }
}
