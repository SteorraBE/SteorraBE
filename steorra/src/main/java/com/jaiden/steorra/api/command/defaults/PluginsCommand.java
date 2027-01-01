package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.extension.ExtensionManager;

public class PluginsCommand extends CommandNode {
    public PluginsCommand() {
        super("plugins", "Manage server plugins", "steorra.command.plugins", "pl");
    }

    @Override
    public String getUsage() {
        return "/plugins [reload|info <name>]";
    }

    @Override
    public void execute(CommandContext context) {
        String[] args = context.getArgs();
        ExtensionManager extensionManager = Server.getInstance().getExtensionManager();

        if (args.length == 0) {
            var plugins = extensionManager.getPlugins();
            context.getSender().sendMessage("§eLoaded Plugins (" + plugins.size() + "):");
            if (plugins.isEmpty()) {
                context.getSender().sendMessage(" §7(none)");
            }
            plugins.forEach(plugin -> context.getSender().sendMessage(
                    " §f- " + plugin.getMeta().getName() + " §7v" + plugin.getMeta().getVersion()));
            return;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            context.getSender().sendMessage("§eReloading all plugins...");
            extensionManager.reloadPlugins();
            context.getSender().sendMessage("§aAll plugins reloaded successfully!");
            return;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("info")) {
            String query = args[1];
            var match = extensionManager.getPlugins().stream()
                    .filter(p -> p.getMeta().getName().equalsIgnoreCase(query))
                    .findFirst();

            if (match.isEmpty()) {
                context.getSender().sendMessage("§cNo loaded plugin named '" + query + "'.");
                return;
            }

            var meta = match.get().getMeta();
            context.getSender().sendMessage("§6" + meta.getName() + " §7v" + meta.getVersion());
            context.getSender().sendMessage(" §7API version: §f" + meta.getApiVersion());
            context.getSender().sendMessage(" §7Dependencies: §f" +
                    (meta.getDependencies().isEmpty() ? "none" : String.join(", ", meta.getDependencies())));
            return;
        }

        context.getSender().sendMessage("§cUsage: " + getUsage());
    }
}
