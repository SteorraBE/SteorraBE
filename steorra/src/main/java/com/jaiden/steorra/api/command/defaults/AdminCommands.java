package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.core.security.AccessRules;

import com.jaiden.steorra.api.command.*;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.player.*;
import java.util.*;
import java.util.function.Function;

public final class AdminCommands {
    private final Server server;
    private final AccessRules rules;

    public AdminCommands(Server server) {
        this.server = server;
        rules = server.accessRules();
    }

    public void register() {
        add("mspt", "Show tick duration", "", args -> {
            var m = server.getTickMetrics();
            return String.format(Locale.ROOT, "MSPT average %.2f, min %.2f, max %.2f over %d samples",
                    m.averageMspt(), m.minMspt(), m.maxMspt(), m.samples());
        });
        add("memory", "Show JVM heap usage", "", args -> {
            Runtime vm = Runtime.getRuntime();
            long mib = 1024 * 1024;
            return "Heap " + (vm.totalMemory() - vm.freeMemory()) / mib + " MiB used, "
                    + vm.totalMemory() / mib + " MiB committed, " + vm.maxMemory() / mib + " MiB maximum";
        });
        add("backup", "Save and archive server data", "[status]", args -> {
            if (args.length == 0) return server.requestBackup();
            return args.length == 1 && args[0].equals("status") ? server.backupStatus() : null;
        });
        add("restart", "Save and restart through the launcher", "", args -> {
            if (args.length != 0) return null;
            server.requestRestart();
            return "Restart requested";
        });
        add("whitelist", "Manage admission", "on|off|list|add|remove [name|xuid:number]", this::whitelist);
        add("permission", "Manage account permissions", "<list|grant|deny|unset> <online-player|xuid:number> [node]", this::permission);
        add("banlist", "Show banned players", "", args -> "Bans " + rules.list("ban."));
        add("ban", "Ban and disconnect a player", "<name|xuid:number> [reason]", args -> moderate(args, true));
        add("kick", "Disconnect a player", "<name|xuid:number> [reason]", args -> moderate(args, false));
        add("unban", "Remove a ban", "<name|xuid:number>", args -> {
            if (args.length != 1) return null;
            String key = AccessRules.subject(args[0]);
            rules.unban(key);
            return "Unbanned " + key;
        });
        add("adminstatus", "Show administration settings", "", args -> server.adminSettings()
                + " player data v" + PlayerDataStore.VERSION + " " + server.backupStatus());
    }

    private void add(String label, String description, String usage, Function<String[],String> action) {
        server.getCommandManager().register(new CommandNode(label, description, "steorra.command." + label) {
            @Override public String getUsage() { return ("/" + label + " " + usage).strip(); }
            @Override public void execute(CommandContext context) {
                String result = action.apply(context.getArgs());
                context.getSender().sendMessage(result == null ? getUsage() : result);
            }
        });
    }

    private Optional<SteorraPlayer> online(String name) {
        var players = server.getPlayerManager();
        return name.startsWith("xuid:") ? players.findByXuid(name.substring(5)) : players.findByUsername(name);
    }

    private String moderate(String[] args, boolean ban) {
        if (args.length == 0) return null;
        String name = AccessRules.subject(args[0]);
        String reason = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Removed by an administrator";
        if (reason.length() > 200 || reason.chars().anyMatch(Character::isISOControl))
            return "Use a reason up to 200 characters on one line";
        var player = online(name);
        if (ban) rules.ban(name, player.map(SteorraPlayer::xuid).orElse(""), reason);
        var session = player.flatMap(p -> server.getBedrockPlayers().findSession(p.uniqueId()));
        if (!ban && session.isEmpty()) return "Player is offline";
        session.ifPresent(s -> s.kick(ban ? "Banned: " + reason : reason));
        return (ban ? "Banned " : "Kicked ") + name;
    }

    private String whitelist(String[] args) {
        if (args.length == 0 || args.length > 2) return null;
        String op = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1 && (op.equals("on") || op.equals("off")))
            rules.set("enabled", Boolean.toString(op.equals("on")));
        else if (args.length == 2 && (op.equals("add") || op.equals("remove")))
            rules.set("allow." + AccessRules.subject(args[1]), Boolean.toString(op.equals("add")));
        else if (args.length != 1 || !op.equals("list")) return null;
        return "Whitelist " + (rules.enabled() ? "on " : "off ") + rules.list("allow.").keySet();
    }

    private String permission(String[] args) {
        if (args.length < 2) return null;
        String name = AccessRules.subject(args[1]);
        String id = name.startsWith("xuid:") ? name.substring(5) : online(name).map(SteorraPlayer::xuid).orElse("");
        if (!id.matches("[0-9]{1,20}")) return "Provide an online account or xuid:number";
        String prefix = "perm." + id + ".";
        String op = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 3 && Set.of("grant", "deny", "unset").contains(op)) {
            String node = args[2].toLowerCase(Locale.ROOT);
            if (node.length() > 128 || !node.matches("(?:[a-z0-9_-]+[.])*(?:[a-z0-9_-]+|[*])")) return "Invalid permission";
            rules.set(prefix + node, op.equals("unset") ? null : Boolean.toString(op.equals("grant")));
            server.getBedrockPlayers().refreshCommands();
        } else if (args.length != 2 || !op.equals("list")) return null;
        return "Permissions for " + name + " " + rules.list(prefix);
    }
}
