package com.jaiden.steorra.core.security;

import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class AccessRules {
    private final boolean initial;
    private final Set<String> defaults;
    private volatile Properties entries = new Properties();
    private Path file;

    public static AccessRules from(Map<?, ?> config) {
        Object enabled = config.get("whitelist-enabled");
        if (config.containsKey("whitelist-enabled") && !(enabled instanceof Boolean))
            throw new IllegalArgumentException("whitelist-enabled must be true or false");
        Set<String> allowed = new HashSet<>();
        if (config.containsKey("whitelist")) {
            if (!(config.get("whitelist") instanceof List<?> entries))
                throw new IllegalArgumentException("whitelist must be a list of names or xuid: identifiers");
            for (Object entry : entries) {
                if (!(entry instanceof String s) || s.isBlank())
                    throw new IllegalArgumentException("Invalid whitelist entry");
                allowed.add(s.strip().toLowerCase(Locale.ROOT));
            }
        }
        return new AccessRules(Boolean.TRUE.equals(enabled), allowed);
    }

    public AccessRules(boolean enabled, Set<String> allowed) {
        initial = enabled;
        defaults = Set.copyOf(allowed);
    }

    public synchronized void open(Path path) {
        try {
            Files.createDirectories(path.getParent());
            Properties data = new Properties();
            if (!Files.notExists(path)) {
                try (var in = Files.newInputStream(path)) { data.load(in); }
            }
            entries = data;
            file = path;
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public synchronized void set(String key, String value) {
        Properties next = new Properties();
        next.putAll(entries);
        if (value == null) next.remove(key);
        else next.setProperty(key, value);
        persist(next);
    }

    public synchronized void ban(String target, String xuid, String reason) {
        String key = subject(target);
        Properties next = new Properties();
        next.putAll(entries);
        next.setProperty("ban." + key, reason);
        if (!key.startsWith("xuid:") && xuid.matches("[0-9]{1,20}")) {
            String account = "xuid:" + xuid;
            if (!next.containsKey("ban." + account)) {
                next.setProperty("ban." + account, reason);
                next.setProperty("linked-ban." + account, key);
                next.setProperty("linked-ban." + key, account);
            }
        } else if (key.startsWith("xuid:")) {
            unlink(next, key, false);
        }
        persist(next);
    }

    public synchronized void unban(String target) {
        String key = subject(target);
        Properties next = new Properties();
        next.putAll(entries);
        next.remove("ban." + key);
        unlink(next, key, true);
        persist(next);
    }

    private static void unlink(Properties next, String key, boolean removeBan) {
        String other = (String) next.remove("linked-ban." + key);
        if (other != null && key.equals(next.getProperty("linked-ban." + other))) {
            next.remove("linked-ban." + other);
            if (removeBan) next.remove("ban." + other);
        }
    }

    private void persist(Properties next) {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (var out = Files.newOutputStream(temp)) { next.store(out, "Steorra access rules"); }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            entries = next;
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public static String subject(String input) {
        String id = input.strip().toLowerCase(Locale.ROOT);
        if (id.isEmpty() || id.length() > 64 || id.chars().anyMatch(Character::isISOControl)
                || id.contains(":") && !id.matches("xuid:[0-9]{1,20}"))
            throw new IllegalArgumentException("Expected player name or xuid:number");
        return id;
    }

    public boolean enabled() { return Boolean.parseBoolean(entries.getProperty("enabled", Boolean.toString(initial))); }

    private boolean allowed(String key) {
        var rule = entries.getProperty("allow." + key);
        return rule == null ? defaults.contains(key) : Boolean.parseBoolean(rule);
    }

    public String denial(BedrockIdentity user) {
        if (!user.authenticated()) return "Authentication required.";
        String name = user.displayName().toLowerCase(Locale.ROOT);
        String id = "xuid:" + user.xuid();
        String reason = entries.getProperty("ban." + id, entries.getProperty("ban." + name));
        if (reason != null) return "Banned: " + reason;
        if (enabled() && !allowed(name) && !allowed(id)) return "You are not on the server whitelist.";
        return null;
    }

    public SortedMap<String,String> list(String prefix) {
        var result = new TreeMap<String,String>();
        var snapshot = entries;
        if (prefix.equals("allow.")) defaults.forEach(name -> result.put(name, "true"));
        for (String key : snapshot.stringPropertyNames()) {
            if (!key.startsWith(prefix)) continue;
            String name = key.substring(prefix.length());
            String value = snapshot.getProperty(key);
            if (prefix.equals("allow.") && value.equals("false")) result.remove(name);
            else result.put(name, value);
        }
        return result;
    }

    public boolean permission(String xuid, String node, boolean fallback) {
        if (xuid == null || xuid.isBlank() || node.isEmpty()) return fallback;
        String prefix = "perm." + xuid + ".";
        String key = node.toLowerCase(Locale.ROOT);
        var snapshot = entries;
        String result = snapshot.getProperty(prefix + key);
        while (result == null) {
            int dot = key.lastIndexOf('.');
            if (dot < 0) {
                result = snapshot.getProperty(prefix + "*");
                break;
            }
            key = key.substring(0, dot);
            result = snapshot.getProperty(prefix + key + ".*");
        }
        return result == null ? fallback : Boolean.parseBoolean(result);
    }
}
