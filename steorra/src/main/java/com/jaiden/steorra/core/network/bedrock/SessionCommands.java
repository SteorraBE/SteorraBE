package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.command.CommandSender;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.PlayerCommandEvent;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.packet.TextPacket;
import java.util.Set;

final class SessionCommands implements CommandSender {
    private static final Set<String> PLAYER_COMMANDS = Set.of("steorra.command.help", "steorra.command.list",
            "steorra.command.tps", "steorra.command.uptime", "steorra.command.version",
            "steorra.command.spawn", "steorra.command.status", "steorra.command.ping");

    private final BedrockSession session;
    SessionCommands(BedrockSession session) { this.session = session; }

    @Override public void sendMessage(String message) {
        session.transport.execute(() -> {
            if (session.player != null && session.player.initialized() && !session.transport.isClosed()) {
                session.sendPacket(TextPacket.raw(message), true);
            }
        });
    }

    @Override public boolean hasPermission(String permission) {
        if (permission.isEmpty() || session.isOperator()) return true;
        if (session.identity == null || !session.identity.authenticated()) return false;
        var server = Server.getInstance();
        boolean fallback = PLAYER_COMMANDS.contains(permission) || server != null && server.getExtensionManager() != null
                && server.getExtensionManager().grantedByDefault(permission);
        return server == null ? fallback : server.accessRules().permission(session.identity.xuid(), permission, fallback);
    }

    @Override public java.util.UUID playerId() { return session.identity.identity(); }

    void execute(CommandManager manager, String text, boolean silent, EventBus eventBus) {
        var command = new PlayerCommandEvent(session.player, text);
        if (eventBus != null) eventBus.call(command);
        if (command.isCancelled()) return;
        CommandSender sender = !silent ? SessionCommands.this : new CommandSender() {
            @Override public void sendMessage(String message) { }
            @Override public boolean hasPermission(String node) { return SessionCommands.this.hasPermission(node); }
            @Override public java.util.UUID playerId() { return SessionCommands.this.playerId(); }
        };
        manager.executeCommand(sender, command.command());
    }
}
