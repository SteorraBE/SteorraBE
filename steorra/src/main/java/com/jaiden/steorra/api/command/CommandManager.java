package com.jaiden.steorra.api.command;

import com.jaiden.steorra.core.CallbackFailure;
import com.jaiden.steorra.api.command.defaults.HelpCommand;
import com.jaiden.steorra.api.command.defaults.ListCommand;
import com.jaiden.steorra.api.command.defaults.PlayerCommands;
import com.jaiden.steorra.api.command.defaults.StatusCommand;
import com.jaiden.steorra.api.command.defaults.PluginsCommand;
import com.jaiden.steorra.api.command.defaults.TimingsCommand;
import com.jaiden.steorra.api.command.defaults.TpsCommand;
import com.jaiden.steorra.api.command.defaults.UptimeCommand;
import com.jaiden.steorra.api.command.defaults.VersionCommand;
import com.jaiden.steorra.core.TimingsProfiler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class CommandManager {
    private final Map<String, CommandNode> commands = new LinkedHashMap<>();

    private final Map<String, CommandNode> lookup = new LinkedHashMap<>();

    public CommandManager() {
    }

    public void init() {
        register(new VersionCommand());
        register(new PluginsCommand());
        register(new TimingsCommand());
        register(new TpsCommand());
        register(new StatusCommand());
        register(new UptimeCommand());
        register(new HelpCommand(this));
        register(new ListCommand());
        PlayerCommands.register(this);
    }

    public synchronized void register(CommandNode cmd) {
        Objects.requireNonNull(cmd, "cmd");
        String key = cmd.getName().toLowerCase(Locale.ROOT);
        if (commands.containsKey(key) || lookup.containsKey(key)) {
            throw new IllegalArgumentException("Command label is already registered: " + key);
        }
        commands.put(key, cmd);
        lookup.put(key, cmd);
        for (String alias : cmd.getAliases()) {
            String aliasKey = alias.toLowerCase(Locale.ROOT);
            CommandNode existing = lookup.putIfAbsent(aliasKey, cmd);
            if (existing != null && existing != cmd) {
                commands.remove(key);
                lookup.entrySet().removeIf(entry -> entry.getValue() == cmd);
                throw new IllegalArgumentException("Command alias is already registered: " + aliasKey);
            }
        }
    }

    public synchronized boolean unregister(CommandNode command) {
        Objects.requireNonNull(command, "command");
        String key = command.getName().toLowerCase(Locale.ROOT);
        if (commands.get(key) != command) return false;
        commands.remove(key);
        lookup.entrySet().removeIf(entry -> entry.getValue() == command);
        return true;
    }

    public synchronized List<CommandNode> getCommands() {
        return List.copyOf(commands.values());
    }

    public List<CommandNode> getCommands(CommandSender sender) {
        return getCommands().stream().filter(command -> sender.hasPermission(command.getPermission())).toList();
    }

    public synchronized CommandNode findCommand(CommandSender sender, String label) {
        var command = lookup.get(label.toLowerCase(Locale.ROOT));
        return command != null && sender.hasPermission(command.getPermission()) ? command : null;
    }

    public void executeCommand(CommandSender sender, String input) {
        String trimmed = input == null ? "" : input.strip();
        if (trimmed.startsWith("/")) trimmed = trimmed.substring(1).stripLeading();
        if (trimmed.isEmpty()) return;

        List<String> parts;
        try {
            parts = parseArguments(trimmed);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage("§c" + exception.getMessage());
            return;
        }
        String label = parts.getFirst().toLowerCase(Locale.ROOT);
        CommandNode cmd;
        synchronized (this) {
            cmd = lookup.get(label);
        }

        if (cmd == null) {
            sender.sendMessage("§cUnknown command: " + parts.getFirst());
            suggestClosestCommand(sender, label);
            return;
        }
        if (!sender.hasPermission(cmd.getPermission())) {
            sender.sendMessage("§cYou don't have permission to use that command.");
            return;
        }

        String[] args = parts.subList(1, parts.size()).toArray(String[]::new);
        String section = "Command > " + cmd.getName();
        TimingsProfiler.startSection(section);
        try {
            cmd.parse(sender, label, args).ifPresentOrElse(cmd::execute,
                    () -> sender.sendMessage("Usage: " + cmd.getUsage()));
        } catch (Throwable e) {
            CallbackFailure.report("[Command] " + label, e);
            sender.sendMessage("§cAn error occurred while running that command.");
        } finally {
            TimingsProfiler.endSection(section);
        }
    }

    private static List<String> parseArguments(String input) {
        var words = new ArrayList<String>();
        int index = 0;
        while (index < input.length()) {
            if (Character.isWhitespace(input.charAt(index))) {
                index++;
                continue;
            }
            if (input.charAt(index) == '@' && index + 2 < input.length()
                    && "aprs".indexOf(input.charAt(index + 1)) >= 0 && input.charAt(index + 2) == '[') {
                int end = CommandTargets.selectorEnd(input, index + 2);
                words.add(input.substring(index, end));
                index = end;
                continue;
            }
            boolean quoted = input.charAt(index) == '"';
            if (quoted) index++;
            int start = index;
            while (index < input.length()
                    && (quoted ? input.charAt(index) != '"' : !Character.isWhitespace(input.charAt(index)))) {
                index++;
            }
            if (quoted && index == input.length()) throw new IllegalArgumentException("Missing closing quote.");
            words.add(input.substring(start, index));
            if (quoted) {
                index++;
                if (index < input.length() && !Character.isWhitespace(input.charAt(index))) {
                    throw new IllegalArgumentException("Use a space after a quoted argument.");
                }
            }
        }
        return words;
    }

    private void suggestClosestCommand(CommandSender sender, String input) {
        String bestMatch = null;
        int bestDistance = Integer.MAX_VALUE;

        List<String> candidates = getCommands(sender).stream().map(CommandNode::getName).toList();
        for (String candidate : candidates) {
            int distance = levenshtein(input, candidate);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestMatch = candidate;
            }
        }

        if (bestMatch != null && bestDistance <= 2 && bestDistance > 0) {
            sender.sendMessage("§7Did you mean §f/" + bestMatch + "§7?");
        }
    }

    private static int levenshtein(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= b.length(); j++) dp[0][j] = j;

        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
            }
        }
        return dp[a.length()][b.length()];
    }
}
